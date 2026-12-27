package com.erp.modules.ap.service;

import com.erp.modules.ap.domain.dto.PaySingleBillRequest;
import com.erp.modules.approvals.domain.dto.PendingOperationDraft;
import com.erp.modules.approvals.domain.enums.PendingOperationType;
import com.erp.modules.approvals.service.PendingOperationHandler;
import org.springframework.stereotype.Component;

@Component
class SupplierPaymentHandler implements PendingOperationHandler<PaySingleBillRequest> {

    private final ApPaymentService service;

    SupplierPaymentHandler(ApPaymentService service) {
        this.service = service;
    }

    @Override
    public PendingOperationType type() {
        return PendingOperationType.SUPPLIER_PAYMENT;
    }

    @Override
    public String permission() {
        return "AP.PAYMENT.RUN";
    }

    @Override
    public Class<PaySingleBillRequest> requestType() {
        return PaySingleBillRequest.class;
    }

    @Override
    public PendingOperationDraft<PaySingleBillRequest> validate(PaySingleBillRequest request) {
        return service.previewSingle(request);
    }

    @Override
    public String post(PaySingleBillRequest request, Long branchId) {
        return service.paySingleApproved(request, branchId).uid();
    }
}
