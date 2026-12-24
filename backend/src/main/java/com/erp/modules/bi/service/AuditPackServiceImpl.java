package com.erp.modules.bi.service;

import com.erp.modules.ap.domain.dto.ApReconciliationDto;
import com.erp.modules.ap.service.ApReconciliationAsAtQuery;
import com.erp.modules.ar.domain.dto.ArReconciliationDto;
import com.erp.modules.ar.service.ArReconciliationAsAtQuery;
import com.erp.modules.bi.domain.dto.AuditPackDto;
import com.erp.modules.bi.domain.dto.AuditPackSectionDto;
import com.erp.modules.bi.domain.enums.AuditPackSection;
import com.erp.modules.fixedassets.domain.dto.FixedAssetReconciliationDto;
import com.erp.modules.fixedassets.service.FixedAssetReconQuery;
import com.erp.modules.gl.domain.dto.GlConfigDto;
import com.erp.modules.gl.domain.dto.GlPostingExceptionDto;
import com.erp.modules.gl.domain.dto.JournalEntryDto;
import com.erp.modules.gl.domain.dto.JournalSearchCriteria;
import com.erp.modules.gl.domain.dto.TrialBalanceRangeDto;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.gl.service.GlPostingExceptionService;
import com.erp.modules.gl.service.JournalService;
import com.erp.modules.gl.service.TrialBalanceQuery;
import com.erp.modules.hr.domain.dto.PayrollGlReconciliationDto;
import com.erp.modules.hr.service.PayrollGlReconciliationQuery;
import com.erp.modules.stock.domain.dto.StockValuationReportDto;
import com.erp.modules.stock.service.StockValuationQuery;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Builds the audit pack from each owning module's own read (G-59, PF-12) — nothing is recomputed
 * here.
 *
 * <p><b>One snapshot.</b> Every section is read inside ONE read-only REPEATABLE READ transaction:
 * on PostgreSQL that is a single snapshot, so the trial balance, the day book and the
 * reconciliations all describe the same instant of the books even while tills keep posting. A
 * section that fails is reported as "could not be produced" rather than failing the pack; the
 * transaction is then marked rollback-only locally (it wrote nothing anyway), which ends it without
 * an unexpected-rollback error.
 *
 * <p>Sections whose own read has no date (fixed assets, inventory valuation) print today's figures
 * and say so — they are not silently presented as period-end balances.
 */
@Service
public class AuditPackServiceImpl implements AuditPackService {

    private static final Logger log = LoggerFactory.getLogger(AuditPackServiceImpl.class);

    /** Same ceiling as the day-book export: beyond this the range must be narrowed. */
    static final int DAY_BOOK_MAX_ENTRIES = 10_000;
    private static final int DAY_BOOK_PAGE_SIZE = 500;
    /** Posting exceptions printed; more than this is noted, not printed. */
    static final int POSTING_EXCEPTIONS_MAX = 5_000;

    private final ScopeGuard                   scopeGuard;
    private final TrialBalanceQuery            trialBalance;
    private final JournalService               journals;
    private final ArReconciliationAsAtQuery    arRecon;
    private final ApReconciliationAsAtQuery    apRecon;
    private final FixedAssetReconQuery         faRecon;
    private final GlConfigService              glConfigs;
    private final StockValuationQuery stockValuation;
    private final PayrollGlReconciliationQuery payrollRecon;
    private final GlPostingExceptionService    postingExceptions;
    private final TransactionTemplate          snapshot;

    public AuditPackServiceImpl(ScopeGuard scopeGuard,
                                TrialBalanceQuery trialBalance,
                                JournalService journals,
                                ArReconciliationAsAtQuery arRecon,
                                ApReconciliationAsAtQuery apRecon,
                                FixedAssetReconQuery faRecon,
                                GlConfigService glConfigs,
                                StockValuationQuery stockValuation,
                                PayrollGlReconciliationQuery payrollRecon,
                                GlPostingExceptionService postingExceptions,
                                PlatformTransactionManager transactionManager) {
        this.scopeGuard        = scopeGuard;
        this.trialBalance      = trialBalance;
        this.journals          = journals;
        this.arRecon           = arRecon;
        this.apRecon           = apRecon;
        this.faRecon           = faRecon;
        this.glConfigs         = glConfigs;
        this.stockValuation    = stockValuation;
        this.payrollRecon      = payrollRecon;
        this.postingExceptions = postingExceptions;
        TransactionTemplate t = new TransactionTemplate(transactionManager);
        t.setReadOnly(true);
        t.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.snapshot = t;
    }

