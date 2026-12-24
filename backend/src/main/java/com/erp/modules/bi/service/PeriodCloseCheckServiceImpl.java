package com.erp.modules.bi.service;

import com.erp.modules.bi.domain.dto.PeriodCloseCheckDto;
import com.erp.modules.bi.domain.dto.PeriodCloseCheckItemDto;
import com.erp.modules.bi.domain.enums.CloseCheckSeverity;
import com.erp.modules.fixedassets.domain.dto.FixedAssetDto;
import com.erp.modules.fixedassets.domain.enums.FixedAssetStatus;
import com.erp.modules.fixedassets.service.DepreciationRunService;
import com.erp.modules.fixedassets.service.FixedAssetService;
import com.erp.modules.gl.domain.dto.ClosePeriodRequest;
import com.erp.modules.gl.domain.dto.FiscalPeriodDto;
import com.erp.modules.gl.domain.dto.PeriodCloseOverride;
import com.erp.modules.gl.domain.enums.PeriodStatus;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlPostingExceptionService;
import com.erp.modules.sales.service.PosOfflineSyncService;
import com.erp.modules.sales.service.PosSessionService;
import com.erp.modules.tax.domain.dto.VatReturnDto;
import com.erp.modules.tax.domain.enums.VatReturnStatus;
import com.erp.modules.tax.service.VatReturnService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.events.StuckDomainEventService;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * Assembles the period-close pre-check from each owning module's own read service.
 *
 * <p>Deliberately NOT {@code @Transactional}: every delegate runs in its own read-only
 * transaction, so one check that fails (an unmapped setting, a module the company does not use)
 * is reported as "could not be checked" without marking a shared transaction rollback-only and
 * failing the whole list. The period itself is loaded first and unguarded — its tenant check is
 * what scopes every later read to the period's company.
 */
@Service
public class PeriodCloseCheckServiceImpl implements PeriodCloseCheckService {

    private static final Logger log = LoggerFactory.getLogger(PeriodCloseCheckServiceImpl.class);

    static final String ALREADY_CLOSED = "This period is already CLOSED.";

    static final String REASON_REQUIRED =
            "To close anyway, give a reason. It is kept with the period's history.";

    static final String REASON_TOO_LONG =
            "Keep the reason to " + ClosePeriodRequest.REASON_MAX + " characters or fewer.";

    /** VAT returns are monthly; this bounds the scan to ~40 years of them. */
    private static final int VAT_SCAN_PAGES = 5;
    private static final int VAT_PAGE_SIZE = 100;

    private final FiscalCalendarService periods;
    private final GlPostingExceptionService postingExceptions;
    private final StuckDomainEventService stuckEvents;
    private final PosSessionService posSessions;
    private final PosOfflineSyncService offlineSales;
    private final DepreciationRunService depreciationRuns;
    private final FixedAssetService fixedAssets;
    private final VatReturnService vatReturns;

    public PeriodCloseCheckServiceImpl(FiscalCalendarService periods,
                                       GlPostingExceptionService postingExceptions,
                                       StuckDomainEventService stuckEvents,
                                       PosSessionService posSessions,
                                       PosOfflineSyncService offlineSales,
                                       DepreciationRunService depreciationRuns,
                                       FixedAssetService fixedAssets,
                                       VatReturnService vatReturns) {
        this.periods           = periods;
        this.postingExceptions = postingExceptions;
        this.stuckEvents       = stuckEvents;
        this.posSessions       = posSessions;
        this.offlineSales      = offlineSales;
        this.depreciationRuns  = depreciationRuns;
        this.fixedAssets       = fixedAssets;
        this.vatReturns        = vatReturns;
    }

    @Override
    public PeriodCloseCheckDto check(String periodUid) {
        FiscalPeriodDto p = periods.getPeriodByUid(periodUid);   // tenant check happens here
        Long companyId = p.companyId();
        List<PeriodCloseCheckItemDto> items = new ArrayList<>();

        items.add(run("POSTING_EXCEPTIONS", () -> {
            long n = postingExceptions.list(companyId, null, p.startDate(), p.endDate(), false,
                    PageRequest.of(0, 1)).getTotalElements();
            return n == 0
                    ? ok("POSTING_EXCEPTIONS", "No open posting exceptions in this period.")
                    : warn("POSTING_EXCEPTIONS", n + " automatic posting(s) in this period failed and"
                            + " are not in the ledger. Re-post them under Posting Exceptions.", n);
        }));

        items.add(run("FAILED_EVENTS", () -> {
            long n = stuckEvents.summary(companyId).failed();
            return n == 0
                    ? ok("FAILED_EVENTS", "All background updates between modules were delivered.")
                    : warn("FAILED_EVENTS", n + " background update(s) could not be delivered, so"
                            + " some stock or ledger effects may be missing. See Posting Exceptions.", n);
        }));

        items.add(run("POS_SESSIONS_UNRECONCILED", () -> {
            long n = posSessions.countClosedNotReconciled(companyId, p.startDate(), p.endDate());
            return n == 0
                    ? ok("POS_SESSIONS_UNRECONCILED", "Every till session closed in this period is reconciled.")
                    : warn("POS_SESSIONS_UNRECONCILED", n + " till session(s) closed in this period"
                            + " are not reconciled yet.", n);
        }));

        items.add(run("OFFLINE_SALES_HELD", () -> {
            long n = offlineSales.countOpenHeldSales(companyId);
            return n == 0
                    ? ok("OFFLINE_SALES_HELD", "No offline sales are held awaiting review.")
                    : warn("OFFLINE_SALES_HELD", n + " offline sale(s) were held and not posted, and"
                            + " still await a manager's review.", n);
        }));

        items.add(run("DEPRECIATION_RUN", () -> {
            if (depreciationRuns.existsForPeriod(companyId, p.id())) {
                return ok("DEPRECIATION_RUN", "Depreciation is posted for this period.");
            }
            Page<FixedAssetDto> inService = fixedAssets.listByCompany(companyId,
                    FixedAssetStatus.IN_SERVICE, PageRequest.of(0, 1));
            return inService.getTotalElements() == 0
                    ? ok("DEPRECIATION_RUN", "No fixed assets are in service, so no depreciation is due.")
                    : warn("DEPRECIATION_RUN", "No depreciation run is posted for this period.", 0);
        }));

        items.add(run("VAT_RETURN", () -> vatCheck(companyId, p)));

        int warnings = (int) items.stream()
                .filter(i -> i.severity() == CloseCheckSeverity.WARNING).count();
        return new PeriodCloseCheckDto(p.uid(), p.startDate(), p.endDate(), items, warnings);
    }

