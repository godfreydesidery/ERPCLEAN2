package com.erp.modules.ar.events;

import com.erp.modules.ar.domain.entity.ArInvoice;
import com.erp.modules.ar.domain.enums.ArInvoiceSource;
import com.erp.modules.ar.repository.ArInvoiceRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.parties.domain.entity.Customer;
import com.erp.modules.parties.domain.entity.PaymentTerms;
import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.parties.repository.PaymentTermsRepository;
import com.erp.modules.parties.service.PaymentTermsDueDateCalculator;
import com.erp.modules.sales.domain.dto.InvoicePostingTotalsDto;
import com.erp.modules.sales.domain.dto.SaleFinalisedPayload;
import com.erp.modules.sales.service.SalesInvoiceService;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.events.DomainEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the AR open item for a finalised credit sale, in its OWN transaction so a failure here
 * rolls back only this insert and never poisons the dispatcher's shared per-event transaction
 * (gap review G-14 / INT-G05). Idempotent: an existing open item for the invoice is a no-op, with
 * {@code uq_ar_invoice_source_sale} as the backstop for a race.
 */
@Component
public class ArOpenItemCreator {

    private static final Logger log = LoggerFactory.getLogger(ArOpenItemCreator.class);

    private final SalesInvoiceService salesInvoiceService;
    private final ArInvoiceRepository arInvoices;
    private final CustomerRepository customers;
    private final PaymentTermsRepository paymentTermsRepo;
    private final CompanyRepository companies;
    private final AuditService audit;
    private final CompanyCalendar calendar;

