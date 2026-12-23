package com.erp.api;

import com.erp.modules.reporting.domain.dto.BranchComparisonDto;
import com.erp.modules.reporting.domain.dto.CashForecastDto;
import com.erp.modules.reporting.domain.dto.ManagementPackDto;
import com.erp.modules.reporting.domain.enums.ExportFormat;
import com.erp.modules.reporting.export.ExportResult;
import com.erp.modules.reporting.export.PlanningReportFlattener;
import com.erp.modules.reporting.export.TabularExporter;
import com.erp.modules.reporting.service.PlanningReportService;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Owner planning reports (G-60): branch P&amp;L comparison, forward cash forecast and the monthly
 * management-accounts pack. Read-only over existing data; nothing stored, nothing posted.
 *
 * <p><b>Permissions</b> — existing codes only, the same ones the underlying statements use:
 * <ul>
 *   <li>Branch comparison: {@code REPORT.PL.VIEW} (it is the Income Statement, per branch).
 *   <li>Cash forecast: {@code REPORT.CASHFLOW.VIEW}.
 *   <li>Management pack: {@code REPORT.PL.VIEW} and {@code REPORT.BS.VIEW} (its core pages) and
 *       {@code REPORT.EXPORT}. Its other sections keep their own screen's gate inside the service
 *       and are left out, with a line saying so, for a caller without it.
 * </ul>
 * Every export also carries its screen's view gate: a download must never reach a caller the
 * screen refuses. {@code assertCanActIn(companyId)} and the branch check run inside the service.
 */
@RestController
@RequestMapping("/api/v1/reports/planning")
public class PlanningReportController {

    private final PlanningReportService   planning;
    private final PlanningReportFlattener flattener;
    private final TabularExporter         exporter;

    public PlanningReportController(PlanningReportService planning,
                                    PlanningReportFlattener flattener,
                                    TabularExporter exporter) {
        this.planning  = planning;
        this.flattener = flattener;
        this.exporter  = exporter;
    }

    // -------------------------------------------------------------------------
    // Branch P&L comparison
    // -------------------------------------------------------------------------

    @GetMapping("/branch-comparison")
    @PreAuthorize("@perm.has('REPORT.PL.VIEW')")
    public BranchComparisonDto branchComparison(
            @RequestParam Long companyId,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate toDate) {
        return planning.branchComparison(companyId, fromDate, toDate);
    }

    @GetMapping("/branch-comparison/export")
    @PreAuthorize("@perm.has('REPORT.PL.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> branchComparisonExport(
            @RequestParam Long companyId,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        BranchComparisonDto dto = planning.branchComparison(companyId, fromDate, toDate);
        return download(exporter.export(flattener.flatten(dto), format));
    }

    // -------------------------------------------------------------------------
    // Cash forecast
    // -------------------------------------------------------------------------

    @GetMapping("/cash-forecast")
    @PreAuthorize("@perm.has('REPORT.CASHFLOW.VIEW')")
    public CashForecastDto cashForecast(
            @RequestParam Long companyId,
            @RequestParam(required = false) Integer weeks,
            @RequestParam(required = false) String branchUid) {
        return planning.cashForecast(companyId, weeks, branchUid);
    }

    @GetMapping("/cash-forecast/export")
    @PreAuthorize("@perm.has('REPORT.CASHFLOW.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> cashForecastExport(
            @RequestParam Long companyId,
            @RequestParam(required = false) Integer weeks,
            @RequestParam(required = false) String branchUid,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        CashForecastDto dto = planning.cashForecast(companyId, weeks, branchUid);
        return download(exporter.export(flattener.flatten(dto), format));
    }

    // -------------------------------------------------------------------------
    // Management-accounts pack — export only
    // -------------------------------------------------------------------------

    @GetMapping("/management-pack/export")
    @PreAuthorize("@perm.has('REPORT.PL.VIEW') and @perm.has('REPORT.BS.VIEW') and @perm.has('REPORT.EXPORT')")
    public ResponseEntity<byte[]> managementPackExport(
            @RequestParam Long companyId,
            @RequestParam int year,
            @RequestParam int month,
            @RequestParam(required = false) String branchUid,
            @RequestParam(defaultValue = "PDF") ExportFormat format) {
        ManagementPackDto dto = planning.managementPack(companyId, year, month, branchUid);
        return download(exporter.exportAll("Management accounts " + dto.monthLabel(),
                flattener.flatten(dto), format));
    }

    // -------------------------------------------------------------------------

    private static ResponseEntity<byte[]> download(ExportResult result) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(result.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + result.filename() + "\"")
                .body(result.content());
    }
}
