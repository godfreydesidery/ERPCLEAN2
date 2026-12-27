package com.erp.api;

import com.erp.modules.bi.domain.dto.PeriodCloseCheckDto;
import com.erp.modules.bi.service.PeriodCloseCheckService;
import com.erp.modules.gl.domain.dto.ClosePeriodRequest;
import com.erp.modules.gl.domain.dto.FiscalPeriodDto;
import com.erp.modules.gl.domain.dto.FiscalYearDto;
import com.erp.modules.gl.domain.dto.OpenFiscalYearRequest;
import com.erp.modules.gl.domain.dto.ReopenPeriodRequest;
import com.erp.modules.gl.service.FiscalCalendarService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Fiscal year + period management controller (ADR-0013, FR-GL-08/09).
 * Permission codes: GL.VIEW, GL.PERIOD.CLOSE (close and reopen; a reopen also needs a second
 * holder of GL.PERIOD.CLOSE to approve it).
 */
@RestController
@RequestMapping("/api/v1/gl/periods")
public class FiscalPeriodController {

    private final FiscalCalendarService service;
    private final PeriodCloseCheckService closeCheck;

    public FiscalPeriodController(FiscalCalendarService service,
                                  PeriodCloseCheckService closeCheck) {
        this.service    = service;
        this.closeCheck = closeCheck;
    }

    // -------------------------------------------------------------------------
    // Fiscal years
    // -------------------------------------------------------------------------

    @PostMapping("/fiscal-years")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.scoped(#req.companyUid,'company','GL.PERIOD.CLOSE')")
    public FiscalYearDto openFiscalYear(@Valid @RequestBody OpenFiscalYearRequest req) {
        return service.openFiscalYear(req);
    }

    @GetMapping("/fiscal-years/uid/{uid}")
    @PreAuthorize("@perm.has('GL.VIEW')")
    public FiscalYearDto getFiscalYear(@PathVariable String uid) {
        return service.getFiscalYearByUid(uid);
    }

    @GetMapping("/fiscal-years")
    @PreAuthorize("@perm.has('GL.VIEW')")
    public List<FiscalYearDto> listFiscalYears(@RequestParam Long companyId) {
        return service.listFiscalYears(companyId);
    }

    // -------------------------------------------------------------------------
    // Fiscal periods
    // -------------------------------------------------------------------------

    // #563 W22 (owner ruling 2026-12-27): posting depreciation and currency revaluation asks for the
    // period, so whoever may post them reads this list. Dates and status only; the service still
    // limits it to a company the caller may act in.
    @GetMapping
    @PreAuthorize("@perm.has('GL.VIEW') or @perm.has('FA.DEPRECIATE') or @perm.has('FX.REVALUE')")
    public List<FiscalPeriodDto> listPeriods(@RequestParam Long companyId) {
        return service.listPeriods(companyId);
    }

    @GetMapping("/uid/{uid}")
    @PreAuthorize("@perm.has('GL.VIEW')")
    public FiscalPeriodDto getPeriod(@PathVariable String uid) {
        return service.getPeriodByUid(uid);
    }

    /**
     * Pre-close checklist for the period (G-32 / INT-G26 / F-05): open posting exceptions, failed
     * background updates, unreconciled till sessions, held offline sales, the depreciation run and
     * the VAT return. Read-only; {@code /close} re-runs it and refuses while it has warnings.
     */
    @GetMapping("/uid/{uid}/close-check")
    @PreAuthorize("@perm.scoped(#uid,'fiscalperiod','GL.VIEW')")
    public PeriodCloseCheckDto closeCheck(@PathVariable String uid) {
        return closeCheck.check(uid);
    }

    /**
     * Closes the period (G-32). Refused while the close-check has warnings, unless the body says
     * {@code closeAnyway: true} with a {@code reason}; the override is audited. Body optional.
     */
    @PostMapping("/uid/{uid}/close")
    @PreAuthorize("@perm.scoped(#uid,'fiscalperiod','GL.PERIOD.CLOSE')")
    public FiscalPeriodDto closePeriod(@PathVariable String uid,
                                       @Valid @RequestBody(required = false) ClosePeriodRequest request) {
        return closeCheck.closeWithChecks(uid, request);
    }

    /**
     * Reopens a closed period on a second person's approval (G-32): the body carries a colleague's
     * username and password, verified server-side. Root may reopen without one (audited).
     */
    @PostMapping("/uid/{uid}/reopen")
    @PreAuthorize("@perm.scoped(#uid,'fiscalperiod','GL.PERIOD.CLOSE')")
    public FiscalPeriodDto reopenPeriod(@PathVariable String uid,
                                        @Valid @RequestBody(required = false) ReopenPeriodRequest request) {
        return service.reopenPeriod(uid, request);
    }
}
