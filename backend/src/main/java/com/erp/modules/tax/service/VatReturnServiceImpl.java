package com.erp.modules.tax.service;

import com.erp.modules.tax.domain.dto.FileVatReturnRequest;
import com.erp.modules.tax.domain.dto.OpenVatReturnRequest;
import com.erp.modules.tax.domain.dto.RecordTaxPaymentRequest;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.tax.domain.dto.VatReturnBandDto;
import com.erp.modules.tax.domain.dto.VatReturnComputationDto;
import com.erp.modules.tax.domain.dto.VatReturnDto;
import com.erp.modules.tax.domain.entity.VatReturn;
import com.erp.modules.tax.domain.entity.VatReturnBand;
import com.erp.modules.tax.domain.enums.VatReturnStatus;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.tax.repository.VatAdjustmentRepository;
import com.erp.modules.tax.repository.VatReturnBandRepository;
import com.erp.modules.tax.repository.VatReturnRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.repository.Lookups;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * VAT return lifecycle service (ADR-0017 D-4, FR-VAT-01/02/08).
 */
@Service
@Transactional
public class VatReturnServiceImpl implements VatReturnService {

    private final VatReturnRepository          returns;
    private final VatReturnBandRepository      bands;
    private final VatAdjustmentRepository      adjustments;
    private final CompanyRepository            companies;
    private final VatReturnNumberGenerator     numberGen;
    private final VatReturnComputationReader   computationReader;
    /** G-20: documents dated into an already-filed month, carried by the next return. */
    private final VatPriorPeriodQuery          priorPeriod;
    private final VatReturnFilingPoster        filingPoster;
    private final TaxPaymentPoster             paymentPoster;
    private final ScopeGuard                   scopeGuard;
    private final AuditService                 audit;
    /** R3 (persona UAT I4 follow-up): seam for the period-end filing guard — "today" in the
     * company's zone; a test injects a calendar over a fixed clock. */
    private final CompanyCalendar              calendar;

    public VatReturnServiceImpl(VatReturnRepository returns,
                                 VatReturnBandRepository bands,
                                 VatAdjustmentRepository adjustments,
                                 CompanyRepository companies,
                                 VatReturnNumberGenerator numberGen,
                                 VatReturnComputationReader computationReader,
                                 VatPriorPeriodQuery priorPeriod,
                                 VatReturnFilingPoster filingPoster,
                                 TaxPaymentPoster paymentPoster,
                                 ScopeGuard scopeGuard,
                                 AuditService audit,
                                 CompanyCalendar calendar) {
        this.returns          = returns;
        this.bands            = bands;
        this.adjustments      = adjustments;
        this.companies        = companies;
        this.numberGen        = numberGen;
        this.computationReader = computationReader;
        this.priorPeriod      = priorPeriod;
        this.filingPoster     = filingPoster;
        this.paymentPoster    = paymentPoster;
        this.scopeGuard       = scopeGuard;
        this.audit            = audit;
        this.calendar         = calendar;
    }

    // -------------------------------------------------------------------------
    // open
    // -------------------------------------------------------------------------

    @Override
    public VatReturnDto open(OpenVatReturnRequest req) {
        Long companyId = companies.findByUid(req.companyUid())
                .map(c -> c.getId())
                .orElseThrow(() -> new NotFoundException("Company not found."));
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);

        short year  = req.periodYear().shortValue();
        short month = req.periodMonth().shortValue();

        if (returns.existsByCompanyIdAndPeriodYearAndPeriodMonth(companyId, year, month)) {
            // BR-VAT-01: one return per company per period
            throw new ConflictException(
                    "A VAT return for this period already exists."
                    + " Only one return can be open per period — please use the existing one.");
        }

        YearMonth ym        = YearMonth.of(year, month);
        assertNoSkippedMonth(companyId, ym);
        LocalDate periodStart = ym.atDay(1);
        LocalDate periodEnd   = ym.atEndOfMonth();
        LocalDate dueDate     = ym.plusMonths(1).atDay(20); // 20th of next month

