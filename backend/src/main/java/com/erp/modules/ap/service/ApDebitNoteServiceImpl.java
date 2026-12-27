package com.erp.modules.ap.service;

import com.erp.modules.ap.domain.dto.ApDebitNoteDto;
import com.erp.modules.ap.domain.dto.ApDebitNoteDto.AllocationDto;
import com.erp.modules.ap.domain.dto.ApDebitNotePrintDto;
import com.erp.modules.ap.domain.dto.ApplyDebitNoteRequest;
import com.erp.modules.ap.domain.dto.ApplyDebitNoteRequest.AllocationLineRequest;
import com.erp.modules.ap.domain.dto.RaiseDebitNoteRequest;
import com.erp.modules.ap.domain.entity.ApDebitNote;
import com.erp.modules.ap.domain.entity.ApDebitNoteAllocation;
import com.erp.modules.ap.domain.entity.SupplierBill;
import com.erp.modules.ap.domain.enums.ApDebitNoteStatus;
import com.erp.modules.ap.domain.enums.SupplierBillStatus;
import com.erp.modules.ap.repository.ApDebitNoteAllocationRepository;
import com.erp.modules.ap.repository.ApDebitNoteRepository;
import com.erp.modules.ap.repository.SupplierBillRepository;
import com.erp.modules.gl.domain.dto.JournalEntryDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDraft.LineDraft;
import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.entity.ChartOfAccount;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GLPostingService;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.parties.domain.entity.Supplier;
import com.erp.modules.parties.repository.SupplierRepository;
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
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Raises AP debit notes and applies them to open bills (ADR-0015 D-2f, ADR-0041 D3).
 *
 * <p><b>GL timing (ADR-0041 D3 — the crux; a precise mirror of
 * {@link com.erp.modules.ar.service.ArCreditNoteServiceImpl}):</b>
 * <ul>
 *   <li><b>RAISE</b> — posts FULL contra ONCE: DR AP-control / CR Purchases [+ CR VAT_INPUT] for
 *       the note's base total at the DN's fx_rate. Sets unapplied_amount = amount,
 *       status = UNAPPLIED. No bill relief, no realized-FX at raise.</li>
 *   <li><b>APPLY</b> — sub-ledger move only: decrements bill outstanding_amount /
 *       base_outstanding_amount, decrements DN unapplied_amount / base_unapplied_amount, updates
 *       status. Posts NOTHING to GL except the realized-FX plug per allocation (settlement_rate vs
 *       bill rate → REALIZED_FX_GAIN/LOSS), exactly like a payment allocation.</li>
 * </ul>
 *
 * <p>The bill-targeted raise path (req.supplierBillUid != null) becomes raise + immediate
 * auto-apply-full so current callers/tests see the same net end-state. No regression.
 *
 * <p>Balance invariant: Σ allocated + unapplied_amount == amount.
 */
@Service
@Transactional
public class ApDebitNoteServiceImpl implements ApDebitNoteService {

    private final ApDebitNoteRepository            notes;
    private final ApDebitNoteAllocationRepository  dnAllocations;
    private final SupplierBillRepository           bills;
    private final CompanyRepository                companies;
    private final SupplierRepository               suppliers;
    private final ApBillNumberGenerator            numbers;
    private final GLPostingService                 glPosting;
    private final GLConfigResolver                 glConfig;
    private final CurrencyConversionService        fxConversion;
    private final ScopeGuard                       scopeGuard;
    private final AuditService                      audit;

    public ApDebitNoteServiceImpl(ApDebitNoteRepository notes,
                                   ApDebitNoteAllocationRepository dnAllocations,
                                   SupplierBillRepository bills,
                                   CompanyRepository companies,
                                   SupplierRepository suppliers,
                                   ApBillNumberGenerator numbers,
                                   GLPostingService glPosting,
                                   GLConfigResolver glConfig,
                                   CurrencyConversionService fxConversion,
                                   ScopeGuard scopeGuard,
                                   AuditService audit) {
        this.notes         = notes;
        this.dnAllocations = dnAllocations;
        this.bills         = bills;
        this.companies     = companies;
        this.suppliers     = suppliers;
        this.numbers       = numbers;
        this.glPosting     = glPosting;
        this.glConfig      = glConfig;
        this.fxConversion  = fxConversion;
        this.scopeGuard    = scopeGuard;
        this.audit         = audit;
    }

    // =========================================================================
    // RAISE — posts full contra once; if bill targeted, auto-applies immediately
    // =========================================================================

    @Override
    public ApDebitNoteDto raise(RaiseDebitNoteRequest req) {
        Raised r = doRaise(req, null, null);
        ApDebitNote note = r.note();
        if (r.applied()) {
            // the auto-apply moved the note's unapplied figures — re-read them for the response
            note = notes.findById(note.getId()).orElseThrow();
        }
        return toDto(note, r.allocations(), bills);
    }

