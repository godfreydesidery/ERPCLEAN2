package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.PosExchangeDto;
import com.erp.modules.sales.domain.dto.PosExchangeRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosSaleReturnDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.entity.PosSaleReturn;
import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.PosSaleIdempotencyRepository;
import com.erp.modules.sales.repository.PosSaleReturnRepository;
import com.erp.modules.sales.repository.SalesInvoicePaymentRepository;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Exchange at the till (ADR-0080). See {@link PosExchangeService}.
 *
 * <h2>How the drawer nets out</h2>
 * The return pays R in cash out of the drawer (a REFUND payout) and the new sale of N takes R straight
 * back in as part of one CASH tender. The sale's ordinary change rule then covers every case: N below R
 * gives R - N as change, N equal to R moves nothing, N above R needs the customer to pay the rest. No
 * new tender type and no new accounting.
 *
 * <h2>Idempotency</h2>
 * The exchange claims its own marker ({@code EXC:<key>}) before the return or the sale runs, and stamps
 * it with the return's uid. The two halves are called without a key of their own.
 */
@Service
@Transactional
public class PosExchangeServiceImpl implements PosExchangeService {

    /** Marker-key prefix; keeps exchange keys apart from sales' and returns' keys. */
    static final String KEY_PREFIX = "EXC:";
    /** {@code idem_key} is VARCHAR(80). */
    private static final int MAX_KEY_LENGTH = 80 - KEY_PREFIX.length();

    private final PosSaleReturnService returnService;
    private final PosSaleService saleService;
    private final SalesInvoiceService invoiceService;
    private final SalesInvoiceRepository invoices;
    private final SalesInvoicePaymentRepository tenders;
    private final PosSaleReturnRepository returns;
    private final PosSaleIdempotencyRepository idempotency;
    private final ScopeGuard scopeGuard;

    public PosExchangeServiceImpl(PosSaleReturnService returnService,
                                  PosSaleService saleService,
                                  SalesInvoiceService invoiceService,
                                  SalesInvoiceRepository invoices,
                                  SalesInvoicePaymentRepository tenders,
                                  PosSaleReturnRepository returns,
                                  PosSaleIdempotencyRepository idempotency,
                                  ScopeGuard scopeGuard) {
        this.returnService  = returnService;
        this.saleService    = saleService;
        this.invoiceService = invoiceService;
        this.invoices       = invoices;
        this.tenders        = tenders;
        this.returns        = returns;
        this.idempotency    = idempotency;
        this.scopeGuard     = scopeGuard;
    }

    @Override
    public PosExchangeDto exchange(String invoiceUid, String idempotencyKey,
                                   PosExchangeRequest request) {
        SalesInvoice original = invoices.findByUid(invoiceUid)
                .orElseThrow(() -> NotFoundException.of("SalesInvoice", invoiceUid));
        scopeGuard.assertCanActIn(RequestContext.get(), original.getCompanyId());
        Long companyId = original.getCompanyId();

        String key = markerKey(idempotencyKey);
        if (key != null) {
            // Blocks on an in-flight winner, then answers 0; the marker is in this transaction, so a
            // refused exchange leaves nothing behind and the same key may be tried again.
            if (idempotency.tryReserve(companyId, key) == 0) {
                var marker = idempotency.findByCompanyIdAndIdemKey(companyId, key)
                        .orElseThrow(PosExchangeServiceImpl::inFlight);
                return replay(original, marker.getInvoiceUid());
            }
        }

        PosSaleRequest sale = request.sale();
        requireNoCreditOrGift(sale);

        // ADR-0086: what a voucher or points paid cannot come back as cash against new goods.
        if (tenders.findByInvoiceId(original.getId()).stream().anyMatch(p ->
                p.getTenderType() == TenderType.VOUCHER || p.getTenderType() == TenderType.POINTS)) {
            throw new ConflictException("This sale was paid with a voucher or points, so it cannot "
                    + "be exchanged. Return the items and ring the new sale separately.");
        }
        PosSaleReturnDto back = returnService.returnItems(invoiceUid, null, request.items());
        if (!sale.sessionUid().equals(back.sessionUid())) {
            throw new ConflictException(
                    "The new sale must be on the same till session as the refund. Start the exchange "
                            + "again.");
        }
        if (!back.currency().equalsIgnoreCase(sale.currency())) {
            throw new ConflictException(
                    "The new sale must be in the same currency as the original sale.");
        }

        SalesInvoiceDto sold = saleService.processTillSale(null, withRefund(sale, back.grossAmount()));
        requireNoCardToCash(sale, back.grossAmount(), sold.grossTotalAmount());

        PosSaleReturn ret = returns.findByCompanyIdAndUid(companyId, back.uid())
                .orElseThrow(() -> NotFoundException.of("PosSaleReturn", back.uid()));
        ret.setExchangeInvoiceUid(sold.uid());
        returns.saveAndFlush(ret);
        if (key != null) {
            idempotency.stampInvoiceUid(companyId, key, back.uid());
        }
        return toDto(returnService.getByUid(back.uid()), sold);
    }