        // Carry-forward: find the most recent FILED return before this period
        BigDecimal openingCredit = BigDecimal.ZERO;
        Long       priorReturnId = null;
        var priorOpt = returns.findLatestFiledBefore(companyId, year, month);
        if (priorOpt.isPresent()) {
            priorReturnId = priorOpt.get().getId();
            // A month filled in late: the return after the gap already used this credit.
            if (!returns.existsByCompanyIdAndPriorReturnId(companyId, priorReturnId)) {
                openingCredit = priorOpt.get().getClosingCredit();
            }
        }

        String returnNumber = numberGen.next(companyId);
        VatReturn vatReturn = new VatReturn(companyId, returnNumber, year, month,
                periodStart, periodEnd, dueDate, priorReturnId, openingCredit, actorId());
        vatReturn = returns.save(vatReturn);

        // First compute
        vatReturn = compute(vatReturn, companyId, periodStart, periodEnd).vatReturn();

        audit.record(AuditEvent.of(AuditActions.VAT_RETURN_PREPARE, "vat_returns",
                vatReturn.getId(), vatReturn.getUid())
                .detail(Map.of("returnNumber", returnNumber,
                        "period", year + "-" + String.format("%02d", month))));

        return toDto(vatReturn);
    }

    // -------------------------------------------------------------------------
    // recompute
    // -------------------------------------------------------------------------

    @Override
    public VatReturnDto recompute(String uid) {
        VatReturn vatReturn = Lookups.orNotFound(returns.findByUid(uid), "VatReturn", uid);
        scopeGuard.assertCanActIn(RequestContext.get(), vatReturn.getCompanyId());

        if (vatReturn.getStatus() == VatReturnStatus.FILED) {
            // BR-VAT-02: filed returns are immutable
            throw new IllegalStateException(
                    "This VAT return has already been filed and can no longer be recomputed.");
        }

        vatReturn = compute(vatReturn, vatReturn.getCompanyId(),
                vatReturn.getPeriodStart(), vatReturn.getPeriodEnd()).vatReturn();

        audit.record(AuditEvent.of(AuditActions.VAT_RETURN_PREPARE, "vat_returns",
                vatReturn.getId(), vatReturn.getUid())
                .detail(Map.of("action", "recompute", "returnNumber", vatReturn.getReturnNumber())));

        return toDto(vatReturn);
    }

    // -------------------------------------------------------------------------
    // file
    // -------------------------------------------------------------------------

    @Override
    public VatReturnDto file(String uid, FileVatReturnRequest req) {
        VatReturn vatReturn = Lookups.orNotFound(returns.findByUid(uid), "VatReturn", uid);
        scopeGuard.assertCanActIn(RequestContext.get(), vatReturn.getCompanyId());

        if (vatReturn.getStatus() == VatReturnStatus.FILED) {
            // BR-VAT-11: a return can only be filed once
            throw new IllegalStateException(
                    "This VAT return has already been filed and cannot be filed again.");
        }

        // persona UAT I4 / R3: a return whose period has not yet ended cannot be filed — the
        // figures aren't final until the period closes. "Today" is the company's date (owner
        // ruling 2026-10-10), read through the injected calendar so a test can pin it.
        if (vatReturn.getPeriodEnd().isAfter(calendar.today(vatReturn.getCompanyId()))) {
            throw new ConflictException(
                    "This VAT period has not yet ended and cannot be filed.");
        }

        assertNoSkippedMonth(vatReturn.getCompanyId(),
                YearMonth.of(vatReturn.getPeriodYear(), vatReturn.getPeriodMonth()));

        // Prior period must be FILED first (D-4 recommended default)
        var priorAny = returns.findLatestBefore(vatReturn.getCompanyId(),
                vatReturn.getPeriodYear(), vatReturn.getPeriodMonth());
        if (priorAny.isPresent() && priorAny.get().getStatus() != VatReturnStatus.FILED) {
            // D-4: periods must be filed in sequence
            throw new IllegalStateException(
                    "The previous period's VAT return has not yet been filed."
                    + " Please file the earlier period first before filing this one.");
        }

        // Step 1: final recompute (freeze figures)
        Computed computed = compute(vatReturn, vatReturn.getCompanyId(),
                vatReturn.getPeriodStart(), vatReturn.getPeriodEnd());
        vatReturn = computed.vatReturn();

        // Step 2: record filing metadata
        vatReturn.setFilingReference(req.filingReference());
        vatReturn.setFilingDate(req.filingDate());
        vatReturn.setFiledAt(Instant.now());
        vatReturn.setFiledBy(actorId());
        // Lock with the filing metadata, BEFORE the GL post: the poster reads the adjustments, and
        // that query auto-flushes this row — a DRAFT carrying a filing reference violates
        // chk_vat_return_filed_fields. A GL failure still rolls the whole TX back.
        vatReturn.setStatus(VatReturnStatus.FILED);

        // Step 3: post synchronous GL settlement (D-8); GL failure rolls back the whole TX
        String journalUid = filingPoster.post(vatReturn, actorId());
        vatReturn.setPostedJournalUid(journalUid);

        // Step 4: stamp the lock
        vatReturn.setUpdatedAt(Instant.now());
        vatReturn.setUpdatedBy(actorId());
        vatReturn = returns.save(vatReturn);

        // G-20: the marker says this filing carried prior-period documents (VatPriorPeriodQuery) —
        // the next return's window starts at this filing. Same transaction as the filing.
        audit.record(AuditEvent.of(AuditActions.VAT_RETURN_FILE, "vat_returns",
                vatReturn.getId(), vatReturn.getUid())
                .detail(Map.of("returnNumber", vatReturn.getReturnNumber(),
                        "filingReference", req.filingReference(),
                        "glEntryUid", journalUid != null ? journalUid : "(nil return — no journal)",
                        "netVat", vatReturn.getNetVat().toPlainString(),
                        VatPriorPeriodQuery.MARKER, "1",
                        "priorPeriodOutputVat", computed.carried().outputVat().toPlainString(),
                        "priorPeriodInputVat", computed.carried().inputVat().toPlainString(),
                        "priorPeriodDocuments", String.valueOf(computed.carried().lines().size()))));

        return toDto(vatReturn);
    }

    // -------------------------------------------------------------------------
    // pay (ACC-07)
    // -------------------------------------------------------------------------

    @Override
    public VatReturnDto recordPayment(String uid, RecordTaxPaymentRequest req) {
        VatReturn vatReturn = Lookups.orNotFound(returns.findByUid(uid), "VatReturn", uid);
        scopeGuard.assertCanActIn(RequestContext.get(), vatReturn.getCompanyId());

        if (vatReturn.getStatus() != VatReturnStatus.FILED) {
            throw new ConflictException("Only a filed VAT return can be paid. File the return first.");
        }
        BigDecimal net = vatReturn.getNetVat() != null ? vatReturn.getNetVat() : BigDecimal.ZERO;
        if (net.signum() <= 0) {
            throw new ConflictException(
                    "This VAT return has nothing to pay — it carries a credit forward instead.");
        }
        BigDecimal paidSoFar = vatReturn.getPaidAmount() != null
                ? vatReturn.getPaidAmount() : BigDecimal.ZERO;
        BigDecimal outstanding = net.subtract(paidSoFar);
        if (outstanding.signum() <= 0) {
            throw new ConflictException("This VAT return has already been paid in full.");
        }
        BigDecimal amount = req.amount() != null ? req.amount() : outstanding;
        if (amount.compareTo(outstanding) > 0) {
            throw new IllegalArgumentException(
                    "The payment is more than the VAT still owed on this return.");
        }

        String reference = req.reference() != null && !req.reference().isBlank()
                ? req.reference().trim() : null;
        var txn = paymentPoster.pay(vatReturn.getCompanyId(), GlConfigKey.VAT_DUE,
                req.cashBankAccountUid(), amount, req.paymentDate(),
                "VAT payment " + vatReturn.getReturnNumber()
                        + (reference != null ? " — " + reference : ""));

        vatReturn.setPaidAmount(paidSoFar.add(amount));
        vatReturn.setPaidAt(Instant.now());
        if (reference != null) {
            vatReturn.setPaymentReference(reference);
        }
        vatReturn.setUpdatedAt(Instant.now());
        vatReturn.setUpdatedBy(actorId());
        vatReturn = returns.save(vatReturn);

        audit.record(AuditEvent.of(AuditActions.VAT_RETURN_PAY, "vat_returns",
                vatReturn.getId(), vatReturn.getUid())
                .detail(Map.of("returnNumber", vatReturn.getReturnNumber(),
                        "amount", amount.toPlainString(),
                        "cashTransactionUid", txn.uid())));
        return toDto(vatReturn);
    }

    // -------------------------------------------------------------------------
    // reads
    // -------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public VatReturnDto getByUid(String uid) {
        VatReturn vatReturn = Lookups.orNotFound(returns.findByUid(uid), "VatReturn", uid);
        scopeGuard.assertCanActIn(RequestContext.get(), vatReturn.getCompanyId());
        return toDto(vatReturn);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<VatReturnDto> listByCompany(Long companyId, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return returns.findByCompanyId(companyId, pageable).map(this::toDto);
    }

    /** ADR-0084 C-5: every month between the company's first return and this one needs a return. */
    private void assertNoSkippedMonth(Long companyId, YearMonth period) {
        List<Integer> months = returns.findMonthIndexes(companyId);
        int target = period.getYear() * 12 + period.getMonthValue() - 1;
        if (months.isEmpty() || months.get(0) >= target) {
            return;
        }
        Set<Integer> present = new HashSet<>(months);
        for (int m = months.get(0) + 1; m < target; m++) {
            if (!present.contains(m)) {
                String missing = monthName(YearMonth.of(m / 12, m % 12 + 1));
                throw new ConflictException("There is no VAT return for " + missing + ". Open and "
                        + "file the " + missing + " return first, then continue with "
                        + monthName(period) + ".");
            }
        }
    }

    private static String monthName(YearMonth month) {
        return month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
    }

    // -------------------------------------------------------------------------
    // Internal compute helper
    // -------------------------------------------------------------------------

    /** The saved return plus the prior-period documents its totals include. */
    private record Computed(VatReturn vatReturn, VatPriorPeriodQuery.Carried carried) {}

    /** Rebuild band rows, refresh totals, update net/closing_credit. Returns saved entity. */
    private Computed compute(VatReturn vatReturn, Long companyId,
                             LocalDate start, LocalDate end) {
        VatReturnComputationDto comp = computationReader.compute(companyId, start, end);
        // G-20 / F-17: documents dated into an already-FILED month and entered after it was filed
        // are carried here, at their original dates. They join the output / input totals (so the
        // filing settlement also clears what they left on VAT Payable / VAT Input) but not the
        // band rows, which stay this period's own supplies.
        VatPriorPeriodQuery.Carried carried = priorPeriod.carried(vatReturn);
        BigDecimal totalOutput = comp.totalOutput().add(carried.outputVat());
        BigDecimal totalInput  = comp.totalInput().add(carried.inputVat());

        // Rebuild band rows (delete + reinsert)
        bands.deleteByVatReturnId(vatReturn.getId());
        bands.flush();

        Long actorId = actorId();
        // Always emit the three standard sales bands (Amina UPR-2) so the schedule reads as a fixed
        // STANDARD / ZERO_RATED / EXEMPT layout, with zero where the period had no activity in a band —
        // plus any other band key the summary produced (defensive; nothing is dropped).
        java.util.LinkedHashSet<String> bandKeys = new java.util.LinkedHashSet<>();
        bandKeys.add(VatStatus.STANDARD.name());
        bandKeys.add(VatStatus.ZERO_RATED.name());
        bandKeys.add(VatStatus.EXEMPT.name());
        bandKeys.addAll(comp.byBand().keySet());
        for (String bandKey : bandKeys) {
            VatReturnComputationDto.BandTotalsDto b = comp.byBand().get(bandKey);
            BigDecimal base = b != null ? b.taxableBase() : BigDecimal.ZERO;
            BigDecimal vat  = b != null ? b.outputVat()   : BigDecimal.ZERO;
            // ACC-06/24: credits and voids can take a band below zero in a quiet month; the band
            // row is a non-negative schedule line (chk_vat_return_band_amounts), so it floors at
            // zero. The return totals (output/input/net, turnover) keep the exact signed figures.
            bands.save(new VatReturnBand(vatReturn.getId(), companyId, bandKey,
                    base.max(BigDecimal.ZERO), vat.max(BigDecimal.ZERO), actorId));
        }

        // Refresh totals
        vatReturn.setOutputVat(totalOutput);
        vatReturn.setInputVat(totalInput);

        // Sales-turnover breakdown from the output bands (Amina #4): the return form reports the
        // taxable value of supplies by band, not just the net-payable figure. Turnover here is the
        // taxable (ex-VAT) base. purchases_turnover is input-side (supplier bills) and left as-is.
        BigDecimal salesTurnover = comp.byBand().values().stream()
                .map(VatReturnComputationDto.BandTotalsDto::taxableBase)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        vatReturn.setSalesTurnover(salesTurnover);
        vatReturn.setZeroRatedSales(bandBase(comp, "ZERO_RATED"));
        vatReturn.setExemptSales(bandBase(comp, "EXEMPT"));

        // Re-sum adjustments (signed)
        BigDecimal adjTotal = adjustments.findByVatReturnId(vatReturn.getId()).stream()
                .map(a -> a.signedAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        vatReturn.setAdjustmentsTotal(adjTotal);

        // net = output − input + adjustments − opening_credit
        BigDecimal net = totalOutput
                .subtract(totalInput)
                .add(adjTotal)
                .subtract(vatReturn.getOpeningCredit());
        vatReturn.setNetVat(net);

        // closing_credit = max(−net, 0)
        BigDecimal closingCredit = net.negate().max(BigDecimal.ZERO);
        vatReturn.setClosingCredit(closingCredit);

        vatReturn.setUpdatedAt(Instant.now());
        vatReturn.setUpdatedBy(actorId);
        return new Computed(returns.save(vatReturn), carried);
    }

    /** Taxable base for a single output band, or zero when the period has no supplies in that band. */
    private static BigDecimal bandBase(VatReturnComputationDto comp, String band) {
        VatReturnComputationDto.BandTotalsDto b = comp.byBand().get(band);
        return b != null ? b.taxableBase() : BigDecimal.ZERO;
    }

    // -------------------------------------------------------------------------

    private VatReturnDto toDto(VatReturn r) {
        List<VatReturnBandDto> bandDtos = bands.findByVatReturnId(r.getId()).stream()
                .map(b -> new VatReturnBandDto(b.getId(), b.getVatReturnId(),
                        b.getTaxBand(), b.getTaxableBase(), b.getOutputVat()))
                .toList();
        return new VatReturnDto(
                r.getId(), r.getUid(), r.getCompanyId(),
                r.getReturnNumber(), r.getPeriodYear(), r.getPeriodMonth(),
                r.getPeriodStart(), r.getPeriodEnd(), r.getDueDate(),
                r.getStatus(), r.getOutputVat(), r.getInputVat(),
                r.getAdjustmentsTotal(), r.getOpeningCredit(),
                r.getNetVat(), r.getClosingCredit(),
                r.getPriorReturnId(), r.getFilingReference(), r.getFilingDate(),
                r.getPostedJournalUid(), r.getFiledAt(), r.getFiledBy(),
                // P2-M1: payment tracking + turnover figures
                r.getPaidAt(), r.getPaidAmount(), r.getPaymentReference(),
                r.getSalesTurnover(), r.getPurchasesTurnover(),
                r.getZeroRatedSales(), r.getExemptSales(),
                // P2 D7: amendment + penalty/interest
                r.getAmendedReturnId(), r.isAmendment(),
                r.getPenaltyAmount(), r.getInterestAmount(),
                bandDtos);
    }

    private Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.userId() : null;
    }
}
