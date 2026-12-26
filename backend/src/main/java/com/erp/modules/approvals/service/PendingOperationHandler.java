package com.erp.modules.approvals.service;

import com.erp.modules.approvals.domain.dto.PendingOperationDraft;
import com.erp.modules.approvals.domain.enums.PendingOperationType;

/**
 * How one kind of document takes part in "post only after approval" (ADR-0084 B-1). The module that
 * owns the document supplies the bean, so approvals never imports it.
 *
 * @param <T> the body of the document's normal endpoint
 */
public interface PendingOperationHandler<T> {

    PendingOperationType type();

    /** The permission the normal endpoint asks for. */
    String permission();

    Class<T> requestType();

    /** Checks the request as the normal endpoint would and posts nothing. */
    PendingOperationDraft<T> validate(T request);

    /**
     * Posts an approved request through the normal service, which checks everything again.
     *
     * @return uid of the payment or journal
     */
    String post(T request, Long branchId);
}