    @Override
    public ApDebitNoteDto raiseForPurchaseReturn(RaiseDebitNoteRequest req, String currency,
                                                 BigDecimal grniBaseAmount) {
        if (grniBaseAmount == null || grniBaseAmount.signum() <= 0) {
            throw new IllegalArgumentException("A purchase return debit note needs a positive value.");
        }
        if (req.supplierBillUid() != null && !req.supplierBillUid().isBlank()) {
            throw new IllegalArgumentException(
                    "A purchase return credit is raised against the supplier, not a single bill.");
        }
        Raised r = doRaise(req, currency, grniBaseAmount);
        return toDto(r.note(), r.allocations(), bills);
    }

    /** What {@link #doRaise} produced: the saved note, its allocations, and whether it auto-applied. */
    private record Raised(ApDebitNote note, List<ApDebitNoteAllocation> allocations,
                          boolean applied) {}

    /**
     * @param currencyOverride document currency for a note with no target bill (null = base)
     * @param grniBaseAmount   non-null only for a purchase return: credit GRNI with this base
     *                         amount instead of crediting Purchases with the note's net
     */
    private Raised doRaise(RaiseDebitNoteRequest req, String currencyOverride,
                           BigDecimal grniBaseAmount) {
        Company company = companies.findByUid(req.companyUid())
                .orElseThrow(() -> new NotFoundException("Company not found."));
        Long companyId = company.getId();
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);

        String baseCurrency = company.getBaseCurrency();

        Long supplierId = suppliers.findByCompanyIdAndUid(companyId, req.supplierUid())
                .map(s -> s.getId())
                .orElseThrow(() -> new NotFoundException("Supplier not found."));

        BigDecimal netAmount   = req.netAmount() != null ? req.netAmount() : BigDecimal.ZERO;
        BigDecimal vatAmount   = req.vatAmount() != null ? req.vatAmount() : BigDecimal.ZERO;
        BigDecimal grossAmount = netAmount.add(vatAmount);

        // Resolve target bill if provided — validation only at raise; relief at apply below.
        SupplierBill targetBill = null;
        String docCurrency = (currencyOverride != null && !currencyOverride.isBlank())
                ? currencyOverride : baseCurrency;
        Long branchId = branchId();
        if (req.supplierBillUid() != null && !req.supplierBillUid().isBlank()) {
            targetBill = bills.findByCompanyIdAndUid(companyId, req.supplierBillUid())
                    .orElseThrow(() -> new NotFoundException("Supplier bill not found."));
            // AP-14: the note is raised for req.supplierUid — the bill must be that supplier's.
            if (!supplierId.equals(targetBill.getSupplierId())) {
                throw new ConflictException(OTHER_SUPPLIER_BILL);
            }
            docCurrency = targetBill.getCurrency().value();
            branchId    = targetBill.getBranchId();

            // Face check at raise — DN must not exceed the bill outstanding.
            if (grossAmount.compareTo(targetBill.getOutstandingAmount()) > 0) {
                throw new IllegalStateException(
                        "The debit note amount exceeds the outstanding balance on the selected supplier bill."
                        + " Please enter an amount that does not exceed what is still owed on the bill.");
            }
        }

        // ── Resolve DN rate (same mechanics as payment settlement rate) ──
        // Identity short-circuit when docCurrency == baseCurrency (rate == 1, no FX).
        ConvertedAmount dnConversion = fxConversion.toBase(
                BigDecimal.ONE, docCurrency, companyId, req.noteDate());
        BigDecimal dnRate = dnConversion.rate();

        // ── Convert face amounts to base at DN rate ──
        int baseScale = baseMinorUnits(baseCurrency);
        BigDecimal baseNet   = netAmount.multiply(dnRate).setScale(baseScale, RoundingMode.HALF_UP);
        BigDecimal baseVat   = vatAmount.multiply(dnRate).setScale(baseScale, RoundingMode.HALF_UP);
        BigDecimal baseTotal = baseNet.add(baseVat); // DR AP at raise

        // ── Persist the debit note header first (need id + uid for the journal source ref) ──
        String noteNum = numbers.nextDebitNote(companyId);
        Long supplierBillId = targetBill != null ? targetBill.getId() : null;
        ApDebitNote note = new ApDebitNote(
                companyId, branchId, supplierId,
                noteNum, supplierBillId,
                req.noteDate(), grossAmount, netAmount, vatAmount,
                docCurrency, req.reason(), actorId());
        // origin is NOT NULL (free-text source tag). Default standalone-raised DNs to STANDALONE;
        // return-sourced callers pass req.origin() = "PURCHASE_RETURN:{uid}".
        note.setOrigin(req.origin() != null
                ? req.origin()
                : com.erp.modules.ap.domain.enums.ApDebitNoteOrigin.STANDALONE.name());
        note.setFxRate(dnRate);
        note.setRateAt(dnConversion.rateAt());
        note.setBaseAmount(baseTotal);
        note.setBaseUnappliedAmount(baseTotal);
        // unappliedAmount already set to grossAmount in constructor; status defaults to UNAPPLIED
        note = notes.save(note);

