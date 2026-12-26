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

    /**
     * The tips of a sale taken without internet, in that sale's transaction (ADR-0085 D-5): dated
     * when paid. {@code intoClosedShift} is the manager's "Post sale" of a held one.
     */
    void recordWithOfflineSale(RestaurantOrder order, PosSession session,
                               java.util.List<com.erp.modules.sales.domain.dto.RestaurantTipRequest> tips,
                               java.time.Instant takenAt, boolean intoClosedShift);

    /** Adds one tip while the shift is open. A repeated {@code idempotencyKey} answers the first. */
    RestaurantTipDto add(String orderUid, String idempotencyKey, AddRestaurantTipRequest request);

    List<RestaurantTipDto> list(String orderUid);

    /** Needs {@code RESTAURANT.ORDER.VOID}, held or approved by a manager. */
    RestaurantTipDto cancel(String tipUid, VoidRestaurantTipRequest request);
}