    @Override
    public AuditPackDto assemble(Long companyId, LocalDate from, LocalDate to,
                                 Set<AuditPackSection> allowed) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        if (from == null || to == null) {
            throw new IllegalArgumentException("Choose the period the audit pack should cover.");
        }
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("The end date must be on or after the start date.");
        }
        return snapshot.execute(status -> {
            Builder b = new Builder(allowed);

            b.section(AuditPackSection.TRIAL_BALANCE, () -> {
                b.trialBalance = trialBalance.computeRange(companyId, from, to, null);
                return "Opening balances before " + from + ", movement " + from + " to " + to
                        + ", closing balances as at " + to + ". All branches.";
            });

            b.section(AuditPackSection.JOURNAL_DAY_BOOK, () -> dayBook(b, companyId, from, to));

            b.section(AuditPackSection.AR_RECONCILIATION, () -> {
                b.ar = arRecon.reconcile(companyId, to);
                return "Customer sub-ledger and AR control account as at " + to + ".";
            });

            b.section(AuditPackSection.AP_RECONCILIATION, () -> {
                b.ap = apRecon.reconcile(companyId, to);
                return "Supplier sub-ledger and AP control account as at " + to + ".";
            });

            b.section(AuditPackSection.FIXED_ASSET_RECONCILIATION, () -> {
                if (!mapped(companyId, GlConfigKey.FIXED_ASSETS,
                        GlConfigKey.ACCUMULATED_DEPRECIATION)) {
                    throw new Unavailable("No GL accounts are set up for fixed assets and"
                            + " accumulated depreciation under Posting Accounts.");
                }
                b.fa = faRecon.reconcile(companyId);
                return "Current figures (the register has no as-at date): assets in service now"
                        + " against the full GL balances.";
            });

            b.section(AuditPackSection.INVENTORY_VALUATION, () -> {
                b.stock = stockValuation.report(companyId);
                return "Current figures (stock is valued at today's on-hand cost, not as at "
                        + to + ").";
            });

            b.section(AuditPackSection.PAYROLL_RECONCILIATION, () -> {
                b.payroll = payrollRecon.reconcile(companyId, from, to);
                return "Payroll runs with a pay date from " + from + " to " + to + ".";
            });

            b.section(AuditPackSection.POSTING_EXCEPTIONS, () -> {
                Page<GlPostingExceptionDto> page = postingExceptions.list(companyId, null, from, to,
                        true, PageRequest.of(0, POSTING_EXCEPTIONS_MAX));
                b.exceptions = page.getContent();
                b.exceptionsTruncated = page.getTotalElements() > POSTING_EXCEPTIONS_MAX;
                return "Automatic postings attempted for " + from + " to " + to
                        + " that failed, open and resolved."
                        + (b.exceptionsTruncated ? " Only the first "
                                + String.format("%,d", POSTING_EXCEPTIONS_MAX) + " are listed." : "");
            });

            if (b.failed) {
                status.setRollbackOnly();   // local: ends the read-only snapshot without an error
            }
            return new AuditPackDto(companyId, from, to, b.sections, b.trialBalance, b.dayBook,
                    b.ar, b.ap, b.fa, b.stock, b.payroll, b.exceptions, b.exceptionsTruncated);
        });
    }

    // -------------------------------------------------------------------------

    private String dayBook(Builder b, Long companyId, LocalDate from, LocalDate to) {
        JournalSearchCriteria criteria = new JournalSearchCriteria(from, to, null, null, null);
        Sort oldestFirst = Sort.by(Sort.Order.asc("postingDate"), Sort.Order.asc("id"));
        long total = journals.search(companyId, criteria, PageRequest.of(0, 1, oldestFirst))
                .getTotalElements();
        if (total > DAY_BOOK_MAX_ENTRIES) {
            throw new Unavailable("This period holds " + String.format("%,d", total)
                    + " journals, more than " + String.format("%,d", DAY_BOOK_MAX_ENTRIES)
                    + ". Export the journal day book in shorter ranges from Journal Entries.");
        }
        List<JournalEntryDto> entries = new ArrayList<>();
        Page<JournalEntryDto> page;
        int pageNo = 0;
        do {
            page = journals.search(companyId, criteria,
                    PageRequest.of(pageNo++, DAY_BOOK_PAGE_SIZE, oldestFirst));
            entries.addAll(page.getContent());
        } while (page.hasNext());
        b.dayBook = entries;
        return entries.size() + " journals posted from " + from + " to " + to + ", every line.";
    }

    /** True when every key has an account mapped (read through the non-throwing list). */
    private boolean mapped(Long companyId, GlConfigKey... keys) {
        Map<GlConfigKey, Long> byKey = new EnumMap<>(GlConfigKey.class);
        for (GlConfigDto c : glConfigs.list(companyId)) {
            if (c.accountId() != null) {
                byKey.put(c.configKey(), c.accountId());
            }
        }
        for (GlConfigKey k : keys) {
            if (!byKey.containsKey(k)) {
                return false;
            }
        }
        return true;
    }

    /** A section that cannot be produced for a known, user-safe reason. */
    static final class Unavailable extends RuntimeException {
        Unavailable(String message) {
            super(message, null, false, false);
        }
    }

    /** Collects the sections in order, recording why each one is in or out. */
    private static final class Builder {
        private final Set<AuditPackSection> allowed;
        final List<AuditPackSectionDto> sections = new ArrayList<>();
        boolean failed;

        TrialBalanceRangeDto trialBalance;
        List<JournalEntryDto> dayBook;
        ArReconciliationDto ar;
        ApReconciliationDto ap;
        FixedAssetReconciliationDto fa;
        StockValuationReportDto stock;
        PayrollGlReconciliationDto payroll;
        List<GlPostingExceptionDto> exceptions;
        boolean exceptionsTruncated;

        Builder(Set<AuditPackSection> allowed) {
            this.allowed = Objects.requireNonNullElse(allowed, Set.of());
        }

        /** Runs one section's read; the supplier returns the note printed with it. */
        void section(AuditPackSection s, Supplier<String> read) {
            if (!allowed.contains(s)) {
                sections.add(new AuditPackSectionDto(s, s.title(), false,
                        "Left out: you do not have permission to view this report."));
                return;
            }
            try {
                sections.add(new AuditPackSectionDto(s, s.title(), true, read.get()));
            } catch (Unavailable e) {
                sections.add(new AuditPackSectionDto(s, s.title(), false,
                        "Left out: " + e.getMessage()));
            } catch (RuntimeException e) {
                failed = true;
                log.warn("Audit pack section {} could not be produced: {}", s, e.toString());
                sections.add(new AuditPackSectionDto(s, s.title(), false,
                        "Left out: this report could not be produced. Open it on its own screen to"
                                + " see why."));
            }
        }
    }
}
