package com.erp.api;

import com.erp.modules.approvals.domain.dto.ApprovalRequiredDto;
import com.erp.modules.approvals.domain.dto.PendingOperationDto;
import com.erp.modules.approvals.domain.dto.SubmitPendingOperationRequest;
import com.erp.modules.approvals.domain.enums.PendingOperationStatus;
import com.erp.modules.approvals.domain.enums.PendingOperationType;
import com.erp.modules.approvals.service.PendingOperationService;
import com.erp.platform.common.api.ApiResponse;
import com.erp.platform.common.api.PageMeta;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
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
 * Supplier payments, payment runs and manual journals that wait for a second person (ADR-0084 B-1).
 * The gates here admit a holder of any of the documents' permissions; the service then asks for the
 * one that belongs to the document type.
 */
@RestController
@RequestMapping("/api/v1/pending-operations")
public class PendingOperationController {

    private static final String ANY = "@perm.has('AP.PAYMENT.RUN') or @perm.has('GL.POST')";
    private static final String ANY_SCOPED = "@perm.scoped(#uid,'pendingoperation','AP.PAYMENT.RUN')"
            + " or @perm.scoped(#uid,'pendingoperation','GL.POST')";

    private final PendingOperationService service;

    public PendingOperationController(PendingOperationService service) {
        this.service = service;
    }

    /** Must this be sent for approval instead of posted? {@code amount} is in the company currency. */
    @GetMapping("/required")
    @PreAuthorize(ANY)
    public ApprovalRequiredDto required(@RequestParam PendingOperationType documentType,
                                        @RequestParam BigDecimal amount,
                                        @RequestParam(required = false) String branchUid) {
        return new ApprovalRequiredDto(service.isRequired(documentType, amount, branchUid));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(ANY)
    public PendingOperationDto submit(@Valid @RequestBody SubmitPendingOperationRequest request) {
        return service.submit(request);
    }

    @GetMapping
    @PreAuthorize(ANY)
    public ApiResponse<List<PendingOperationDto>> list(
            @RequestParam Long companyId,
            @RequestParam(required = false) PendingOperationStatus status,
            @RequestParam(required = false) PendingOperationType documentType,
            @PageableDefault(sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<PendingOperationDto> page = service.list(companyId, status, documentType, pageable);
        return ApiResponse.ok(page.getContent(), PageMeta.from(page));
    }

    /** Also open to an approver, who has to see what they are asked to approve. */
    @GetMapping("/uid/{uid}")
    @PreAuthorize(ANY_SCOPED + " or @perm.scoped(#uid,'pendingoperation','APPROVALS.DECIDE')")
    public PendingOperationDto getByUid(@PathVariable String uid) {
        return service.getByUid(uid);
    }

    @PostMapping("/uid/{uid}/post")
    @PreAuthorize(ANY_SCOPED)
    public PendingOperationDto post(@PathVariable String uid) {
        return service.post(uid);
    }

    @PostMapping("/uid/{uid}/cancel")
    @PreAuthorize(ANY_SCOPED)
    public PendingOperationDto cancel(@PathVariable String uid) {
        return service.cancel(uid);
    }
}
