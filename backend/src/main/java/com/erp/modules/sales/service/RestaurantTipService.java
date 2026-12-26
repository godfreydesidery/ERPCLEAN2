package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.AddRestaurantTipRequest;
import com.erp.modules.sales.domain.dto.RestaurantTipDto;
import com.erp.modules.sales.domain.dto.RestaurantTipRequest;
import com.erp.modules.sales.domain.dto.VoidRestaurantTipRequest;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.domain.entity.RestaurantOrder;
import java.util.List;

/**
 * Tips for waiters (ADR-0085 A-5). A tip is money the business holds for the waiter: it never
 * touches the sale, its VAT or revenue. Paying tips out is a till payout, see
 * {@link PosSessionService#payTips}.
 */
public interface RestaurantTipService {

    /**
     * Books the tips given with a payment, in the payment's own transaction. The caller holds the
     * order's lock and has checked that the shift is of the order's branch.
     */
    void recordWithPayment(RestaurantOrder order, PosSession session, List<RestaurantTipRequest> tips);

    /** Adds one tip while the shift is open. A repeated {@code idempotencyKey} answers the first. */
    RestaurantTipDto add(String orderUid, String idempotencyKey, AddRestaurantTipRequest request);

    List<RestaurantTipDto> list(String orderUid);

    /** Needs {@code RESTAURANT.ORDER.VOID}, held or approved by a manager. */
    RestaurantTipDto cancel(String tipUid, VoidRestaurantTipRequest request);
}
