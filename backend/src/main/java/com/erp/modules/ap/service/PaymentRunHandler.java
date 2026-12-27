package com.erp.modules.ap.service;

import com.erp.modules.ap.domain.dto.PaymentRunRequest;
import com.erp.modules.approvals.domain.dto.PendingOperationDraft;
import com.erp.modules.approvals.domain.enums.PendingOperationType;
import com.erp.modules.approvals.service.PendingOperationHandler;
import org.springframework.stereotype.Component;

@Component
class PaymentRunHandler implements PendingOperationHandler<PaymentRunRequest> {

    private final ApPaymentService service;

    PaymentRunHandler(ApPaymentService service) {
        this.service = service;
    }

    @Override
    public PendingOperationType type() {
        return PendingOperationType.PAYMENT_RUN;
    }

    @Override
    public String permission() {
        return "AP.PAYMENT.RUN";
    }

    @Override
    public Class<PaymentRunRequest> requestType() {
        return PaymentRunRequest.class;
    }

    @Override
    public PendingOperationDraft<PaymentRunRequest> validate(PaymentRunRequest request) {
        return service.previewRun(request);
    }

    @Override
    public String post(PaymentRunRequest request, Long branchId) {
        return service.paymentRunApproved(request, branchId).uid();
    }
}
