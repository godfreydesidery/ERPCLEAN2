package com.erp.modules.ap.service;

import com.erp.modules.ap.domain.dto.ApPaymentDto;
import com.erp.modules.ap.domain.dto.PaySingleBillRequest;
import com.erp.modules.ap.domain.dto.PaymentRunRequest;
import com.erp.modules.approvals.domain.dto.PendingOperationDraft;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ApPaymentService {

    /** Pay a single bill (fully or partly). Posts DR AP / CR Cash synchronously. AP.PAYMENT.RUN.
     *  Refused when the company's approval policy covers it (ADR-0084 B-1); so is a payment run. */
    ApPaymentDto paySingle(PaySingleBillRequest req);

    /** Run a payment run: select due bills, pay them all. Posts one GL entry. AP.PAYMENT.RUN. */
    ApPaymentDto paymentRun(PaymentRunRequest req);

    /**
     * The two above once approved (ADR-0084 B-1): the same checks and posting without the approval
     * gate. Only for the {@code PendingOperationHandler} beans - never call them from a controller.
     *
     * @param branchId the branch the payment was entered in, whoever presses Post
     */
    ApPaymentDto paySingleApproved(PaySingleBillRequest req, Long branchId);

    ApPaymentDto paymentRunApproved(PaymentRunRequest req, Long branchId);

    /** Checks the request and says what it comes to, without posting. */
    PendingOperationDraft<PaySingleBillRequest> previewSingle(PaySingleBillRequest req);

    /** The same for a run; the request returned names the exact bills and amounts. */
    PendingOperationDraft<PaymentRunRequest> previewRun(PaymentRunRequest req);

    ApPaymentDto getByUid(String uid);

    Page<ApPaymentDto> listByCompany(Long companyId, Pageable pageable);

    Page<ApPaymentDto> listBySupplier(Long companyId, Long supplierId, Pageable pageable);
}
