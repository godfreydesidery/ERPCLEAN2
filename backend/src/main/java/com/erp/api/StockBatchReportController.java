package com.erp.api;

import com.erp.modules.stock.domain.dto.BatchReportRowDto;
import com.erp.modules.stock.domain.dto.BatchReportSummaryDto;
import com.erp.modules.stock.domain.dto.LotTraceDto;
import com.erp.modules.stock.service.BatchReportQuery;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Batch report and lot trace (ADR-0083). */
@RestController
@RequestMapping("/api/v1/stock-batches")
public class StockBatchReportController {

    private final BatchReportQuery query;

    public StockBatchReportController(BatchReportQuery query) {
        this.query = query;
    }

    @GetMapping("/report")
    @PreAuthorize("@perm.has('INVENTORY.EXPIRY.VIEW')")
    public ApiResponse<List<BatchReportRowDto>> report(
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) String productUid,
            @RequestParam(required = false, defaultValue = "ALL") String status,
            Pageable pageable) {
        Page<BatchReportRowDto> page = query.report(branchUid, productUid, status, pageable);
        return ApiResponse.ok(page.getContent(), PageMeta.from(page));
    }

    @GetMapping("/report/summary")
    @PreAuthorize("@perm.has('INVENTORY.EXPIRY.VIEW')")
    public BatchReportSummaryDto summary(
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) String productUid) {
        return query.summary(branchUid, productUid);
    }

    @GetMapping("/trace")
    @PreAuthorize("@perm.has('INVENTORY.BATCH.VIEW')")
    public LotTraceDto trace(@RequestParam String productUid, @RequestParam String lotNumber) {
        return query.trace(productUid, lotNumber);
    }
}
