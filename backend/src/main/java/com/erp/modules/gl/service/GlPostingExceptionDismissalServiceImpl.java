package com.erp.modules.gl.service;

import com.erp.modules.gl.domain.enums.JournalSourceType;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditLog;
import com.erp.platform.audit.AuditOpenItemsQuery;
import com.erp.platform.audit.AuditService;
import com.erp.platform.security.RequestContext;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** See {@link GlPostingExceptionDismissalService}. Runs in the caller's transaction. */
@Service
@Transactional
public class GlPostingExceptionDismissalServiceImpl implements GlPostingExceptionDismissalService {

    private final AuditOpenItemsQuery openItems;
    private final AuditService audit;

    public GlPostingExceptionDismissalServiceImpl(AuditOpenItemsQuery openItems,
                                                  AuditService audit) {
        this.openItems = openItems;
        this.audit = audit;
    }

    @Override
    public int dismissOpenBySource(Long companyId, JournalSourceType sourceType, String sourceRef,
                                   String note) {
        if (companyId == null || sourceType == null || sourceRef == null || sourceRef.isBlank()) {
            return 0;
        }
        List<AuditLog> open = openItems.findOpenItemsBySource(companyId,
                GlPostingExceptionServiceImpl.TARGET, AuditActions.GL_POSTING_FAILED,
                AuditActions.GL_POSTING_RESOLVED, sourceType.name(), sourceRef);
        int closed = 0;
        for (AuditLog failed : open) {
            if (close(companyId, failed, note)) {
                closed++;
            }
        }
        return closed;
    }

    @Override
    public boolean dismissOne(Long companyId, String exceptionUid, String note) {
        return openItems.findByTargets(companyId, GlPostingExceptionServiceImpl.TARGET,
                        AuditActions.GL_POSTING_FAILED, List.of(exceptionUid)).stream()
                .findFirst().map(failed -> close(companyId, failed, note)).orElse(false);
    }

    private boolean close(Long companyId, AuditLog failed, String note) {
        RequestContext.Principal caller = RequestContext.get();
        // Serialise with a concurrent re-post of the same exception, then re-check it is open.
        openItems.lockItem(GlPostingExceptionServiceImpl.TARGET, failed.getTargetUid());
        if (!openItems.findByTargets(companyId, GlPostingExceptionServiceImpl.TARGET,
                AuditActions.GL_POSTING_RESOLVED, List.of(failed.getTargetUid())).isEmpty()) {
            return false;
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("outcome", NOT_NEEDED);
        detail.put("note", note);
        detail.put("journalEntryUid", null);
        detail.put("batchNumber", null);
        detail.put("postingDate", null);
        detail.put("resolvedBy", caller != null ? caller.username() : null);
        audit.recordInScope(
                AuditEvent.of(AuditActions.GL_POSTING_RESOLVED,
                                GlPostingExceptionServiceImpl.TARGET, null, failed.getTargetUid())
                        .detail(detail),
                companyId, failed.getBranchId());
        return true;
    }
}
