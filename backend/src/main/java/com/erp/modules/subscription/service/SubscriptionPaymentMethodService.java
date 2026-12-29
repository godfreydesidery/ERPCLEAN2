package com.erp.modules.subscription.service;

import com.erp.modules.subscription.domain.dto.PaymentMethodDto;
import com.erp.modules.subscription.domain.dto.SavePaymentMethodRequest;
import java.util.List;

/** The platform's bank and mobile money details, shown on every unpaid invoice (ADR-0089). */
public interface SubscriptionPaymentMethodService {

    /** Every method, switched off ones included. Platform operator only. */
    List<PaymentMethodDto> list();

    PaymentMethodDto create(SavePaymentMethodRequest request);

    PaymentMethodDto update(String uid, SavePaymentMethodRequest request);

    /** The methods tenants see now. */
    List<PaymentMethodDto> active();
}
