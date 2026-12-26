package com.erp.modules.ap.service;

import com.erp.modules.ap.domain.dto.ApPaymentDto;
import com.erp.modules.ap.domain.dto.ApPaymentDto.PaymentAllocationDto;
import com.erp.modules.ap.domain.dto.PaySingleBillRequest;
import com.erp.modules.ap.domain.dto.PaymentRunRequest;
import com.erp.modules.ap.domain.entity.ApPayment;
import com.erp.modules.ap.domain.entity.ApPaymentAllocation;
import com.erp.modules.ap.domain.entity.PaymentRun;
import com.erp.modules.ap.domain.entity.SupplierBill;
import com.erp.modules.ap.domain.enums.ApPaymentKind;
import com.erp.modules.ap.domain.enums.ApPaymentStatus;
import com.erp.modules.ap.domain.enums.DirectReceiptRatificationState;
import com.erp.modules.ap.domain.enums.PaymentRunStatus;
import com.erp.modules.ap.domain.enums.SupplierBillStatus;
import com.erp.modules.ap.repository.ApPaymentAllocationRepository;
import com.erp.modules.ap.repository.ApPaymentRepository;
import com.erp.modules.ap.repository.PaymentRunRepository;
import com.erp.modules.ap.repository.SupplierBillRepository;
import com.erp.modules.approvals.domain.dto.PendingOperationDraft;
import com.erp.modules.approvals.domain.enums.PendingOperationType;
import com.erp.modules.approvals.service.ApprovalRequirement;
import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDraft.LineDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.cashbank.domain.dto.CashAccountGlResolutionDto;
import com.erp.modules.cashbank.domain.enums.CashTxnDirection;
import com.erp.modules.cashbank.domain.enums.CashTxnType;
import com.erp.modules.cashbank.repository.CashBankAccountRepository;
import com.erp.modules.cashbank.service.CashBankAccountResolver;
import com.erp.modules.cashbank.service.CashTransactionRecorder;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.parties.repository.SupplierRepository;
import com.erp.modules.tax.domain.dto.WhtCaptureResultDto;
import com.erp.modules.tax.service.WhtCaptureService;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.money.ConvertedAmount;
import com.erp.platform.common.money.CurrencyConversionService;
import com.erp.platform.common.repository.Lookups;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AP payment engine (ADR-0015 D-3/D-4/D-5).
 *
 * <p>Settles open bills (SELECT FOR UPDATE via repo — no-double-pay, NFR-AP-04).
 * GL: DR Accounts Payable / CR Cash — posted synchronously; GL failure rolls back atomically.
 *
 * <p>ADR-0036 T3: when the payment currency differs from base, a realized FX gain/loss leg is
 * injected as a base-currency balancing plug (D-5). All GL legs are in base currency so the
 * GL engine ({@code GLPostingServiceImpl}) is byte-untouched. When settlement currency == base the
 * FX plug is zero and OMITTED (single-currency path byte-identical, D-8).
 *
 * <p>AP FX math (mirror of AR, signs inverted):
 * <ul>
 *   <li>DR AP control = Σ base_relieved (original bill rate — the base we originally booked)</li>
 *   <li>CR Cash       = Σ base_settled  (settlement rate)</li>
 *   <li>FX delta = base_settled − base_relieved</li>
 *   <li>positive delta (we pay MORE base than booked) → FX LOSS → DR REALIZED_FX_LOSS</li>
 *   <li>negative delta (we pay LESS base than booked)  → FX GAIN → CR REALIZED_FX_GAIN</li>
 * </ul>
 */
@Service
@Transactional
public class ApPaymentServiceImpl implements ApPaymentService {

    private final SupplierBillRepository        bills;
    private final ApPaymentRepository           payments;
    private final ApPaymentAllocationRepository allocations;
    private final PaymentRunRepository          paymentRuns;
    private final CompanyRepository             companies;
    private final SupplierRepository            suppliers;
    private final ApBillNumberGenerator         numbers;
    private final GLPostingService              glPosting;
    private final GLConfigResolver              glConfig;
    private final CashBankAccountResolver       cashBankAccountResolver;
    /**
     * Reads back the cash/bank account a payment actually posted to so the response can NAME it
     * (UAT, 2026-08). Read-only, company-scoped, and never used to choose an account — that stays
     * with {@link CashBankAccountResolver}.
     */
    private final CashBankAccountRepository     cashAccounts;
    private final CashTransactionRecorder       cashTxnRecorder;
    private final WhtCaptureService             whtCapture;
    private final CurrencyConversionService     fxConversion;
    /**
     * K3 follow-up — holds cash for a bill whose goods were received without an LPO until a manager
     * ratifies the delivery. See {@link DirectReceiptRatificationGuard} for why the block lives here
     * and not at bill entry.
     */
    private final DirectReceiptRatificationGuard ratification;
    private final ScopeGuard                    scopeGuard;
    private final AuditService                  audit;
    /** ADR-0084 B-1: the gate on payments a user posts directly. */
    private final ApprovalRequirement           approvals;

    public ApPaymentServiceImpl(SupplierBillRepository bills,
                                 ApPaymentRepository payments,
                                 ApPaymentAllocationRepository allocations,
                                 PaymentRunRepository paymentRuns,
                                 CompanyRepository companies,
                                 SupplierRepository suppliers,
                                 ApBillNumberGenerator numbers,
                                 GLPostingService glPosting,
                                 GLConfigResolver glConfig,
                                 CashBankAccountResolver cashBankAccountResolver,
                                 CashBankAccountRepository cashAccounts,
                                 CashTransactionRecorder cashTxnRecorder,
                                 WhtCaptureService whtCapture,
                                 CurrencyConversionService fxConversion,
                                 DirectReceiptRatificationGuard ratification,
                                 ScopeGuard scopeGuard,
                                 AuditService audit,
                                 ApprovalRequirement approvals) {
        this.bills                   = bills;
        this.payments                = payments;
        this.allocations             = allocations;
        this.paymentRuns             = paymentRuns;
        this.companies               = companies;
        this.suppliers               = suppliers;
        this.numbers                 = numbers;
        this.glPosting               = glPosting;
        this.glConfig                = glConfig;
        this.cashBankAccountResolver = cashBankAccountResolver;
        this.cashAccounts            = cashAccounts;
        this.cashTxnRecorder         = cashTxnRecorder;
        this.whtCapture              = whtCapture;
        this.fxConversion            = fxConversion;
        this.ratification            = ratification;
        this.scopeGuard              = scopeGuard;
        this.audit                   = audit;
        this.approvals               = approvals;
    }

