package com.erp.api;

import com.erp.modules.stock.domain.dto.KitchenBatchDto;
import com.erp.modules.stock.domain.dto.KitchenBatchPreviewDto;
import com.erp.modules.stock.domain.dto.KitchenBatchRequest;
import com.erp.modules.stock.domain.dto.ReverseKitchenBatchRequest;
import com.erp.modules.stock.service.KitchenBatchReadQuery;
import com.erp.modules.stock.service.KitchenBatchService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import jakarta.validation.Valid;
import java.math.BigDecimal;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Kitchen batches (ADR-0085 B-4). Guarded here for the active branch, and again in the service for
 * the batch's own branch.
 */
@RestController
@RequestMapping("/api/v1/kitchen/batches")
public class KitchenBatchController {

    private final KitchenBatchService service;
    private final KitchenBatchReadQuery read;

    public KitchenBatchController(KitchenBatchService service, KitchenBatchReadQuery read) {
        this.service = service;
        this.read = read;
    }

    @GetMapping
    @PreAuthorize("@perm.has('STOCK.WRITEOFF.CREATE')")
    public ApiResponse<List<KitchenBatchDto>> list(
            @RequestParam(required = false) String branchUid,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Pageable pageable) {
        Page<KitchenBatchDto> page = read.list(branchUid, from, to, pageable);
        return ApiResponse.ok(page.getContent(), PageMeta.from(page));
    }

    @GetMapping("/uid/{uid}")
    @PreAuthorize("@perm.has('STOCK.WRITEOFF.CREATE')")
    public KitchenBatchDto get(@PathVariable String uid) {
        return read.getByUid(uid);
    }

    @GetMapping("/preview")
    @PreAuthorize("@perm.has('STOCK.WRITEOFF.CREATE')")
    public KitchenBatchPreviewDto preview(@RequestParam String productUid,
                                          @RequestParam BigDecimal quantity,
                                          @RequestParam(required = false) String branchUid,
                                          @RequestParam(required = false) String locationUid) {
        return service.preview(productUid, quantity, branchUid, locationUid);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@perm.has('STOCK.WRITEOFF.CREATE')")
    public KitchenBatchDto create(@Valid @RequestBody KitchenBatchRequest request) {
        return service.create(request);
    }

    @PostMapping("/uid/{uid}/reverse")
    @PreAuthorize("@perm.has('STOCK.WRITEOFF.APPROVE')")
    public KitchenBatchDto reverse(@PathVariable String uid,
                                   @Valid @RequestBody ReverseKitchenBatchRequest request) {
        return service.reverse(uid, request.reason());
    }
}
