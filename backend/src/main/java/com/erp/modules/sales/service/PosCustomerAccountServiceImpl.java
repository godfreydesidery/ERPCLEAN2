package com.erp.modules.sales.service;

import com.erp.modules.ar.domain.dto.ArBalanceDto;
import com.erp.modules.ar.domain.dto.ArInvoiceDto;
import com.erp.modules.ar.domain.dto.ArReceiptDto;
import com.erp.modules.ar.domain.dto.RecordReceiptRequest;
import com.erp.modules.ar.service.ArBalanceService;
import com.erp.modules.ar.service.ArInvoiceService;
import com.erp.modules.ar.service.ArReceiptService;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.parties.domain.entity.Customer;
import com.erp.modules.parties.domain.enums.CreditStatus;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.sales.domain.dto.PosCustomerAccountDto;
import com.erp.modules.sales.domain.dto.PosDebtPaymentDto;
import com.erp.modules.sales.domain.dto.PosDebtPaymentRequest;
import com.erp.modules.sales.domain.entity.PosSaleIdempotency;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.PosTill;
import com.erp.modules.sales.domain.enums.PosSessionStatus;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.repository.PosSaleIdempotencyRepository;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.PosTillRepository;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.money.Money;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * G-44 — credit at the till, the account half (owner ruling 2026-12-23).
 *
 * <p><b>Balance.</b> What the cashier sees when a named customer is picked: the AR balance
 * ({@link ArBalanceService}, the same seam finalise reads for the credit-limit check), the overdue
 * part of the open invoices, and the limit with what is left of it — worked out by
 * {@link CreditExposureCalculator}, so the figure on the till and the check at finalise agree.
 *
 * <p><b>Debt payments.</b> An ordinary AR receipt ({@link ArReceiptService#recordAndAllocate},
 * {@code AUTO} = oldest open invoice first, BR-AR-03), so the ledger, the AR sub-ledger and the
 * customer statement treat it exactly like a receipt keyed in the back office. Two things are
 * specific to the till:
 * <ul>
 *   <li>It is taken on the caller's OWN open session, on a switched-on till. A CASH receipt carries
 *       the session's reference ({@link TillDebtReference}), which is how the session counts that
 *       cash into what the drawer should hold — otherwise it would show as an overage at cash-up
 *       and post a false gain.</li>
 *   <li>It is idempotent on the client's key, stored in {@code pos_sale_idempotency} under its own
 *       {@code DEBT:} namespace (as item returns use {@code RET:}), so a retried request after a
 *       lost answer never records the money twice. No schema change.</li>
 * </ul>
 *
 * <p>Only {@code findByUid}/{@code findByCompanyIdAnd...}/{@code findScopedById} lookups are used:
 * scope always comes from the loaded row (TenantScopingRulesTest).
 */
@Service
@Transactional
public class PosCustomerAccountServiceImpl implements PosCustomerAccountService {

    /** Marker-key prefix in {@code pos_sale_idempotency}; keeps debt-payment keys apart. */
    static final String KEY_PREFIX = "DEBT:";

    /** idem_key is VARCHAR(80); the prefix takes five of them. */
    private static final int MAX_KEY_LENGTH = 80 - KEY_PREFIX.length();

    /** Tenders a till takes for a debt (owner ruling: the existing cash/mobile/card). */
    private static final Set<TenderType> DEBT_TENDERS =
            EnumSet.of(TenderType.CASH, TenderType.MOBILE_MONEY, TenderType.CARD);

    private final PosSessionRepository sessions;
    private final PosTillRepository tills;
    private final CustomerRepository customers;
    private final CompanyRepository companies;
    private final ArBalanceService arBalance;
    private final ArInvoiceService arInvoices;
    private final ArReceiptService arReceipts;
    private final CreditExposureCalculator creditExposure;
    private final CompanyCalendar calendar;
    private final ScopeGuard scopeGuard;
    private final PosSaleIdempotencyRepository idempotency;
    private final MobileTillGuard mobileTillGuard;
    /** ADR-0077. */
    private final PosTenderAccountService tenderAccounts;

    public PosCustomerAccountServiceImpl(PosSessionRepository sessions,
                                         PosTillRepository tills,
                                         CustomerRepository customers,
                                         CompanyRepository companies,
                                         ArBalanceService arBalance,
                                         ArInvoiceService arInvoices,
                                         ArReceiptService arReceipts,
                                         CreditExposureCalculator creditExposure,
                                         CompanyCalendar calendar,
                                         ScopeGuard scopeGuard,
                                         PosSaleIdempotencyRepository idempotency,
                                         MobileTillGuard mobileTillGuard,
                                         PosTenderAccountService tenderAccounts) {
        this.tenderAccounts = tenderAccounts;
        this.sessions = sessions;
        this.tills = tills;
        this.customers = customers;
        this.companies = companies;
        this.arBalance = arBalance;
        this.arInvoices = arInvoices;
        this.arReceipts = arReceipts;
        this.creditExposure = creditExposure;
        this.calendar = calendar;
        this.scopeGuard = scopeGuard;
        this.idempotency = idempotency;
        this.mobileTillGuard = mobileTillGuard;
    }

    // -------------------------------------------------------------------------
    // Balance
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public PosCustomerAccountDto account(String customerUid) {
        Customer customer = customers.findByUid(customerUid)
                .orElseThrow(() -> new NotFoundException("Customer not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), customer.getCompanyId());
        Long companyId = customer.getCompanyId();
        LocalDate today = calendar.today(companyId);

        ArBalanceDto balance = arBalance.currentBalance(companyId, customer.getId());
        String base = balance.currency();
        BigDecimal outstanding = orZero(balance.balance());

        BigDecimal overdue = BigDecimal.ZERO;
        for (ArInvoiceDto item : arInvoices.listOpenForCustomer(companyId, customer.getId(), null)) {
            if (base != null && base.equals(item.currency())
                    && item.dueDate() != null && item.dueDate().isBefore(today)
                    && item.outstandingAmount() != null) {
                overdue = overdue.add(item.outstandingAmount());
            }
        }

        boolean creditAccount = customer.getCustomerKind() == CustomerKind.CREDIT_ACCOUNT;
        boolean onHold = isOnHold(customer);
        boolean creditAllowed = creditAccount && !onHold;

        BigDecimal limit = null;
        BigDecimal available = null;
        String message = null;
        Money creditLimit = customer.getCreditLimit();
        if (creditAccount && creditLimit != null && creditLimit.isPresent()
                && creditLimit.getAmount().signum() > 0) {
            CreditExposureCalculator.Assessment a = creditExposure.assess(companyId,
                    customer.getId(), BigDecimal.ZERO, base, creditLimit, today);
            if (a.rateMissing() || a.creditLimitBase() == null) {
                limit = creditLimit.getAmount();
                message = CreditExposureCalculator.missingRateSentence(a.missingRateCurrencies());
            } else {
                limit = a.creditLimitBase();
                available = limit.subtract(a.exposure()).max(BigDecimal.ZERO);
                if (creditAllowed && available.signum() == 0) {
                    message = "This customer has reached their credit limit. Anything more on"
                            + " account needs a manager's approval.";
                }
            }
        }
        if (!creditAccount) {
            message = "This customer has no credit account, so they pay in full at the till.";
        } else if (onHold) {
            message = "This customer's account is on hold, so they cannot buy on account.";
        }

        return new PosCustomerAccountDto(customer.getUid(), customer.getDisplayName(),
                customer.getCustomerKind().name(), creditAllowed, onHold,
                onHold ? customer.getCreditHoldReason() : null, base, outstanding, overdue,
                limit, available, message);
    }

    // -------------------------------------------------------------------------
    // Debt payment
    // -------------------------------------------------------------------------

    @Override
    public PosDebtPaymentDto takeDebtPayment(String sessionUid, String idempotencyKey,
                                             PosDebtPaymentRequest req) {
        PosSession session = sessions.findByUid(sessionUid)
                .orElseThrow(() -> NotFoundException.of("PosSession", sessionUid));
        RequestContext.Principal caller = RequestContext.get();
        scopeGuard.assertCanActIn(caller, session.getCompanyId());
        Long companyId = session.getCompanyId();

        // Idempotency FIRST, as for a sale (K11): "was this payment already recorded?" must be
        // answerable whatever has happened to the session since.
        String key = markerKey(idempotencyKey);
        if (key != null) {
            var claimed = idempotency.findByCompanyIdAndIdemKey(companyId, key);
            if (claimed.isPresent()) {
                return replay(claimed.get(), session, caller);
            }
            if (idempotency.tryReserve(companyId, key) == 0) {
                var marker = idempotency.findByCompanyIdAndIdemKey(companyId, key)
                        .orElseThrow(PosCustomerAccountServiceImpl::inFlight);
                return replay(marker, session, caller);
            }
        }

        requireOwnOpenSession(session, caller);

        Customer customer = customers.findByCompanyIdAndUid(companyId, req.customerUid())
                .orElseThrow(() -> new NotFoundException("Customer not found."));
        if (customer.getCustomerKind() != CustomerKind.CREDIT_ACCOUNT) {
            throw new ConflictException("Debt payments are taken for customers with a credit"
                    + " account. This customer pays in full at the till.");
        }
        TenderType tender = req.tenderType();
        if (tender == null || !DEBT_TENDERS.contains(tender)) {
            throw new ConflictException(
                    "A debt payment can be taken in cash, mobile money or card.");
        }
        String reference = req.reference() == null || req.reference().isBlank()
                ? null : req.reference().strip();
        // As on a sale: a card approval number is kept when given, but never insisted on.
        if (tender == TenderType.MOBILE_MONEY && reference == null) {
            throw new ConflictException(
                    "Enter the mobile money reference for this payment.");
        }
        if (req.amount() == null || req.amount().signum() <= 0) {
            throw new ConflictException("Enter the amount the customer is paying.");
        }

        var company = companies.findScopedById(companyId)
                .orElseThrow(() -> new NotFoundException("Company not found."));
        // Cash carries the session's reference so the drawer count includes it; mobile money and
        // card keep the transaction code the cashier typed, which is how they are traced later.
        String bankReference = tender == TenderType.CASH
                ? TillDebtReference.of(session.getSessionNumber())
                : reference;

        ArReceiptDto receipt = arReceipts.recordAndAllocate(new RecordReceiptRequest(
                company.getUid(), customer.getUid(), req.amount(), company.getBaseCurrency(),
                calendar.today(companyId), tender.name(), bankReference, null,
                // Same account as a sale paid this way; none set = the company default, as before.
                tenderAccounts.receiptAccountUidFor(companyId, session.getBranchId(),
                        session.getPosTillId(), tender).orElse(null),
                null, null, null, RecordReceiptRequest.MODE_AUTO));

        if (key != null) {
            idempotency.stampInvoiceUid(companyId, key, receipt.uid());
        }
        return toDto(receipt, customer, session, caller);
    }

    /**
     * The till must be switched on, the session open, and the caller must be the cashier on it:
     * money taken into a drawer belongs to the person who will count that drawer.
     */
    private void requireOwnOpenSession(PosSession session, RequestContext.Principal caller) {
        PosTill till = tills.findByCompanyIdAndId(session.getCompanyId(), session.getPosTillId())
                .orElse(null);
        if (till != null && till.getStatus() != MasterStatus.ACTIVE) {
            throw new ConflictException("This till has been switched off, so it cannot take"
                    + " payments. Ask your manager to switch it back on.");
        }
        MobileTillGuard.Refusal refusal = mobileTillGuard.refusal(till, caller);
        if (refusal != null) {
            throw new ConflictException(refusal.message());
        }
        if (session.getStatus() != PosSessionStatus.OPEN) {
            throw new ConflictException("This till session is closed. Open a new session to take"
                    + " the payment.");
        }
        Long callerId = caller == null ? null : caller.userId();
        if (callerId == null || !callerId.equals(session.getCashierId())) {
            throw new ForbiddenException("Take a debt payment on your own till session.");
        }
    }

    /** An already-used key: the receipt it recorded, or "still being recorded". */
    private PosDebtPaymentDto replay(PosSaleIdempotency marker, PosSession session,
                                     RequestContext.Principal caller) {
        if (marker.getInvoiceUid() == null) {
            throw inFlight();
        }
        ArReceiptDto receipt = arReceipts.getByUid(marker.getInvoiceUid());
        Customer customer = customers.findByCompanyIdAndId(session.getCompanyId(),
                        receipt.customerId())
                .orElseThrow(() -> new NotFoundException("Customer not found."));
        return toDto(receipt, customer, session, caller);
    }

    private PosDebtPaymentDto toDto(ArReceiptDto receipt, Customer customer, PosSession session,
                                    RequestContext.Principal caller) {
        List<PosDebtPaymentDto.Allocation> lines = new ArrayList<>();
        if (receipt.allocations() != null) {
            for (var a : receipt.allocations()) {
                String number = null;
                if (a.arInvoiceUid() != null) {
                    number = arInvoices.getByUid(a.arInvoiceUid()).documentNo();
                }
                lines.add(new PosDebtPaymentDto.Allocation(number, a.allocatedAmount()));
            }
        }
        BigDecimal balanceAfter = orZero(
                arBalance.currentBalance(session.getCompanyId(), customer.getId()).balance());
        boolean cash = TenderType.CASH.name().equals(receipt.tenderType());
        return new PosDebtPaymentDto(receipt.uid(), receipt.receiptNumber(), receipt.receiptDate(),
                customer.getUid(), customer.getDisplayName(), receipt.currency(), receipt.amount(),
                receipt.tenderType(), cash ? null : receipt.bankReference(), lines,
                orZero(receipt.unallocatedAmount()), balanceAfter, session.getUid(),
                caller == null ? null : caller.username());
    }

    private static String markerKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return null;
        }
        String key = idempotencyKey.strip();
        if (key.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException("That payment reference is not valid.");
        }
        return KEY_PREFIX + key;
    }

    private static ConflictException inFlight() {
        return new ConflictException("This payment is still being recorded. Wait a moment, then"
                + " check the customer's balance before taking it again.");
    }

    private static boolean isOnHold(Customer customer) {
        CreditStatus status = customer.getCreditStatus();
        return customer.isManualHold()
                || status == CreditStatus.ON_HOLD
                || status == CreditStatus.STOPPED;
    }

    private static BigDecimal orZero(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }
}