    // -------------------------------------------------------------------------
    // paySingle
    // -------------------------------------------------------------------------

    @Override
    public ApPaymentDto paySingle(PaySingleBillRequest req) {
        PreparedPayment prepared = prepareSingle(req);
        approvals.assertNotRequired(PendingOperationType.SUPPLIER_PAYMENT, prepared.companyId(),
                prepared.baseAmount(), prepared.branchIds(branchId()));
        return postSingle(req, prepared, branchId());
    }

    @Override
    public ApPaymentDto paySingleApproved(PaySingleBillRequest req, Long branchId) {
        return postSingle(req, prepareSingle(req), branchId);
    }

    @Override
    public PendingOperationDraft<PaySingleBillRequest> previewSingle(PaySingleBillRequest req) {
        PreparedPayment prepared = prepareSingle(req);
        cashBankAccountResolver.resolve(prepared.companyId(), req.cashBankAccountUid());
        SupplierBill bill = prepared.bills().get(0);
        return new PendingOperationDraft<>(prepared.companyId(), null, prepared.branchIds(null),
                "Pay " + supplierName(prepared.companyId(), bill.getSupplierId()) + ", "
                        + billLabel(bill) + ", " + prepared.currency() + " " + req.amount().toPlainString(),
                prepared.baseAmount(), baseCurrency(req.companyUid()), req);
    }

    /**
     * What a payment comes to once every check has passed: shared by the direct post, the preview
     * sent for approval and the post after approval, so all three apply the same rules.
     *
     * @param baseAmount the total in the company currency, which approval policies are in
     */
    private record PreparedPayment(Long companyId, Long supplierId, List<SupplierBill> bills,
                                   Map<Long, BigDecimal> amountByBill, BigDecimal total,
                                   String currency, ConvertedAmount settlement,
                                   BigDecimal baseAmount, int held) {

        /** A policy of the bill's branch counts as much as one of the branch it is paid from. */
        List<Long> branchIds(Long payingBranchId) {
            List<Long> ids = new ArrayList<>();
            ids.add(payingBranchId);
            bills.forEach(b -> ids.add(b.getBranchId()));
            return ids;
        }
    }

    private PreparedPayment prepareSingle(PaySingleBillRequest req) {
        Long companyId = resolveCompany(req.companyUid());
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);

        // SELECT FOR UPDATE via findOpenByUids — prevents concurrent payment
        List<SupplierBill> open = bills.findOpenByUids(companyId,
                List.of(req.supplierBillUid()));
        if (open.isEmpty()) {
            // The bill exists but is not in a payable state (HELD, DRAFT, PAID): say why, as a
            // business-rule refusal — "not found" sent the clerk looking for a bill that is there.
            bills.findByCompanyIdAndUid(companyId, req.supplierBillUid())
                    .ifPresent(b -> {
                        throw new ConflictException(notPayableMessage(b.getStatus()));
                    });
            // supplierBillUid intentionally not surfaced (error-hygiene rule)
            throw NotFoundException.of("SupplierBill", req.supplierBillUid());
        }
        SupplierBill bill = open.get(0);

        // K3 follow-up — hold the cash until the direct receipt behind this bill has been ratified.
        // The caller named this one bill, so refuse it outright rather than quietly doing nothing.
        assertRatified(bill);

        if (bill.getOutstandingAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException("This bill has zero outstanding amount.");
        }
        // AP-18: an amount above what is owed used to be cut down silently to the outstanding
        // balance, so the books showed less cash out than really left. Refuse it and say why.
        if (req.amount().compareTo(bill.getOutstandingAmount()) > 0) {
            throw new ConflictException("The amount entered (" + req.amount().toPlainString()
                    + ") is more than this bill's outstanding balance ("
                    + bill.getOutstandingAmount().toPlainString()
                    + "). Enter at most the outstanding balance.");
        }
        BigDecimal toAllocate = req.amount();
        assertWhtFits(req.whtTypeUid(), req.whtAmount(), toAllocate);

