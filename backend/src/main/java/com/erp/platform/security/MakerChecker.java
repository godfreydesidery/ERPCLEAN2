package com.erp.platform.security;

import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import java.util.Map;
import java.util.Objects;

/**
 * A step that moves money or stock needs a second person: whoever prepared something may not also
 * approve it, pay it out or reverse it (payroll G-31; payments, receipts, counts and purchase orders
 * ADR-0084 B-2/B-3).
 *
 * <p>Built from columns that already exist ({@code created_by}, {@code updated_by},
 * {@code posted_by}, {@code employees.user_id}), so there is no schema and no new permission code.
 * The permission codes still decide WHO may approve; this only adds "and not the same person".
 *
 * <p>Root keeps its override (ADR-0004 D-9) so a one-person estate is not locked out, but every use
 * is written to the audit log as {@code ROOT.BYPASS} with the rule it stepped over.
 */
public final class MakerChecker {

    private MakerChecker() {
    }

    /** True when the signed-in user is the given (non-null) user. */
    public static boolean isMe(RequestContext.Principal p, Long userId) {
        return p != null && p.userId() != null && userId != null && Objects.equals(p.userId(), userId);
    }

    /**
     * Refuses the action when {@code sameUser} is true, unless the caller is root — then the
     * override is allowed and audited.
     *
     * @param message the friendly message shown to the user (no ids, no codes)
     * @param rule    a short rule name written to the audit detail when root overrides it
     */
    public static void requireSomeoneElse(RequestContext.Principal p, boolean sameUser, String message,
                                          AuditService audit, String targetType, Long targetId,
                                          String targetUid, String rule) {
        if (!sameUser) {
            return;
        }
        if (p != null && p.root()) {
            audit.record(AuditEvent.of(AuditActions.ROOT_BYPASS, targetType, targetId, targetUid)
                    .detail(Map.of("rule", rule)));
            return;
        }
        throw new ConflictException(message);
    }
}