    public ArOpenItemCreator(SalesInvoiceService salesInvoiceService,
                             ArInvoiceRepository arInvoices,
                             CustomerRepository customers,
                             PaymentTermsRepository paymentTermsRepo,
                             CompanyRepository companies,
                             AuditService audit,
                             CompanyCalendar calendar) {
        this.salesInvoiceService = salesInvoiceService;
        this.arInvoices          = arInvoices;
        this.customers           = customers;
        this.paymentTermsRepo    = paymentTermsRepo;
        this.companies           = companies;
        this.audit               = audit;
        this.calendar            = calendar;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void createOpenItemIfCredit(DomainEvent event, SaleFinalisedPayload payload,
                                         Long companyId, Long branchId) {
        // Re-read the invoice totals (never trust payload amounts — mirror SalesPostingHandler)
        InvoicePostingTotalsDto totals = salesInvoiceService
                .findPostingTotalsByUidAndCompany(payload.invoiceUid(), companyId)
                .orElse(null);

        if (totals == null || !"FINALISED".equals(totals.status())) {
            log.warn("ArSalePostedHandler: invoice uid={} not found or not FINALISED in company={} "
                            + "— anomaly. event uid={}", payload.invoiceUid(), companyId, event.getUid());
            return;
        }

        // 3a. Skip cash sales (FR-AR-02, BR-AR-01)
        if (totals.isCashSale()) {
            log.debug("ArSalePostedHandler: invoice uid={} is a cash sale — skipping AR open item",
                    payload.invoiceUid());
            return;
        }

        // 3b. Idempotency backstop: if the open item already exists (partial-unique DB constraint
        //     or a prior race), skip rather than violate the unique index.
        if (arInvoices.findBySalesInvoiceUid(companyId, payload.invoiceUid()).isPresent()) {
            log.debug("ArSalePostedHandler: open item already exists for invoice uid={} — skipping",
                    payload.invoiceUid());
            return;
        }

        // 3c. Resolve due date — priority: PaymentTerms master > paymentTermsDays integer > net-on-receipt
        //     (D-2, ADR-0040: linked term wins; deprecated integer is fallback; net-on-receipt if neither set)
        LocalDate invoiceDate = calendar.dateOf(companyId, totals.finalisedAt());

        Customer customer = totals.customerId() != null
                ? customers.findById(totals.customerId()).orElse(null)
                : null;
        // ADR-0041 D1 — resolve the PaymentTerms master once (customer default), then derive the due
        // date and the inherited settlement-discount fields via the shared calculator.
        PaymentTerms terms = (customer != null && customer.getPaymentTermsId() != null)
                ? paymentTermsRepo.findById(customer.getPaymentTermsId()).orElse(null)
                : null;
        Integer netDaysFallback = customer != null ? customer.getPaymentTermsDays() : null;
        LocalDate dueDate = PaymentTermsDueDateCalculator.derive(invoiceDate, terms, netDaysFallback);

        // 3d. Create the open item — NO GL POST (D-5, BR-AR-02)
        // Use outstandingAmount from totals if present; fall back to grossTotalAmount (D-10 v1 default)
        BigDecimal receivable = totals.outstandingAmount() != null
                ? totals.outstandingAmount()
                : totals.grossTotalAmount();

        ArInvoice inv = new ArInvoice(
                companyId, branchId, totals.customerId(),
                // The open item carries the sales invoice number as its own document number, so
                // statements, the AR invoice list and receipt allocation can name it.
                ArInvoiceSource.SALE, payload.invoiceUid(), payload.invoiceNumber(),
                receivable, totals.currency(),
                invoiceDate, dueDate, null /* SYSTEM — no user actor */);

        // ADR-0036 D-4 FX triple stamp (fix for I-3/I-4 violations):
        // Use the SAME rate the SalesPostingHandler used (stamped on the invoice at finalise).
        // For a base-currency invoice fxRate==1 → base==face → identical behaviour (I-5).
        // Derive baseReceivable from receivable × fxRate so the AR sub-ledger base value
        // matches the DR-AR base posted in the SALES journal (mirror BillMatchServiceImpl).
        // A foreign (currency != base) open item must NEVER persist with fxRate=1 / base NULL.
        BigDecimal invoiceFxRate = totals.fxRate() != null ? totals.fxRate() : BigDecimal.ONE;
        inv.setFxRate(invoiceFxRate);
        inv.setRateAt(totals.rateAt());

        // Resolve base minor units for HALF_UP rounding (TZS=0, most others=2).
        String baseCurrency = companies.findById(companyId)
                .map(c -> c.getBaseCurrency()).orElse("TZS");
        int baseScale = baseMinorUnits(baseCurrency);
        BigDecimal baseReceivable = receivable.multiply(invoiceFxRate)
                .setScale(baseScale, RoundingMode.HALF_UP);
        inv.setBaseOriginalAmount(baseReceivable);
        inv.setBaseOutstandingAmount(baseReceivable);

        // ADR-0041 D1 — settlement-discount fields inherited from the customer's payment terms.
        // Data-only (no GL leg). Null when the term carries no early-payment discount.
        if (terms != null) {
            inv.setSettlementDiscountDueDate(
                    PaymentTermsDueDateCalculator.settlementDiscountDueDate(invoiceDate, terms));
            inv.setSettlementDiscountAmount(
                    PaymentTermsDueDateCalculator.settlementDiscountAmount(receivable, terms));
        }

        // Fail loud: a foreign open item must not persist with fxRate=1 / base NULL (I-6 guard).
        if (!totals.currency().equals(baseCurrency)
                && invoiceFxRate.compareTo(BigDecimal.ONE) == 0
                && (totals.fxRate() == null || totals.fxRate().compareTo(BigDecimal.ONE) == 0)) {
            // fxRate defaulted to 1 for a foreign currency — no rate was stamped; this is an anomaly.
            log.warn("ArSalePostedHandler: WARN — foreign AR open item for invoice uid={} currency={} "
                    + "has fxRate=1 / base=face. The invoice may not have been FX-stamped at finalise. "
                    + "Persisting as-is; realize this will cause incorrect realized FX on settlement.",
                    payload.invoiceUid(), totals.currency());
        }

        inv = arInvoices.save(inv);

        audit.record(AuditEvent.of(AuditActions.AR_OPENITEM_CREATE, "ar_invoices",
                        inv.getId(), inv.getUid())
                .detail(Map.of(
                        "sourceInvoiceUid", payload.invoiceUid(),
                        "amount", receivable.toPlainString(),
                        "fxRate", invoiceFxRate.toPlainString(),
                        "baseAmount", baseReceivable.toPlainString(),
                        "actor", "SYSTEM")));

        log.debug("ArSalePostedHandler: open item uid={} created for invoice uid={} amount={}",
                inv.getUid(), payload.invoiceUid(), receivable);
    }

    /** Minor-unit scale for HALF_UP rounding of base amounts (mirrors ArReceiptServiceImpl). */
    private static int baseMinorUnits(String currencyCode) {
        if (currencyCode == null) return 2;
        return switch (currencyCode) {
            case "TZS", "JPY", "KRW" -> 0;
            case "BHD", "KWD", "OMR" -> 3;
            default -> 2;
        };
    }

}
