package com.erp.modules.approvals.domain.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * What a document module makes of a request it has checked but not posted.
 *
 * @param branchId         the branch the document belongs to; null = the session branch
 * @param policyBranchIds  every branch whose policy applies; one match is enough to need approval
 * @param amount           in the company currency, because policies are
 * @param request          what will be posted; may be narrower than what was sent (a payment run is
 *                         fixed to the bills it selected)
 */
public record PendingOperationDraft<T>(
        Long companyId,
        Long branchId,
        List<Long> policyBranchIds,
        String summary,
        BigDecimal amount,
        String currency,
        T request
) {}
