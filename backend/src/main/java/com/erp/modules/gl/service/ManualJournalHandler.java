package com.erp.modules.gl.service;

import com.erp.modules.gl.domain.dto.PostJournalRequest;
import com.erp.modules.approvals.domain.dto.PendingOperationDraft;
import com.erp.modules.approvals.domain.enums.PendingOperationType;
import com.erp.modules.approvals.service.PendingOperationHandler;
import org.springframework.stereotype.Component;

@Component
class ManualJournalHandler implements PendingOperationHandler<PostJournalRequest> {

    private final JournalService service;

    ManualJournalHandler(JournalService service) {
        this.service = service;
    }

    @Override
    public PendingOperationType type() {
        return PendingOperationType.MANUAL_JOURNAL;
    }

    @Override
    public String permission() {
        return "GL.POST";
    }

    @Override
    public Class<PostJournalRequest> requestType() {
        return PostJournalRequest.class;
    }

    @Override
    public PendingOperationDraft<PostJournalRequest> validate(PostJournalRequest request) {
        return service.previewManual(request);
    }

    @Override
    public String post(PostJournalRequest request, Long branchId) {
        return service.postManualApproved(request).uid();
    }
}