        // ── GL: raise posts FULL contra ONCE (D3) ──
        // DR AP-control (baseTotal) / CR Purchases (baseNet) [+ CR VAT_INPUT (baseVat)].
        // NO bill relief, NO realized-FX at raise.
        JournalEntryDto posted = postRaiseContraToGl(note, companyId, branchId, baseCurrency,
                baseNet, baseVat, baseTotal,
                grniBaseAmount == null ? null
                        // A base-currency note carries no FX: any sub-unit rounding of the note's
                        // net stays on the GRNI leg rather than posting a fake FX difference.
                        : docCurrency.equals(baseCurrency) ? baseNet : grniBaseAmount);
        note.setGlEntryUid(posted.uid());
        note = notes.save(note);

        audit.record(AuditEvent.of(AuditActions.AP_DEBITNOTE_RAISE, "ap_debit_notes",
                        note.getId(), note.getUid())
                .detail(Map.of("debitNoteNumber", noteNum,
                        "amount", grossAmount.toPlainString(),
                        "currency", docCurrency,
                        "glEntryUid", posted.uid())));

        // ── Auto-apply to the target bill (raise + immediate full apply) ──
        // Preserves the existing caller contract: bill-targeted raise still nets the bill
        // outstanding immediately (raise-and-apply in one TX).
        List<ApDebitNoteAllocation> savedAllocs = new ArrayList<>();
        if (targetBill != null) {
            savedAllocs = doApplyAllocations(note, companyId,
                    List.of(new AllocationLineRequest(req.supplierBillUid(), grossAmount)),
                    baseCurrency, baseScale);
        }

