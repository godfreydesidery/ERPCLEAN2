package com.erp.api;

import com.erp.modules.stock.domain.dto.StockWriteOffDto;
import com.erp.modules.stock.domain.dto.StockWriteOffRequest;
import com.erp.modules.stock.domain.dto.WriteOffClaimRequest;
import com.erp.modules.stock.domain.dto.WriteOffDecisionRequest;
import com.erp.modules.stock.domain.dto.WriteOffSummaryRowDto;
import com.erp.modules.stock.domain.enums.WriteOffReason;
import com.erp.modules.stock.domain.enums.WriteOffStatus;
import com.erp.modules.stock.service.StockWriteOffReadQuery;
import com.erp.modules.stock.service.StockWriteOffService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Stock write-offs (ADR-0083 D-6). */
@RestController
@RequestMapping("/api/v1/stock-write-offs")
public class StockWriteOffController {

    private final StockWriteOffService service;
    private final StockWriteOffReadQuery read;

    public StockWriteOffController(StockWriteOffService service, StockWriteOffReadQuery read) {
        this.service = service;
        this.read = read;
    }

    // Without INVENTORY.EXPIRY.VIEW the query answers only with the caller's own documents.
    @GetMapping
    @PreAuthorize("@perm.has('INVENTORY.EXPIRY.VIEW') or @perm.has('STOCK.WRITEOFF.CREATE')")
    public ApiResponse<List<StockWriteOffDto>> list(
            @RequestParam(required = false) WriteOffStatus status,
            @RequestParam(required = false) WriteOffReason reason,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "false") boolean mine,
            Pageable pageable) {
        Page<StockWriteOffDto> page = read.list(status, reason, from, to, mine, pageable);
        return ApiResponse.ok(page.getContent(), PageMeta.from(page));
    }

    @GetMapping("/summary")
    @PreAuthorize("@perm.has('INVENTORY.EXPIRY.VIEW')")
    public List<WriteOffSummaryRowDto> summary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return read.summary(from, to);
    }

    @GetMapping("/uid/{uid}")
    @PreAuthorize("@perm.has('INVENTORY.EXPIRY.VIEW') or @perm.has('STOCK.WRITEOFF.CREATE')")
    public StockWriteOffDto get(@PathVariable String uid) {
        return read.getByUid(uid);
    }

    // The writes are guarded here for the active branch, and again in the service for the
    // document's branch.

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.has('STOCK.WRITEOFF.CREATE')")
    public StockWriteOffDto create(@Valid @RequestBody StockWriteOffRequest request) {
        return service.create(request);
    }

    @PutMapping("/uid/{uid}")
    @PreAuthorize("@perm.has('STOCK.WRITEOFF.CREATE')")
    public StockWriteOffDto update(@PathVariable String uid,
                                   @Valid @RequestBody StockWriteOffRequest request) {
        return service.update(uid, request);
    }

    @PostMapping("/uid/{uid}/submit")
    @PreAuthorize("@perm.has('STOCK.WRITEOFF.CREATE')")
    public StockWriteOffDto submit(@PathVariable String uid) {
        return service.submit(uid);
    }

    @PostMapping("/uid/{uid}/cancel")
    @PreAuthorize("@perm.has('STOCK.WRITEOFF.CREATE')")
    public StockWriteOffDto cancel(@PathVariable String uid) {
        return service.cancel(uid);
    }

    @PostMapping("/uid/{uid}/approve")
    @PreAuthorize("@perm.has('STOCK.WRITEOFF.APPROVE')")
    public StockWriteOffDto approve(@PathVariable String uid,
            @Valid @RequestBody(required = false) WriteOffDecisionRequest request) {
        return service.approve(uid, request == null ? null : request.note());
    }

    @PostMapping("/uid/{uid}/reject")
    @PreAuthorize("@perm.has('STOCK.WRITEOFF.APPROVE')")
    public StockWriteOffDto reject(@PathVariable String uid,
            @Valid @RequestBody(required = false) WriteOffDecisionRequest request) {
        return service.reject(uid, request == null ? null : request.note());
    }

    @PutMapping("/uid/{uid}/claim")
    @PreAuthorize("@perm.has('STOCK.WRITEOFF.CREATE')")
    public StockWriteOffDto claim(@PathVariable String uid,
                                  @Valid @RequestBody WriteOffClaimRequest request) {
        return service.claim(uid, request);
    }
}
