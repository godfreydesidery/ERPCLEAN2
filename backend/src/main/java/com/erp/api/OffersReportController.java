package com.erp.api;

import com.erp.modules.sales.domain.dto.OffersReportDto;
import com.erp.modules.sales.service.OffersReportQuery;
import com.erp.platform.security.PermissionChecks;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Offers report (ADR-0086). Cost and margin only for callers who may see cost. */
@RestController
@RequestMapping("/api/v1/reports/offers")
public class OffersReportController {

    private final OffersReportQuery query;
    private final PermissionChecks perm;

    public OffersReportController(OffersReportQuery query, PermissionChecks perm) {
        this.query = query;
        this.perm = perm;
    }

    @GetMapping
    @PreAuthorize("@perm.has('SALES.INVOICE.VIEW')")
    public OffersReportDto offers(
            @RequestParam Long companyId,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String branchUid) {
        return query.report(companyId, fromDate, toDate, branchUid,
                perm.has(SalesReportController.COST_PERMISSION));
    }
}
