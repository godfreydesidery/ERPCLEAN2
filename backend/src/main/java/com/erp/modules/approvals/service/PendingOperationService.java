package com.erp.modules.approvals.service;

import com.erp.modules.approvals.domain.dto.PendingOperationDto;
import com.erp.modules.approvals.domain.dto.SubmitPendingOperationRequest;
import com.erp.modules.approvals.domain.enums.PendingOperationStatus;
import com.erp.modules.approvals.domain.enums.PendingOperationType;
import java.math.BigDecimal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Payments and journals that wait for a second person (ADR-0084 B-1). Every call also needs the
 * permission of the document's normal endpoint.
 */
public interface PendingOperationService {

    boolean isRequired(PendingOperationType type, BigDecimal amount, String branchUid);

    PendingOperationDto submit(SubmitPendingOperationRequest request);

    Page<PendingOperationDto> list(Long companyId, PendingOperationStatus status,
                                   PendingOperationType type, Pageable pageable);

    PendingOperationDto getByUid(String uid);

    /** Posts an approved one. Posting it again returns the first result. */
    PendingOperationDto post(String uid);

    /** Withdrawn by the person who entered it, with its approval request. */
    PendingOperationDto cancel(String uid);
}