        String currency = bill.getCurrency().value();
        // Resolve settlement rate (identity short-circuit when currency == base)
        ConvertedAmount settlementConv = fxConversion.toBase(
                BigDecimal.ONE, currency, companyId, req.paymentDate());
        return new PreparedPayment(companyId, bill.getSupplierId(), open,
                Map.of(bill.getId(), toAllocate), toAllocate, currency, settlementConv,
                inBase(toAllocate, settlementConv), 0);
    }

    private ApPaymentDto postSingle(PaySingleBillRequest req, PreparedPayment prepared, Long branchId) {
        Long companyId = prepared.companyId();
        SupplierBill bill = prepared.bills().get(0);
        BigDecimal toAllocate = prepared.total();
        String currency = prepared.currency();
        String payNum   = numbers.nextPayment(companyId);
        ConvertedAmount settlementConv = prepared.settlement();
        BigDecimal settlementRate = settlementConv.rate();
        int baseScale = baseMinorUnits(currency);

        ApPayment payment = new ApPayment(
                companyId, branchId, bill.getSupplierId(),
                payNum, ApPaymentKind.SINGLE,
                req.paymentDate(), toAllocate, currency,
                req.tenderType(), req.bankReference(), actorId());
        // Stamp settlement rate on payment header (ADR-0036 D-4)
        payment.setFxRate(settlementRate);
        payment.setRateAt(settlementConv.rateAt());
        payment = payments.save(payment);

        // Compute per-allocation base amounts
        BigDecimal billRate = bill.getFxRate() != null ? bill.getFxRate() : BigDecimal.ONE;
        BigDecimal baseRelieved  = toAllocate.multiply(billRate)
                .setScale(baseScale, RoundingMode.HALF_UP);
        BigDecimal baseSettled   = toAllocate.multiply(settlementRate)
                .setScale(baseScale, RoundingMode.HALF_UP);

        // Allocate to bill — capture base columns (V78) + settlement discount / write-off (D1, data-only)
        ApPaymentAllocation alloc = new ApPaymentAllocation(
                companyId, payment.getId(), bill.getId(), toAllocate,
                req.discountAmount(), req.writeOffAmount(), actorId());
        alloc.setBaseAllocatedAmount(baseSettled);
        alloc.setSettlementRate(settlementRate);
        allocations.save(alloc);

        // Update bill outstanding + base_outstanding_amount + status
        bill.setOutstandingAmount(bill.getOutstandingAmount().subtract(toAllocate));
        BigDecimal currentBase = bill.getBaseOutstandingAmount() != null
                ? bill.getBaseOutstandingAmount() : bill.getGrossAmount();
        bill.setBaseOutstandingAmount(currentBase.subtract(baseRelieved).max(BigDecimal.ZERO));
        bill.setStatus(billStatusAfterPayment(bill.getOutstandingAmount()));
        bills.save(bill);

        // D-9: set on-account tracking — for a normal single-bill payment, toAllocate == amount
        // so unallocated == 0 and status == ALLOCATED. For a partial payment the remainder stays.
        BigDecimal unallocated = payment.getAmount().subtract(toAllocate);
        payment.setUnallocatedAmount(unallocated);
        payment.setStatus(derivePaymentStatus(unallocated, payment.getAmount(), toAllocate));

        // GL: DR AP / CR Cash (+FX leg if applicable)
        JournalEntryDto posted = postPaymentToGl(
                payment, companyId, bill.getBranchId(), currency,
                req.cashBankAccountUid(), bill.getSupplierId(),
                req.whtTypeUid(), req.whtAmount(),
                baseRelieved, baseSettled);
        payment.setGlEntryUid(posted.uid());
        payment = payments.save(payment);

        audit.record(AuditEvent.of(AuditActions.AP_PAYMENT_MAKE, "ap_payments",
                        payment.getId(), payment.getUid())
                .detail(Map.of("paymentNumber", payNum,
                        "amount", toAllocate.toPlainString(),
                        "billUid", req.supplierBillUid())));

        List<ApPaymentAllocation> allocList = allocations.findByApPaymentId(payment.getId());
        return toDto(payment, allocList, bills, accountRef(payment));
    }

    // -------------------------------------------------------------------------
    // paymentRun
    // -------------------------------------------------------------------------

    @Override
    public ApPaymentDto paymentRun(PaymentRunRequest req) {
        PreparedPayment prepared = prepareRun(req);
        approvals.assertNotRequired(PendingOperationType.PAYMENT_RUN, prepared.companyId(),
                prepared.baseAmount(), prepared.branchIds(branchId()));
        return postRun(req, prepared, branchId());
    }

    @Override
    public ApPaymentDto paymentRunApproved(PaymentRunRequest req, Long branchId) {
        return postRun(req, prepareRun(req), branchId);
    }

    @Override
    public PendingOperationDraft<PaymentRunRequest> previewRun(PaymentRunRequest req) {
        PreparedPayment prepared = prepareRun(req);
        cashBankAccountResolver.resolve(prepared.companyId(), req.cashBankAccountUid());
        // Fixed to the bills and amounts seen now: "everything due by Friday" would otherwise pay
        // bills entered after the approver looked.
        Map<String, BigDecimal> amounts = new LinkedHashMap<>();
        prepared.bills().forEach(b -> amounts.put(b.getUid(), prepared.amountByBill().get(b.getId())));
        PaymentRunRequest fixed = new PaymentRunRequest(req.companyUid(), req.supplierUid(),
                req.dueOnOrBefore(), req.paymentDate(), req.tenderType(), req.bankReference(),
                List.copyOf(amounts.keySet()), req.cashBankAccountUid(), req.whtTypeUid(),
                req.whtAmount(), amounts);

        List<Long> supplierIds = prepared.bills().stream().map(SupplierBill::getSupplierId).distinct().toList();
        String who = supplierIds.size() == 1 ? supplierName(prepared.companyId(), supplierIds.get(0))
                : supplierIds.size() + " suppliers";
        int count = prepared.bills().size();
        return new PendingOperationDraft<>(prepared.companyId(), null, prepared.branchIds(null),
                "Payment run: " + who + ", " + count + (count == 1 ? " bill, " : " bills, ")
                        + prepared.currency() + " " + prepared.total().toPlainString(),
                prepared.baseAmount(), baseCurrency(req.companyUid()), fixed);
    }

    private PreparedPayment prepareRun(PaymentRunRequest req) {
        Long companyId = resolveCompany(req.companyUid());
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);

        Long supplierId = null;
        if (req.supplierUid() != null && !req.supplierUid().isBlank()) {
            supplierId = suppliers.findByCompanyIdAndUid(companyId, req.supplierUid())
                    .map(s -> s.getId())
                    .orElseThrow(() -> new NotFoundException("Supplier not found."));
        }

        // Select bills (SELECT FOR UPDATE)
        boolean billsNamedByCaller = req.billUids() != null && !req.billUids().isEmpty();
        List<SupplierBill> openBills;
        if (billsNamedByCaller) {
            openBills = bills.findOpenByUids(companyId, req.billUids());
        } else if (supplierId != null) {
            openBills = bills.findOpenForPayment(companyId, supplierId, req.dueOnOrBefore());
        } else {
            openBills = bills.findOpenForPaymentAllSuppliers(companyId, req.dueOnOrBefore());
        }

        if (billsNamedByCaller) {
            // The caller NAMED these bills: one that is on hold / not yet approved / already paid
            // must be refused with the reason, never silently left out of the run.
            java.util.Set<String> payable = openBills.stream()
                    .map(SupplierBill::getUid).collect(Collectors.toSet());
            for (String uid : req.billUids()) {
                if (uid != null && !payable.contains(uid)) {
                    final Long cid = companyId;
                    bills.findByCompanyIdAndUid(cid, uid).ifPresent(b -> {
                        throw new ConflictException(
                                (b.getSupplierInvoiceNo() != null
                                        ? "Bill " + b.getSupplierInvoiceNo() + ": " : "")
                                        + notPayableMessage(b.getStatus()));
                    });
                }
            }
        }

        if (openBills.isEmpty()) {
            throw new IllegalStateException("No open bills selected by the payment run criteria.");
        }

        // K3 follow-up — bills whose goods came in without an LPO and whose delivery no manager has
        // ratified yet must not release cash. Which answer is right depends on how the run was built:
        //  - the caller NAMED the bills → refuse the run, so the answer is never silence;
        //  - the run was built from criteria ("everything due by Friday") → drop those bills and pay
        //    the rest. Failing the whole run would let one unratified delivery block every supplier
        //    payment in the company, with no way for the operator to exclude it.
        // Either way the state is already on the bill (SupplierBillDto#directReceiptRatification),
        // so nothing here is news to the AP clerk.
        int held = 0;
        DirectReceiptRatificationGuard.Lookup lookup = ratification.newLookup();
        if (billsNamedByCaller) {
            for (SupplierBill bill : openBills) {
                assertRatified(bill, lookup);
            }
        } else {
            int before = openBills.size();
            openBills = openBills.stream()
                    .filter(b -> !lookup.blocksPayment(b.getPurchaseOrderUid()))
                    .toList();
            held = before - openBills.size();
            if (openBills.isEmpty()) {
                throw new ConflictException(
                        "Nothing in this payment run can be paid yet. "
                                + DirectReceiptRatificationGuard.refusalMessage(
                                        DirectReceiptRatificationState.AWAITING_RATIFICATION));
            }
        }

        // FX adversarial-review HIGH (ADR-0036 D — same-currency guard): a payment run applies ONE
        // settlement rate to every bill (the ApPayment header is single-currency). Mixing currencies
        // would corrupt base-cash + realized FX on every bill but the first. Reject heterogeneous
        // runs early — the caller must split them by currency.
        long distinctCurrencies = openBills.stream()
                .map(SupplierBill::getCurrency)
                .distinct()
                .count();
        if (distinctCurrencies > 1) {
            throw new IllegalStateException(
                    "Payment run bills must share one currency — found " + distinctCurrencies
                    + " distinct currencies. Split the run by currency.");
        }

        String currency = openBills.get(0).getCurrency().value();
        // Resolve settlement rate once for the run
        ConvertedAmount settlementConv = fxConversion.toBase(
                BigDecimal.ONE, currency, companyId, req.paymentDate());

        // AP-07: what each bill receives - its outstanding, or the part-payment the caller named.
        Map<Long, BigDecimal> amountByBill = runAmounts(openBills,
                billsNamedByCaller ? req.billAmounts() : null);

        // Compute total first so the INSERT never violates chk_ap_payment_amount (amount > 0)
        BigDecimal totalPaid = amountByBill.values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // WHT is withheld from ONE supplier and certified to that supplier. A run spanning several
        // suppliers cannot carry one WHT figure (it used to be booked entirely against the first
        // bill's supplier) — refuse it and have the operator run each supplier separately.
        if (hasWht(req.whtTypeUid(), req.whtAmount())
                && openBills.stream().map(SupplierBill::getSupplierId).distinct().count() > 1) {
            throw new IllegalArgumentException(
                    "Withholding tax can only be deducted in a payment run for a single supplier. "
                            + "Run this supplier's bills on their own to withhold tax.");
        }
        assertWhtFits(req.whtTypeUid(), req.whtAmount(), totalPaid);
        return new PreparedPayment(companyId, supplierId, openBills, amountByBill, totalPaid, currency,
                settlementConv, inBase(totalPaid, settlementConv), held);
    }

    private ApPaymentDto postRun(PaymentRunRequest req, PreparedPayment prepared, Long branchId) {
        Long companyId = prepared.companyId();
        List<SupplierBill> openBills = prepared.bills();
        Map<Long, BigDecimal> amountByBill = prepared.amountByBill();
        BigDecimal totalPaid = prepared.total();
        String currency = prepared.currency();
        ConvertedAmount settlementConv = prepared.settlement();
        BigDecimal settlementRate = settlementConv.rate();
        int baseScale = baseMinorUnits(currency);
        String payNum = numbers.nextPayment(companyId);

        // ADR-0041 D3 — create the grouping PaymentRun (DRAFT) before the member payment. The run
        // posts NOTHING to GL (balance-neutral); its member payment does. Stamped POSTED below once
        // the member payment's GL entry succeeds. run_number via the dedicated run sequence.
        PaymentRun run = new PaymentRun(
                companyId, branchId, numbers.nextPaymentRun(companyId), currency, actorId());
        run.setTotalAmount(totalPaid);
        run = paymentRuns.save(run);

        ApPayment payment = new ApPayment(
                companyId, branchId, prepared.supplierId(),
                payNum, ApPaymentKind.PAYMENT_RUN,
                req.paymentDate(), totalPaid, currency,
                req.tenderType(), req.bankReference(), actorId());
        payment.setFxRate(settlementRate);
        payment.setRateAt(settlementConv.rateAt());
        // ADR-0041 D3 — group this payment under the run (soft-FK).
        payment.setPaymentRunId(run.getId());
        payment = payments.save(payment);

        List<ApPaymentAllocation> allocList = new ArrayList<>();
        BigDecimal sumBaseRelieved = BigDecimal.ZERO;
        BigDecimal sumBaseSettled  = BigDecimal.ZERO;

        for (SupplierBill bill : openBills) {
            BigDecimal toAllocate = amountByBill.get(bill.getId());
            BigDecimal billRate   = bill.getFxRate() != null ? bill.getFxRate() : BigDecimal.ONE;
            BigDecimal baseRelieved = toAllocate.multiply(billRate)
                    .setScale(baseScale, RoundingMode.HALF_UP);
            BigDecimal baseSettled  = toAllocate.multiply(settlementRate)
                    .setScale(baseScale, RoundingMode.HALF_UP);

            ApPaymentAllocation alloc = new ApPaymentAllocation(
                    companyId, payment.getId(), bill.getId(), toAllocate, actorId());
            alloc.setBaseAllocatedAmount(baseSettled);
            alloc.setSettlementRate(settlementRate);
            allocList.add(allocations.save(alloc));

            BigDecimal left = bill.getOutstandingAmount().subtract(toAllocate);
            bill.setOutstandingAmount(left);
            if (left.signum() == 0) {
                bill.setBaseOutstandingAmount(BigDecimal.ZERO);
            } else {
                BigDecimal currentBase = bill.getBaseOutstandingAmount() != null
                        ? bill.getBaseOutstandingAmount() : bill.getGrossAmount();
                bill.setBaseOutstandingAmount(
                        currentBase.subtract(baseRelieved).max(BigDecimal.ZERO));
            }
            bill.setStatus(billStatusAfterPayment(left));
            bills.save(bill);

            sumBaseRelieved = sumBaseRelieved.add(baseRelieved);
            sumBaseSettled  = sumBaseSettled.add(baseSettled);
        }

        // D-9: payment run always fully allocates — unallocated == 0, status == ALLOCATED
        payment.setUnallocatedAmount(BigDecimal.ZERO);
        payment.setStatus(ApPaymentStatus.ALLOCATED);

        // For a payment run the WHT applies to the batch total; supplier id from first bill if batch.
        Long runSupplierId = openBills.isEmpty() ? null : openBills.get(0).getSupplierId();
        JournalEntryDto posted = postPaymentToGl(
                payment, companyId, branchId, currency,
                req.cashBankAccountUid(), runSupplierId,
                req.whtTypeUid(), req.whtAmount(),
                sumBaseRelieved, sumBaseSettled);
        payment.setGlEntryUid(posted.uid());
        payment = payments.save(payment);

        // ADR-0041 D3 — the member payment posted; flip the run DRAFT→POSTED (balance-neutral).
        run.setStatus(PaymentRunStatus.POSTED);
        run.setUpdatedAt(java.time.Instant.now());
        run.setUpdatedBy(actorId());
        paymentRuns.save(run);

        audit.record(AuditEvent.of(AuditActions.AP_PAYMENT_MAKE, "ap_payments",
                        payment.getId(), payment.getUid())
                .detail(Map.of("paymentNumber", payNum,
                        "runNumber", run.getRunNumber(),
                        "totalPaid", totalPaid.toPlainString(),
                        "billCount", String.valueOf(openBills.size()),
                        // K3 follow-up: how many bills this run skipped because the direct receipt
                        // behind them is still unratified — so "why wasn't X paid?" is answerable.
                        "billsHeldAwaitingRatification", String.valueOf(prepared.held()))));

        // Echo the account the run drew on. cashBankAccountUid is OPTIONAL on the request and
        // defaults to the company default; without this the posted response never said which one it
        // had landed on, and a run against the wrong account looked identical to a correct one.
        return toDto(payment, allocList, bills, accountRef(payment));
    }

    // -------------------------------------------------------------------------
    // reads
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public ApPaymentDto getByUid(String uid) {
        ApPayment payment = Lookups.orNotFound(payments.findByUid(uid), "ApPayment", uid);
        scopeGuard.assertCanActIn(RequestContext.get(), payment.getCompanyId());
        List<ApPaymentAllocation> allocList = allocations.findByApPaymentId(payment.getId());
        return toDto(payment, allocList, bills, accountRef(payment));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ApPaymentDto> listByCompany(Long companyId, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        Page<ApPayment> page = payments.findByCompanyId(companyId, pageable);
        // Accounts resolved once for the page, not once per row.
        Map<Long, CashAccountRef> accts = accountRefs(page.getContent());
        return page.map(p -> toDto(p, allocations.findByApPaymentId(p.getId()), bills,
                accts.get(p.getCashBankAccountId())));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ApPaymentDto> listBySupplier(Long companyId, Long supplierId, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        Page<ApPayment> page = payments.findByCompanyIdAndSupplierId(companyId, supplierId, pageable);
        Map<Long, CashAccountRef> accts = accountRefs(page.getContent());
        return page.map(p -> toDto(p, allocations.findByApPaymentId(p.getId()), bills,
                accts.get(p.getCashBankAccountId())));
    }

    // -------------------------------------------------------------------------
    // K3 follow-up — direct-receipt ratification gate
    // -------------------------------------------------------------------------

    /**
     * Refuses to release cash against a bill whose backing goods receipt was recorded without an LPO
     * and has not been ratified (or was refused) by a manager.
     *
     * <p>A direct receipt is exempt from PO PRE-approval by design — the goods are already on the
     * dock — and is reviewed afterwards instead. Without this check that review had no teeth on the
     * money: the bill could be entered, matched and paid before anyone opened the request. Entry and
     * matching are deliberately still allowed (the invoice is real, the liability is real); only the
     * irreversible step waits.
     *
     * @throws ConflictException (HTTP 409) with a message that tells the clerk what has to happen
     *                           next and names nothing internal
     */
    private void assertRatified(SupplierBill bill) {
        assertRatified(bill, ratification.newLookup());
    }

    private void assertRatified(SupplierBill bill, DirectReceiptRatificationGuard.Lookup lookup) {
        DirectReceiptRatificationState state = lookup.stateFor(bill.getPurchaseOrderUid());
        if (state.blocksPayment()) {
            throw new ConflictException(
                    "This bill cannot be paid yet. "
                            + DirectReceiptRatificationGuard.refusalMessage(state));
        }
    }

    // -------------------------------------------------------------------------
    // GL posting
    // -------------------------------------------------------------------------

    /**
     * Posts the AP payment journal in base currency.
     *
     * <p>ADR-0036 D-5 math (AP mirror of AR):
     * <ul>
     *   <li>DR AP control  = sumBaseRelieved (original bill rate)</li>
     *   <li>CR Cash        = sumBaseSettled  (settlement rate)</li>
     *   <li>fxDelta = sumBaseSettled − sumBaseRelieved</li>
     *   <li>positive (pay MORE base than booked) → FX LOSS → DR REALIZED_FX_LOSS</li>
     *   <li>negative (pay LESS base than booked) → FX GAIN → CR REALIZED_FX_GAIN</li>
     * </ul>
     *
     * <p>When rate==1 for all bills, fxDelta==0 and no FX leg is emitted — single-currency
     * path byte-identical (D-8).
     *
     * @param sumBaseRelieved Σ(allocated_face × bill_fx_rate)   — base value originally booked
     * @param sumBaseSettled  Σ(allocated_face × settlement_rate) — base value of cash paid
     */
    private JournalEntryDto postPaymentToGl(ApPayment payment, Long companyId,
                                             Long branchId, String currency,
                                             String cashBankAccountUid,
                                             Long supplierId,
                                             String whtTypeUid, BigDecimal whtAmount,
                                             BigDecimal sumBaseRelieved,
                                             BigDecimal sumBaseSettled) {
        String baseCurrency = companies.findById(companyId)
                .map(c -> c.getBaseCurrency())
                .orElseThrow(() -> new IllegalStateException("Company not found."));

        ChartOfAccount apAcct = glConfig.resolve(companyId, GlConfigKey.ACCOUNTS_PAYABLE);

        // ADR-0016 D-8: resolve cash/bank account via CashBankAccountResolver (replaces glConfig.CASH)
        CashAccountGlResolutionDto cashRes = cashBankAccountResolver.resolve(companyId, cashBankAccountUid);

        boolean hasWht = hasWht(whtTypeUid, whtAmount);

        // Capture WHT certificate before building the GL draft (ADR-0017 D-9).
        // D-7: resolve supplier TIN + name snapshot from party master (no tax→parties import — done
        // here in ap). The certificate names the real supplier; it used to say "Supplier".
        WhtCaptureResultDto whtResult = null;
        if (hasWht) {
            var supplier = supplierId != null
                    ? suppliers.findById(supplierId)
                            .filter(sp -> companyId.equals(sp.getCompanyId())).orElse(null)
                    : null;
            String supplierTin  = supplier != null ? supplier.getTin() : null;
            String supplierName = supplier != null && supplier.getDisplayName() != null
                    && !supplier.getDisplayName().isBlank()
                    ? supplier.getDisplayName() : "Supplier";
            whtResult = whtCapture.captureOnPayment(
                    companyId, branchId,
                    whtTypeUid,
                    supplierId, supplierName,
                    supplierTin,
                    payment.getUid(),
                    payment.getAmount(), whtAmount,
                    currency, payment.getPaymentDate(),
                    null,
                    actorId());
        }

        int baseScale = baseMinorUnits(baseCurrency);
        BigDecimal settlementRate = payment.getFxRate() != null ? payment.getFxRate() : BigDecimal.ONE;

        // Convert WHT to base
        BigDecimal baseWht = BigDecimal.ZERO;
        if (hasWht) {
            baseWht = whtAmount.multiply(settlementRate)
                    .setScale(baseScale, RoundingMode.HALF_UP);
        }

        // FX delta: how much MORE base we paid vs. what we booked
        // positive → FX loss (we paid out more base than we originally recorded as payable)
        // negative → FX gain (we paid out less base)
        BigDecimal fxDelta   = sumBaseSettled.subtract(sumBaseRelieved);
        boolean    hasFxLeg  = fxDelta.compareTo(BigDecimal.ZERO) != 0;

        List<LineDraft> glLines = new ArrayList<>();

        // DR AP control = base value originally booked (invoice rate)
        glLines.add(new LineDraft(apAcct.getId(),
                sumBaseRelieved, BigDecimal.ZERO,
                baseCurrency, "AP payment — " + payment.getPaymentNumber()));

        // FX leg — OMITTED when delta is zero (D-8: single-currency byte-identical)
        if (hasFxLeg) {
            if (fxDelta.compareTo(BigDecimal.ZERO) > 0) {
                // FX LOSS: we paid out more base than we booked
                ChartOfAccount fxLossAcct = glConfig.resolve(companyId, GlConfigKey.REALIZED_FX_LOSS);
                glLines.add(new LineDraft(fxLossAcct.getId(),
                        fxDelta, BigDecimal.ZERO,
                        baseCurrency, "Realized FX loss — " + payment.getPaymentNumber()));
            } else {
                // FX GAIN: we paid out less base than we booked
                ChartOfAccount fxGainAcct = glConfig.resolve(companyId, GlConfigKey.REALIZED_FX_GAIN);
                glLines.add(new LineDraft(fxGainAcct.getId(),
                        BigDecimal.ZERO, fxDelta.negate(),
                        baseCurrency, "Realized FX gain — " + payment.getPaymentNumber()));
            }
        }

        // CR Cash = base settled minus base WHT
        BigDecimal cashCrBase = hasWht ? sumBaseSettled.subtract(baseWht) : sumBaseSettled;
        glLines.add(new LineDraft(cashRes.glAccountId(),
                BigDecimal.ZERO, cashCrBase,
                baseCurrency, "Cash out — " + payment.getPaymentNumber()));

        if (hasWht) {
            glLines.add(new LineDraft(whtResult.glAccountId(),
                    BigDecimal.ZERO, baseWht,
                    baseCurrency, "WHT payable — " + payment.getPaymentNumber()));
        }

        JournalEntryDraft draft = new JournalEntryDraft(
                companyId, branchId,
                payment.getPaymentDate(),
                "AP Payment " + payment.getPaymentNumber(),
                JournalSourceType.AP_PAYMENT,
                payment.getUid(), null, actorId(), glLines);

        JournalEntryDto posted = glPosting.post(draft);

        // Back-link journal entry uid to WHT transaction (ADR-0017 D-9).
        if (hasWht && whtResult != null) {
            whtCapture.linkJournalEntry(whtResult.whtTransactionUid(), posted.uid());
            // ADR-0040 D-7: the payment header records what was withheld and its certificate.
            payment.setWhtAmount(whtAmount);
            payment.setWhtTransactionUid(whtResult.whtTransactionUid());
        }

        // Set the cash/bank account FK on the payment row and record the cash transaction.
        // The cash that leaves the account is the payment NET of the tax withheld (the WHT stays
        // with us until it is remitted to TRA) — the same figure the GL credits to the bank above.
        // Recording the gross here made the cash book disagree with the GL by the WHT amount.
        //
        // AP-23: the cash book is kept in the ACCOUNT's currency. A USD payment out of a TZS account
        // used to be written as "5,000" in the TZS book while the GL credited the bank 13 million.
        // A USD account paying a USD bill records the USD face amount (what left the account); any
        // other account records the base amount the GL credited to it (cashCrBase).
        BigDecimal cashOut = hasWht ? payment.getAmount().subtract(whtAmount) : payment.getAmount();
        String cashCurrency = currency;
        String accountCurrency = cashAccounts
                .findByCompanyIdAndId(companyId, cashRes.cashBankAccountId())
                .map(a -> com.erp.platform.common.money.CurrencyCode.value(a.getCurrency()))
                .orElse(baseCurrency);
        if (currency != null && !currency.equalsIgnoreCase(baseCurrency)
                && !currency.equalsIgnoreCase(accountCurrency)) {
            cashOut = cashCrBase;
            cashCurrency = baseCurrency;
        }
        payment.setCashBankAccountId(cashRes.cashBankAccountId());
        cashTxnRecorder.recordSettlement(
                companyId, branchId, cashRes.cashBankAccountId(),
                CashTxnType.AP_PAYMENT, CashTxnDirection.OUT,
                cashOut, cashCurrency,
                payment.getUid(), posted.uid(),
                payment.getPaymentDate(), actorId());

        return posted;
    }

    // -------------------------------------------------------------------------

    private static boolean hasWht(String whtTypeUid, BigDecimal whtAmount) {
        return whtTypeUid != null && !whtTypeUid.isBlank()
                && whtAmount != null && whtAmount.compareTo(BigDecimal.ZERO) > 0;
    }

    /**
     * A WHT amount must come with its type (otherwise it used to be ignored without a word) and must
     * be less than the amount paid — the cash leaving the bank is the difference.
     */
    static void assertWhtFits(String whtTypeUid, BigDecimal whtAmount, BigDecimal paid) {
        if (whtAmount == null || whtAmount.compareTo(BigDecimal.ZERO) == 0) {
            return;
        }
        if (whtAmount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("The withholding tax amount can't be negative.");
        }
        if (whtTypeUid == null || whtTypeUid.isBlank()) {
            throw new IllegalArgumentException(
                    "Choose the withholding tax type for the amount withheld.");
        }
        if (whtAmount.compareTo(paid) >= 0) {
            throw new IllegalArgumentException(
                    "The withholding tax must be less than the amount paid.");
        }
    }

    /** Why a bill that exists cannot be paid — friendly, names nothing internal. */
    static String notPayableMessage(SupplierBillStatus status) {
        if (status == null) {
            return "This bill can't be paid in its current state.";
        }
        return switch (status) {
            case HELD  -> "This bill is on hold and can't be paid until it is released.";
            case DRAFT -> "This bill hasn't been matched or approved yet, so it can't be paid.";
            case PAID  -> "This bill has already been paid in full.";
            default    -> "This bill can't be paid in its current state.";
        };
    }

    /**
     * AP-07: the amount each bill in a run receives. No part-payment named = the full outstanding
     * (the old behaviour). A named amount must be above zero and at most what is still owed; the
     * message names the bill so the clerk can correct that one row.
     */
    private static Map<Long, BigDecimal> runAmounts(List<SupplierBill> openBills,
                                                    Map<String, BigDecimal> requested) {
        Map<Long, BigDecimal> out = new java.util.LinkedHashMap<>();
        for (SupplierBill bill : openBills) {
            BigDecimal amount = requested != null ? requested.get(bill.getUid()) : null;
            if (amount == null) {
                out.put(bill.getId(), bill.getOutstandingAmount());
                continue;
            }
            String label = bill.getSupplierInvoiceNo() != null
                    ? "bill " + bill.getSupplierInvoiceNo() : "a selected bill";
            if (amount.signum() <= 0) {
                throw new IllegalArgumentException(
                        "The amount to pay on " + label + " must be more than zero.");
            }
            if (amount.compareTo(bill.getOutstandingAmount()) > 0) {
                throw new IllegalArgumentException(
                        "The amount to pay on " + label + " is more than is still owed ("
                                + bill.getOutstandingAmount().toPlainString() + ").");
            }
            out.put(bill.getId(), amount);
        }
        return out;
    }

    private static SupplierBillStatus billStatusAfterPayment(BigDecimal outstanding) {
        return outstanding.compareTo(BigDecimal.ZERO) == 0
                ? SupplierBillStatus.PAID
                : SupplierBillStatus.PARTIALLY_PAID;
    }

    /**
     * Minor-unit scale for rounding. TZS=0, USD/EUR/KES/GBP=2.
     * Defaults to 2 when the currency is unrecognised (safe fallback).
     */
    private static int baseMinorUnits(String currencyCode) {
        if (currencyCode == null) return 2;
        return switch (currencyCode) {
            case "TZS", "JPY", "KRW" -> 0;
            case "BHD", "KWD", "OMR" -> 3;
            default -> 2;
        };
    }

    private Long resolveCompany(String uid) {
        return companies.findByUid(uid)
                .map(c -> c.getId())
                .orElseThrow(() -> new NotFoundException("Company not found."));
    }

    private String baseCurrency(String companyUid) {
        return companies.findByUid(companyUid).map(c -> c.getBaseCurrency())
                .orElseThrow(() -> new NotFoundException("Company not found."));
    }

    private static BigDecimal inBase(BigDecimal amount, ConvertedAmount rate) {
        return amount.multiply(rate.rate()).setScale(4, RoundingMode.HALF_UP);
    }

    private String supplierName(Long companyId, Long supplierId) {
        return supplierId == null ? "a supplier"
                : suppliers.findByCompanyIdAndIdIn(companyId, List.of(supplierId)).stream()
                        .findFirst().map(s -> s.getDisplayName()).orElse("a supplier");
    }

    private static String billLabel(SupplierBill bill) {
        return bill.getSupplierInvoiceNo() != null ? "bill " + bill.getSupplierInvoiceNo() : "one bill";
    }

    private Long branchId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.branchId() : null;
    }

    private Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.userId() : null;
    }

    /**
     * The identity of the cash/bank account a payment drew on, as the response states it
     * (UAT, 2026-08).
     *
     * @param number the bank account number — {@code null} for a pure cash account, which has none
     */
    record CashAccountRef(Long id, String uid, String name, String number) {}

    /**
     * Resolves the accounts behind a set of payments in ONE read, keyed by account id.
     *
     * <p>Batched because the list endpoints map a whole page: a lookup per payment would be an N+1
     * that grows with the page size, for a label. Company-scoped ({@code findByCompanyIdAndId} per
     * distinct company) rather than a bare {@code findAllById}, because the value becomes a
     * user-visible account NAME and NUMBER — resolving it unscoped is how one company's page ends up
     * printing another's bank details. The ids come off already-scoped payment rows either way; the
     * scoped finder makes that structural instead of incidental.
     */
    private Map<Long, CashAccountRef> accountRefs(Collection<ApPayment> paymentRows) {
        Map<Long, CashAccountRef> refs = new LinkedHashMap<>();
        paymentRows.stream()
                .filter(p -> p.getCashBankAccountId() != null && p.getCompanyId() != null)
                .collect(Collectors.groupingBy(ApPayment::getCompanyId,
                        Collectors.mapping(ApPayment::getCashBankAccountId, Collectors.toSet())))
                .forEach((companyId, accountIds) -> accountIds.forEach(accountId ->
                        cashAccounts.findByCompanyIdAndId(companyId, accountId)
                                .ifPresent(a -> refs.put(a.getId(), new CashAccountRef(
                                        a.getId(), a.getUid(), a.getName(), a.getBankAccountNo())))));
        return refs;
    }

    /** Single-payment convenience over {@link #accountRefs(Collection)}. */
    private CashAccountRef accountRef(ApPayment p) {
        return accountRefs(List.of(p)).get(p.getCashBankAccountId());
    }

    /**
     * Back-compat overload: maps a payment whose cash/bank account has not been resolved. Kept so a
     * caller that genuinely has no account context (and only such a caller) can still map a payment
     * — the four account fields come back null.
     */
    static ApPaymentDto toDto(ApPayment p, List<ApPaymentAllocation> allocList,
                               SupplierBillRepository billRepo) {
        return toDto(p, allocList, billRepo, null);
    }

    static ApPaymentDto toDto(ApPayment p, List<ApPaymentAllocation> allocList,
                               SupplierBillRepository billRepo, CashAccountRef account) {
        List<PaymentAllocationDto> dtoAllocs = allocList.stream()
                .map(a -> {
                    // Company-scoped, taken from the LOADED payment — never a bare findById. A payment
                    // and its allocated bills always share a company, so this is the same row for every
                    // legitimate call and closes the confused-deputy hole the bare finder left open.
                    String billUid = billRepo.findByCompanyIdAndId(p.getCompanyId(), a.getSupplierBillId())
                            .map(b -> b.getUid()).orElse(null);
                    return new PaymentAllocationDto(
                            a.getId(), a.getSupplierBillId(), billUid, a.getAllocatedAmount());
                })
                .toList();
        return new ApPaymentDto(
                p.getId(), p.getUid(), p.getCompanyId(), p.getBranchId(), p.getSupplierId(),
                p.getPaymentNumber(), p.getKind(), p.getPaymentDate(), p.getAmount(),
                p.getCurrency().value(), p.getTenderType(), p.getBankReference(), p.getGlEntryUid(),
                // The account the cash actually left. Falls back to the id stamped on the row when
                // the account itself could not be read, so the response is never silent about
                // WHETHER an account was chosen even if it cannot name it.
                account != null ? account.id() : p.getCashBankAccountId(),
                account != null ? account.uid() : null,
                account != null ? account.name() : null,
                account != null ? account.number() : null,
                p.getWhtAmount(), p.getWhtTransactionUid(),
                p.getUnallocatedAmount(), p.getStatus(), p.getChequeUid(),
                p.getPaymentRunId(),
                dtoAllocs,
                p.getReversedAt());
    }

    // -------------------------------------------------------------------------
    // D-9 — status derivation helper (mirror of ArReceiptServiceImpl)
    // -------------------------------------------------------------------------

    static ApPaymentStatus derivePaymentStatus(BigDecimal unallocated, BigDecimal amount,
                                                BigDecimal allocated) {
        if (unallocated.compareTo(amount) == 0) return ApPaymentStatus.UNALLOCATED;
        if (allocated.compareTo(BigDecimal.ZERO) > 0
                && unallocated.compareTo(BigDecimal.ZERO) > 0) return ApPaymentStatus.PARTIAL;
        return ApPaymentStatus.ALLOCATED;
    }
}