    @Override
    public FiscalPeriodDto closeWithChecks(String periodUid, ClosePeriodRequest request) {
        FiscalPeriodDto p = periods.getPeriodByUid(periodUid);   // tenant check happens here
        if (p.status() == PeriodStatus.CLOSED) {
            // Say so before the checklist: its warnings would only confuse a no-op.
            throw new ConflictException(ALREADY_CLOSED);
        }
        // Re-run the checklist here rather than trust what the screen showed: the server decides.
        PeriodCloseCheckDto check = check(periodUid);
        if (check.warnings() == 0) {
            return periods.closePeriod(periodUid, null);
        }

        List<String> warnings = check.items().stream()
                .filter(i -> i.severity() == CloseCheckSeverity.WARNING)
                .map(PeriodCloseCheckItemDto::message)
                .toList();
        if (request == null || !request.isCloseAnyway()) {
            throw new ConflictException("This period cannot be closed yet: "
                    + String.join(" ", warnings)
                    + " Clear these first, or choose Close anyway and give a reason.");
        }
        String reason = request.trimmedReason();
        if (reason.isEmpty()) {
            throw new ConflictException(REASON_REQUIRED);
        }
        if (reason.length() > ClosePeriodRequest.REASON_MAX) {
            throw new ConflictException(REASON_TOO_LONG);
        }
        return periods.closePeriod(periodUid, new PeriodCloseOverride(reason, warnings));
    }

    /** VAT returns overlapping the period: any still DRAFT is a warning; none at all is a note. */
    private PeriodCloseCheckItemDto vatCheck(Long companyId, FiscalPeriodDto p) {
        List<String> drafts = new ArrayList<>();
        boolean any = false;
        for (int page = 0; page < VAT_SCAN_PAGES; page++) {
            Page<VatReturnDto> batch = vatReturns.listByCompany(companyId,
                    PageRequest.of(page, VAT_PAGE_SIZE));
            for (VatReturnDto r : batch.getContent()) {
                boolean overlaps = r.periodStart() != null && r.periodEnd() != null
                        && !r.periodStart().isAfter(p.endDate())
                        && !r.periodEnd().isBefore(p.startDate());
                if (!overlaps) {
                    continue;
                }
                any = true;
                if (r.status() != VatReturnStatus.FILED) {
                    drafts.add(r.returnNumber());
                }
            }
            if (!batch.hasNext()) {
                break;
            }
        }
        if (!drafts.isEmpty()) {
            return warn("VAT_RETURN", "VAT return " + String.join(", ", drafts)
                    + " for this period is not filed yet.", drafts.size());
        }
        return any
                ? ok("VAT_RETURN", "The VAT return for this period is filed.")
                : new PeriodCloseCheckItemDto("VAT_RETURN", CloseCheckSeverity.INFO,
                        "No VAT return has been opened for this period. Ignore this if the company"
                                + " is not VAT-registered.", 0);
    }

    /** Runs one check; a failure becomes an INFO line instead of failing the whole list. */
    private static PeriodCloseCheckItemDto run(String code, Supplier<PeriodCloseCheckItemDto> check) {
        try {
            return check.get();
        } catch (RuntimeException ex) {
            log.warn("Period-close check {} could not run: {}", code, ex.toString());
            return new PeriodCloseCheckItemDto(code, CloseCheckSeverity.INFO,
                    "This check could not be run.", 0);
        }
    }

    private static PeriodCloseCheckItemDto ok(String code, String message) {
        return new PeriodCloseCheckItemDto(code, CloseCheckSeverity.OK, message, 0);
    }

    private static PeriodCloseCheckItemDto warn(String code, String message, long count) {
        return new PeriodCloseCheckItemDto(code, CloseCheckSeverity.WARNING, message, count);
    }
}