        return new Raised(note, savedAllocs, targetBill != null);
    }

    // =========================================================================
    // APPLY — sub-ledger move + realized-FX plug; no AP/Purchases legs
    // =========================================================================

    @Override
    public ApDebitNoteDto apply(ApplyDebitNoteRequest req) {
        ApDebitNote noteForApply = Lookups.orNotFound(
                notes.findByUid(req.debitNoteUid()), "ApDebitNote", req.debitNoteUid());
        scopeGuard.assertCanActIn(RequestContext.get(), noteForApply.getCompanyId());

        if (noteForApply.getStatus() == ApDebitNoteStatus.APPLIED) {
            // DN uid not exposed in the message
            throw new IllegalStateException(
                    "This debit note has already been fully applied and cannot be applied again.");
        }

        Long applyCompanyId = noteForApply.getCompanyId();
        Company company = companies.findById(applyCompanyId)
                .orElseThrow(() -> new NotFoundException("Company not found."));
        String baseCurrency = company.getBaseCurrency();
        int baseScale = baseMinorUnits(baseCurrency);

        List<ApDebitNoteAllocation> saved = doApplyAllocations(
                noteForApply, applyCompanyId, req.allocations(), baseCurrency, baseScale);

        ApDebitNote reloaded = notes.findById(noteForApply.getId()).orElseThrow();

        audit.record(AuditEvent.of(AuditActions.AP_DEBITNOTE_RAISE, "ap_debit_notes",
                        reloaded.getId(), reloaded.getUid())
                .detail(Map.of("action", "apply", "debitNoteUid", req.debitNoteUid())));

        return toDto(reloaded, saved, bills);
    }

    // =========================================================================
    // REAPPLY — delete current allocations, restore outstanding, re-apply new set
    // =========================================================================

    @Override
    public ApDebitNoteDto reapply(ApplyDebitNoteRequest req) {
        ApDebitNote initial = Lookups.orNotFound(
                notes.findByUid(req.debitNoteUid()), "ApDebitNote", req.debitNoteUid());
        scopeGuard.assertCanActIn(RequestContext.get(), initial.getCompanyId());

        Long reapplyCompanyId = initial.getCompanyId();
        Company company = companies.findById(reapplyCompanyId)
                .orElseThrow(() -> new NotFoundException("Company not found."));
        String baseCurrency = company.getBaseCurrency();
        int baseScale = baseMinorUnits(baseCurrency);

        // 0. Reverse the realized-FX plugs the current allocations booked (see reverseLiveFxPlugs).
        reverseLiveFxPlugs(initial);

        // 1. Restore outstanding on currently allocated bills
        List<ApDebitNoteAllocation> existing = dnAllocations.findByDebitNoteId(initial.getId());
        for (ApDebitNoteAllocation old : existing) {
            bills.findById(old.getSupplierBillId()).ifPresent(bill -> {
                bill.setOutstandingAmount(bill.getOutstandingAmount().add(old.getAllocatedAmount()));
                if (old.getBaseAllocatedAmount() != null) {
                    BigDecimal billRate = bill.getFxRate() != null ? bill.getFxRate() : BigDecimal.ONE;
                    BigDecimal baseRelievedRestored = old.getAllocatedAmount()
                            .multiply(billRate).setScale(baseScale, RoundingMode.HALF_UP);
                    BigDecimal newBase = (bill.getBaseOutstandingAmount() != null
                            ? bill.getBaseOutstandingAmount() : BigDecimal.ZERO)
                            .add(baseRelievedRestored);
                    BigDecimal cap = bill.getBaseGrossAmount() != null
                            ? bill.getBaseGrossAmount() : bill.getGrossAmount();
                    bill.setBaseOutstandingAmount(newBase.min(cap));
                }
                bill.setStatus(deriveBillStatus(bill.getOutstandingAmount(), bill.getGrossAmount()));
                bill.setUpdatedAt(Instant.now());
                bill.setUpdatedBy(actorId());
                bills.save(bill);
            });
        }
        dnAllocations.deleteByDebitNoteId(initial.getId());
        dnAllocations.flush();

        // 2. Reset DN unapplied state to full
        BigDecimal dnRate = initial.getFxRate() != null ? initial.getFxRate() : BigDecimal.ONE;
        initial.setUnappliedAmount(initial.getAmount());
        BigDecimal baseTotal = initial.getBaseAmount() != null
                ? initial.getBaseAmount()
                : initial.getAmount().multiply(dnRate).setScale(baseScale, RoundingMode.HALF_UP);
        initial.setBaseUnappliedAmount(baseTotal);
        initial.setStatus(ApDebitNoteStatus.UNAPPLIED);
        initial.setUpdatedAt(Instant.now());
        initial.setUpdatedBy(actorId());
        ApDebitNote resetNote = notes.save(initial);

        // 3. Apply new set
        List<ApDebitNoteAllocation> saved = doApplyAllocations(
                resetNote, reapplyCompanyId, req.allocations(), baseCurrency, baseScale);
        ApDebitNote reloaded = notes.findById(resetNote.getId()).orElseThrow();

        audit.record(AuditEvent.of(AuditActions.AP_DEBITNOTE_RAISE, "ap_debit_notes",
                        reloaded.getId(), reloaded.getUid())
                .detail(Map.of("action", "reapply", "debitNoteUid", req.debitNoteUid())));

        return toDto(reloaded, saved, bills);
    }

    // =========================================================================
    // READ
    // =========================================================================

    @Override
    @Transactional(readOnly = true)
    public ApDebitNoteDto getByUid(String uid) {
        ApDebitNote note = Lookups.orNotFound(notes.findByUid(uid), "ApDebitNote", uid);
        scopeGuard.assertCanActIn(RequestContext.get(), note.getCompanyId());
        return toDto(note, dnAllocations.findByDebitNoteId(note.getId()), bills);
    }

    /**
     * The reason a purchase-return debit note is raised with:
     * {@code "Purchase return PR-0001: <reason>"} (PurchaseReturnServiceImpl); notes raised before
     * #563 also carry the return's uid in brackets after the number. The number is lifted out for
     * the reference block and that uid is dropped from the print.
     */
    private static final Pattern RETURN_REASON =
            Pattern.compile("^Purchase return (\\S+?)(?: \\[[0-9A-Z]{26}\\])?:");
    private static final Pattern BRACKETED_UID = Pattern.compile(" \\[[0-9A-Z]{26}\\]");

    @Override
    @Transactional(readOnly = true)
    public ApDebitNotePrintDto printByUid(String uid) {
        ApDebitNote note = Lookups.orNotFound(notes.findByUid(uid), "ApDebitNote", uid);
        Long companyId = note.getCompanyId();
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);

        // Company-scoped reads keyed on the LOADED note, never a caller-supplied id.
        Supplier supplier = suppliers.findByCompanyIdAndIdIn(companyId, List.of(note.getSupplierId()))
                .stream().findFirst().orElse(null);
        SupplierBill raisedAgainst = note.getSupplierBillId() == null ? null
                : bills.findByCompanyIdAndId(companyId, note.getSupplierBillId()).orElse(null);
        List<String> appliedTo = dnAllocations.findByDebitNoteId(note.getId()).stream()
                .map(a -> bills.findByCompanyIdAndId(companyId, a.getSupplierBillId())
                        .map(SupplierBill::getBillNumber).orElse(null))
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        String reason = note.getReason();
        String returnNumber = null;
        if (reason != null) {
            Matcher m = RETURN_REASON.matcher(reason);
            if (m.find()) {
                returnNumber = m.group(1);
            }
            reason = BRACKETED_UID.matcher(reason).replaceAll("");
        }

        List<String> address = new ArrayList<>();
        if (supplier != null) {
            addIfPresent(address, supplier.getPhysicalAddress());
            String districtRegion = String.join(", ",
                    java.util.stream.Stream.of(supplier.getDistrict(), supplier.getRegion())
                            .filter(v -> v != null && !v.isBlank()).map(String::trim).toList());
            addIfPresent(address, districtRegion);
            addIfPresent(address, supplier.getCountry());
        }

        return new ApDebitNotePrintDto(
                companyId, note.getUid(), note.getDebitNoteNumber(), note.getNoteDate(),
                note.getStatus() == null ? null : note.getStatus().name(),
                note.getCurrency() == null ? null : note.getCurrency().value(),
                supplier == null ? null : supplier.getDisplayName(),
                supplier == null ? null : blankToNull(supplier.getTin()),
                supplier == null ? null : blankToNull(supplier.getVrn()),
                List.copyOf(address),
                reason,
                raisedAgainst == null ? null : raisedAgainst.getBillNumber(),
                raisedAgainst == null ? null : blankToNull(raisedAgainst.getSupplierInvoiceNo()),
                appliedTo, returnNumber,
                note.getNetAmount(), note.getVatAmount(), note.getAmount(),
                note.getUnappliedAmount());
    }

    private static void addIfPresent(List<String> out, String value) {
        if (value != null && !value.isBlank()) {
            out.add(value.trim());
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ApDebitNoteDto> listByCompany(Long companyId, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return notes.findByCompanyId(companyId, pageable)
                .map(n -> toDto(n, dnAllocations.findByDebitNoteId(n.getId()), bills));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ApDebitNoteDto> listBySupplier(Long companyId, Long supplierId, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return notes.findByCompanyIdAndSupplierId(companyId, supplierId, pageable)
                .map(n -> toDto(n, dnAllocations.findByDebitNoteId(n.getId()), bills));
    }

    // =========================================================================
    // GL — reapply: retire the FX plugs of the allocations being replaced
    // =========================================================================

    /**
     * Each apply books a realized-FX plug for its slices (bill rate vs note rate). Reapply throws
     * those allocations away and applies a new set, which books its own plug — so the plugs of the
     * old set must be retired first, or FX is realized twice (once for what was applied before and
     * again for what is applied now).
     *
     * <p>They are retired with the GL engine's own reversal ({@link GLPostingService#postReversal}):
     * an append-only mirror entry that marks the original reversed, exactly how a bounced payment or
     * a voided sale is undone. Every entry still live for this note is a plug except the raise
     * contra, which stays — the note's full DR AP-control does not change on reapply. A plug already
     * reversed by an earlier reapply, and the reversal entries themselves, are not live, so repeated
     * reapplies only ever retire the latest plug. The reversal is dated like the plugs (note date) so
     * the retirement and its replacement fall in the same period. A base-currency note books no plug,
     * so this posts nothing for it.
     */
    private void reverseLiveFxPlugs(ApDebitNote note) {
        List<String> live = glPosting.findLiveEntryUids(
                note.getCompanyId(), JournalSourceType.AP_DEBIT_NOTE, note.getUid());
        for (String entryUid : live) {
            if (entryUid.equals(note.getGlEntryUid())) {
                continue; // the raise contra stays
            }
            glPosting.postReversal(entryUid, note.getNoteDate(), JournalSourceType.AP_DEBIT_NOTE,
                    note.getUid(), actorId(),
                    "Debit note " + note.getDebitNoteNumber() + " re-applied");
        }
    }

    // =========================================================================
    // GL — raise full contra
    // =========================================================================

    /**
     * Raise journal (base currency): DR AP-control (baseTotal) / CR Purchases (baseNet)
     * [+ CR VAT_INPUT (baseVat)]. Balances by construction: DR == baseTotal == baseNet + baseVat == ΣCR.
     */
    private JournalEntryDto postRaiseContraToGl(ApDebitNote note, Long companyId, Long branchId,
                                                 String baseCurrency, BigDecimal baseNet,
                                                 BigDecimal baseVat, BigDecimal baseTotal,
                                                 BigDecimal grniBase) {
        ChartOfAccount apAcct        = glConfig.resolve(companyId, GlConfigKey.ACCOUNTS_PAYABLE);

        List<LineDraft> lines = new ArrayList<>();
        // DR AP-control = baseTotal (no FX plug at raise — that moves to apply)
        lines.add(new LineDraft(apAcct.getId(), baseTotal, BigDecimal.ZERO, baseCurrency,
                "AP control — debit note " + note.getDebitNoteNumber()));
        if (grniBase != null) {
            // AP-15 / LBO-09: a purchase return. The return's stock movement already took the goods
            // out of Inventory against GRNI; crediting GRNI here closes that pair, so the net effect
            // is DR AP / CR Inventory — billed or not — and Purchases (profit) is never touched.
            ChartOfAccount grniAcct = glConfig.resolve(companyId, GlConfigKey.GRNI);
            lines.add(new LineDraft(grniAcct.getId(), BigDecimal.ZERO, grniBase, baseCurrency,
                    "Purchase return GRNI — debit note " + note.getDebitNoteNumber()));
            // Foreign-currency note: AP is relieved at the note's rate, the goods left at the
            // receipt's rate — the difference is realised FX.
            BigDecimal fxDiff = baseNet.subtract(grniBase);
            if (fxDiff.signum() > 0) {
                lines.add(new LineDraft(
                        glConfig.resolve(companyId, GlConfigKey.REALIZED_FX_GAIN).getId(),
                        BigDecimal.ZERO, fxDiff, baseCurrency,
                        "Realized FX gain — debit note " + note.getDebitNoteNumber()));
            } else if (fxDiff.signum() < 0) {
                lines.add(new LineDraft(
                        glConfig.resolve(companyId, GlConfigKey.REALIZED_FX_LOSS).getId(),
                        fxDiff.negate(), BigDecimal.ZERO, baseCurrency,
                        "Realized FX loss — debit note " + note.getDebitNoteNumber()));
            }
        } else if (baseNet.compareTo(BigDecimal.ZERO) > 0) {
            ChartOfAccount purchasesAcct = glConfig.resolve(companyId, GlConfigKey.PURCHASES);
            lines.add(new LineDraft(purchasesAcct.getId(), BigDecimal.ZERO, baseNet, baseCurrency,
                    "Debit note net — " + note.getDebitNoteNumber()));
        }
        // CR VAT_INPUT (contra to input-VAT DR posted on bill-match; ADR-0017 D-7)
        if (baseVat.compareTo(BigDecimal.ZERO) > 0) {
            ChartOfAccount vatAcct = glConfig.resolve(companyId, GlConfigKey.VAT_INPUT);
            lines.add(new LineDraft(vatAcct.getId(), BigDecimal.ZERO, baseVat, baseCurrency,
                    "Debit note VAT — " + note.getDebitNoteNumber()));
        }

        JournalEntryDraft draft = new JournalEntryDraft(
                companyId, branchId,
                note.getNoteDate(),
                "AP Debit Note " + note.getDebitNoteNumber(),
                JournalSourceType.AP_DEBIT_NOTE,
                note.getUid(), null, actorId(), lines);

        return glPosting.post(draft);
    }

    // =========================================================================
    // Core apply logic — shared by raise (auto-apply) + apply + reapply
    // =========================================================================

    /**
     * Appends {@code ap_debit_note_allocations} (or tops up the note's existing row for a bill it
     * already reduced), decrements bill outstanding and DN unapplied,
     * posts realized-FX plug per allocation when settlement_rate differs from bill rate.
     * Mirrors {@link com.erp.modules.ar.service.ArCreditNoteServiceImpl#doApplyAllocations} with
     * signs inverted for the AP side (DR AP / CR bill-base).
     */
    private List<ApDebitNoteAllocation> doApplyAllocations(
            ApDebitNote note,
            Long companyId,
            List<AllocationLineRequest> lines,
            String baseCurrency,
            int baseScale) {

        BigDecimal dnRate = note.getFxRate() != null ? note.getFxRate() : BigDecimal.ONE;

        BigDecimal totalApplied    = BigDecimal.ZERO;
        BigDecimal sumBaseRelieved = BigDecimal.ZERO; // Σ(face × bill_rate)  — original AP base
        BigDecimal sumBaseSettled  = BigDecimal.ZERO; // Σ(face × dn_rate)    — DN base
        // The note's existing rows, keyed by bill (empty after reapply's delete) + rows this call touched.
        Map<Long, ApDebitNoteAllocation> byBill = new HashMap<>();
        for (ApDebitNoteAllocation existing : dnAllocations.findByDebitNoteId(note.getId())) {
            byBill.put(existing.getSupplierBillId(), existing);
        }
        Map<Long, ApDebitNoteAllocation> touched = new LinkedHashMap<>();

        for (AllocationLineRequest line : lines) {
            SupplierBill bill = bills.findByCompanyIdAndUid(companyId, line.supplierBillUid())
                    .orElseThrow(() -> new NotFoundException("Supplier bill not found."));

            // AP-14: a supplier's credit may only reduce THAT supplier's bills, in the same currency
            // — a TZS note from supplier A used to wipe a USD bill of supplier B figure for figure.
            assertSameSupplierAndCurrency(note.getSupplierId(), note.getCurrency().value(), bill);

            // Guard: slice must not exceed current bill outstanding (bill uid not exposed)
            if (line.allocatedAmount().compareTo(bill.getOutstandingAmount()) > 0) {
                throw new IllegalStateException(
                        "The amount being applied exceeds the outstanding balance on one of the selected bills."
                        + " Please reduce the allocation amount for that bill.");
            }

            // Guard: slice must not exceed remaining DN unapplied (DN uid not exposed)
            BigDecimal remaining = note.getUnappliedAmount().subtract(totalApplied);
            if (line.allocatedAmount().compareTo(remaining) > 0) {
                throw new IllegalStateException(
                        "The amount being applied exceeds the remaining unapplied balance on this debit note."
                        + " Please reduce the allocation amount so it does not exceed the available credit.");
            }

            // Per-allocation base amounts (mirrors payment allocation mechanics)
            BigDecimal billRate       = bill.getFxRate() != null ? bill.getFxRate() : BigDecimal.ONE;
            BigDecimal baseRelieved   = line.allocatedAmount()
                    .multiply(billRate).setScale(baseScale, RoundingMode.HALF_UP);
            BigDecimal baseSettledSlice = line.allocatedAmount()
                    .multiply(dnRate).setScale(baseScale, RoundingMode.HALF_UP);

            // Decrement bill outstanding (face + base)
            bill.setOutstandingAmount(bill.getOutstandingAmount().subtract(line.allocatedAmount()));
            BigDecimal currentBaseOutstanding = bill.getBaseOutstandingAmount() != null
                    ? bill.getBaseOutstandingAmount() : bill.getGrossAmount();
            bill.setBaseOutstandingAmount(
                    currentBaseOutstanding.subtract(baseRelieved).max(BigDecimal.ZERO));
            bill.setStatus(deriveBillStatus(bill.getOutstandingAmount(), bill.getGrossAmount()));
            bill.setUpdatedAt(Instant.now());
            bill.setUpdatedBy(actorId());
            bills.save(bill);

            // Persist junction row — or top up the note's existing row for this bill. The table holds
            // ONE row per (note, bill) pair (uq_ap_debit_note_allocation_pair), so applying more of a
            // part-applied note to a bill it already reduced — or two slices for the same bill in one
            // request — adds to that row. The settlement rate is the note's own rate, identical on
            // every slice, so the merged row's base is simply the sum of the slices' bases.
            ApDebitNoteAllocation alloc = byBill.get(bill.getId());
            if (alloc == null) {
                alloc = new ApDebitNoteAllocation(
                        companyId, note.getId(), bill.getId(),
                        line.allocatedAmount(), actorId());
                alloc.setBaseAllocatedAmount(baseSettledSlice);
                alloc.setSettlementRate(dnRate);
            } else {
                alloc.setAllocatedAmount(alloc.getAllocatedAmount().add(line.allocatedAmount()));
                alloc.setBaseAllocatedAmount((alloc.getBaseAllocatedAmount() != null
                        ? alloc.getBaseAllocatedAmount() : BigDecimal.ZERO).add(baseSettledSlice));
            }
            alloc = dnAllocations.save(alloc);
            byBill.put(bill.getId(), alloc);
            touched.put(bill.getId(), alloc);

            totalApplied    = totalApplied.add(line.allocatedAmount());
            sumBaseRelieved = sumBaseRelieved.add(baseRelieved);
            sumBaseSettled  = sumBaseSettled.add(baseSettledSlice);
        }

        // Guard: total applied must not exceed DN unapplied (Σ invariant — DN uid not exposed)
        if (totalApplied.compareTo(note.getUnappliedAmount()) > 0) {
            throw new IllegalStateException(
                    "The combined allocation total exceeds the unapplied balance remaining on this debit note."
                    + " Please adjust the allocation lines so they do not exceed the available credit.");
        }

        // ── Post realized-FX plug per this batch (OMITTED when rates identical) ──
        // delta = Σ(face × bill_rate) − Σ(face × dn_rate) = sumBaseRelieved − sumBaseSettled
        //   delta > 0: bill base relieved exceeds DN base → CR REALIZED_FX_GAIN (we owe less)
        //   delta < 0: DN base exceeds bill base relieved → DR REALIZED_FX_LOSS
        //   delta == 0: single-currency or same rate → no FX leg (byte-identical path)
        BigDecimal fxDelta = sumBaseRelieved.subtract(sumBaseSettled);
        if (fxDelta.compareTo(BigDecimal.ZERO) != 0) {
            ChartOfAccount apAcct = glConfig.resolve(companyId, GlConfigKey.ACCOUNTS_PAYABLE);
            List<LineDraft> fxLines = new ArrayList<>();

            if (fxDelta.compareTo(BigDecimal.ZERO) > 0) {
                // We relieved MORE AP base than the DN cost → realized FX GAIN.
                // DR AP plug / CR Realized FX Gain.
                ChartOfAccount fxGainAcct = glConfig.resolve(companyId, GlConfigKey.REALIZED_FX_GAIN);
                fxLines.add(new LineDraft(apAcct.getId(), fxDelta, BigDecimal.ZERO,
                        baseCurrency, "AP control FX plug — DN apply " + note.getDebitNoteNumber()));
                fxLines.add(new LineDraft(fxGainAcct.getId(), BigDecimal.ZERO, fxDelta,
                        baseCurrency, "Realized FX gain — DN apply " + note.getDebitNoteNumber()));
            } else {
                // We relieved LESS AP base than the DN cost → realized FX LOSS.
                // DR Realized FX Loss / CR AP plug.
                ChartOfAccount fxLossAcct = glConfig.resolve(companyId, GlConfigKey.REALIZED_FX_LOSS);
                fxLines.add(new LineDraft(fxLossAcct.getId(), fxDelta.negate(), BigDecimal.ZERO,
                        baseCurrency, "Realized FX loss — DN apply " + note.getDebitNoteNumber()));
                fxLines.add(new LineDraft(apAcct.getId(), BigDecimal.ZERO, fxDelta.negate(),
                        baseCurrency, "AP control FX plug — DN apply " + note.getDebitNoteNumber()));
            }

            JournalEntryDraft fxDraft = new JournalEntryDraft(
                    companyId,
                    note.getBranchId(),
                    note.getNoteDate(),
                    "DN Apply FX " + note.getDebitNoteNumber(),
                    JournalSourceType.AP_DEBIT_NOTE,
                    note.getUid(),
                    null,
                    actorId(),
                    fxLines);
            glPosting.post(fxDraft);
        }

        // ── Update DN unapplied_amount + status ──
        BigDecimal newUnapplied = note.getUnappliedAmount().subtract(totalApplied);
        note.setUnappliedAmount(newUnapplied);
        BigDecimal currentBaseUnapplied = note.getBaseUnappliedAmount() != null
                ? note.getBaseUnappliedAmount() : sumBaseSettled; // safe fallback
        note.setBaseUnappliedAmount(
                currentBaseUnapplied.subtract(sumBaseSettled).max(BigDecimal.ZERO));
        note.setStatus(deriveDnStatus(newUnapplied, note.getAmount()));
        note.setUpdatedAt(Instant.now());
        note.setUpdatedBy(actorId());
        notes.save(note);

        // The allocation rows this call created or topped up (a topped-up row carries its new total).
        return new ArrayList<>(touched.values());
    }

    // =========================================================================
    // Status helpers
    // =========================================================================

    /**
     * Status after a debit-note relief (mirrors {@code ApPaymentServiceImpl.billStatusAfterPayment}):
     * PAID when fully relieved, else PARTIALLY_PAID. The codebase convention is that any relief
     * touch yields PAID/PARTIALLY_PAID (a bill that has had a DN/payment applied is never restored
     * to MATCHED/APPROVED). {@code gross} is unused but kept for signature parity / future use.
     */
    private static SupplierBillStatus deriveBillStatus(BigDecimal outstanding, BigDecimal gross) {
        return outstanding.compareTo(BigDecimal.ZERO) == 0
                ? SupplierBillStatus.PAID
                : SupplierBillStatus.PARTIALLY_PAID;
    }

    private static ApDebitNoteStatus deriveDnStatus(BigDecimal unapplied, BigDecimal amount) {
        if (unapplied.compareTo(BigDecimal.ZERO) == 0) return ApDebitNoteStatus.APPLIED;
        if (unapplied.compareTo(amount) < 0) return ApDebitNoteStatus.PARTIAL;
        return ApDebitNoteStatus.UNAPPLIED;
    }

    /**
     * Minor-unit scale for rounding. TZS=0, USD/EUR/KES/GBP=2.
     * Defaults to 2 when the currency is unrecognised (safe fallback).
     */
    static int baseMinorUnits(String currencyCode) {
        if (currencyCode == null) return 2;
        return switch (currencyCode) {
            case "TZS", "JPY", "KRW" -> 0;
            case "BHD", "KWD", "OMR" -> 3;
            default -> 2;
        };
    }

    // =========================================================================

    static final String OTHER_SUPPLIER_BILL =
            "This bill belongs to a different supplier. A debit note can only reduce bills of the"
                    + " supplier it was raised for.";
    static final String OTHER_CURRENCY_BILL =
            "This bill is in a different currency from the debit note. Apply the note only to bills"
                    + " in the same currency.";

    /** AP-14: the note and the bill must share the supplier and the currency. */
    static void assertSameSupplierAndCurrency(Long noteSupplierId, String noteCurrency,
                                              SupplierBill bill) {
        if (noteSupplierId == null || !noteSupplierId.equals(bill.getSupplierId())) {
            throw new ConflictException(OTHER_SUPPLIER_BILL);
        }
        String billCurrency = bill.getCurrency() != null ? bill.getCurrency().value() : null;
        if (noteCurrency == null || !noteCurrency.equals(billCurrency)) {
            throw new ConflictException(OTHER_CURRENCY_BILL);
        }
    }

    private Long branchId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.branchId() : null;
    }

    private Long actorId() {
        RequestContext.Principal p = RequestContext.get();
        return p != null ? p.userId() : null;
    }

    static ApDebitNoteDto toDto(ApDebitNote n, List<ApDebitNoteAllocation> allocs,
                                 SupplierBillRepository billRepo) {
        List<AllocationDto> allocDtos = allocs == null ? List.of() : allocs.stream()
                .map(a -> {
                    // Company-scoped, from the LOADED debit note — a note and its allocated bills
                    // always share a company, so this resolves the same row for every legitimate
                    // call while closing the confused-deputy hole the bare finder left open.
                    String billUid = billRepo.findByCompanyIdAndId(n.getCompanyId(), a.getSupplierBillId())
                            .map(b -> b.getUid()).orElse(null);
                    return new AllocationDto(a.getId(), a.getSupplierBillId(), billUid,
                            a.getAllocatedAmount());
                })
                .toList();
        return new ApDebitNoteDto(
                n.getId(), n.getUid(), n.getCompanyId(), n.getBranchId(), n.getSupplierId(),
                n.getDebitNoteNumber(), n.getSupplierBillId(), n.getNoteDate(),
                n.getAmount(), n.getNetAmount(), n.getVatAmount(),
                n.getCurrency().value(), n.getReason(), n.getGlEntryUid(), n.getOrigin(),
                n.getOriginRef(),
                n.getUnappliedAmount(), n.getBaseAmount(), n.getBaseUnappliedAmount(),
                n.getFxRate(), n.getStatus(),
                allocDtos);
    }
}