    /**
     * Marks how much of the new sale's one cash tender is goods brought back rather than money, as
     * {@code EXCHANGE 5000}. The till reads it to print the two apart, on reprints too.
     */
    static final String EXCHANGE_REFERENCE = "EXCHANGE ";

    /** The new sale's tenders: what the customer adds that is not cash, then ONE cash tender. */
    private static PosSaleRequest withRefund(PosSaleRequest sale, BigDecimal refund) {
        BigDecimal cash = refund;
        List<PosSaleRequest.PosTender> all = new ArrayList<>();
        for (PosSaleRequest.PosTender t : extras(sale)) {
            if (t.tenderType() == TenderType.CASH) {
                cash = cash.add(t.amount());
            } else {
                all.add(t);
            }
        }
        all.add(new PosSaleRequest.PosTender(TenderType.CASH, cash,
                EXCHANGE_REFERENCE + refund.stripTrailingZeros().toPlainString(),
                null, null, null, null));
        return new PosSaleRequest(sale.sessionUid(), sale.customerId(), sale.agentId(),
                sale.currency(), sale.lines(), all, sale.tenderedAmount(), sale.notes(),
                sale.ageVerified(), sale.belowCostApproved(), sale.capturedAt());
    }

    private static void requireNoCreditOrGift(PosSaleRequest sale) {
        if (sale.isOnAccount()) {
            throw new ConflictException(
                    "An exchange cannot be put on the customer's account. Take payment for the "
                            + "difference.");
        }
        if (extras(sale).stream().anyMatch(t -> t.tenderType() == TenderType.COMPLIMENTARY)) {
            throw new ConflictException("An exchange cannot be given as complimentary.");
        }
    }

    /** Card or mobile money may pay the difference, never come back out of the drawer as cash. */
    private static void requireNoCardToCash(PosSaleRequest sale, BigDecimal refund, BigDecimal total) {
        BigDecimal notCash = extras(sale).stream()
                .filter(t -> t.tenderType() != TenderType.CASH)
                .map(PosSaleRequest.PosTender::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal due = total.subtract(refund).max(BigDecimal.ZERO);
        if (notCash.compareTo(due) > 0) {
            throw new ConflictException(
                    "The card or mobile payment is more than the difference to pay ("
                            + due.stripTrailingZeros().toPlainString()
                            + "). Correct the amount and try again.");
        }
    }

    private static List<PosSaleRequest.PosTender> extras(PosSaleRequest sale) {
        return sale.tenders() == null ? List.of() : sale.tenders();
    }

    private PosExchangeDto toDto(PosSaleReturnDto back, SalesInvoiceDto sold) {
        BigDecimal change = tenders.findByInvoiceId(sold.id()).stream()
                .map(p -> p.getChangeAmount() == null ? BigDecimal.ZERO : p.getChangeAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PosExchangeDto(back, sold, back.grossAmount(), sold.grossTotalAmount(),
                sold.grossTotalAmount().subtract(back.grossAmount()), change);
    }

    private PosExchangeDto replay(SalesInvoice original, String returnUid) {
        if (returnUid == null) {
            throw inFlight();
        }
        PosSaleReturn ret = returns.findByCompanyIdAndUid(original.getCompanyId(), returnUid)
                .orElseThrow(PosExchangeServiceImpl::inFlight);
        if (!ret.getSalesInvoiceId().equals(original.getId())) {
            throw new ConflictException(
                    "That reference was already used for a different sale. Start the exchange again.");
        }
        return toDto(returnService.getByUid(returnUid),
                invoiceService.getByUid(ret.getExchangeInvoiceUid()));
    }

    private static ConflictException inFlight() {
        return new ConflictException(
                "This exchange is still being recorded. Wait a moment and check the sale's returns "
                        + "before entering it again.");
    }

    private static String markerKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim();
        if (key.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException("That exchange reference is not valid.");
        }
        return KEY_PREFIX + key;
    }
}
