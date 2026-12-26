package com.erp.modules.approvals.service;

import com.erp.modules.approvals.domain.enums.PendingOperationType;
import com.erp.platform.common.api.ConflictException;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Does a payment or journal have to wait for a second person? Only when the company has an active
 * policy for that document type whose range holds the amount (ADR-0084, owner ruling 6).
 */
@Component
public class ApprovalRequirement {

    private final ApprovalPolicyMatcher matcher;

    public ApprovalRequirement(ApprovalPolicyMatcher matcher) {
        this.matcher = matcher;
    }

    public boolean isRequired(PendingOperationType type, Long companyId, BigDecimal amount,
                              Collection<Long> branchIds) {
        return matcher.match(companyId, type.policyType(), amount, null).isPresent()
                || policyBranch(type, companyId, amount, branchIds).isPresent();
    }

    /** The first of the branches a policy applies to. */
    Optional<Long> policyBranch(PendingOperationType type, Long companyId, BigDecimal amount,
                                Collection<Long> branchIds) {
        return branchIds.stream().filter(Objects::nonNull).distinct()
                .filter(b -> matcher.match(companyId, type.policyType(), amount, b).isPresent())
                .findFirst();
    }

    /** The gate on a direct post by a user. */
    public void assertNotRequired(PendingOperationType type, Long companyId, BigDecimal amount,
                                  Collection<Long> branchIds) {
        if (isRequired(type, companyId, amount, branchIds)) {
            throw new ConflictException(switch (type) {
                case SUPPLIER_PAYMENT -> "This payment needs approval. Send it for approval instead.";
                case PAYMENT_RUN -> "This payment run needs approval. Send it for approval instead.";
                case MANUAL_JOURNAL -> "This journal needs approval. Send it for approval instead.";
            });
        }
    }
}
