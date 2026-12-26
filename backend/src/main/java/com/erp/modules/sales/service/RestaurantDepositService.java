package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.KeepDepositRequest;
import com.erp.modules.sales.domain.dto.RefundDepositRequest;
import com.erp.modules.sales.domain.dto.RestaurantReservationDto;
import com.erp.modules.sales.domain.dto.TakeDepositRequest;

/**
 * Deposits held against table bookings (ADR-0085 C-2). Every method answers the booking as it stands
 * now, and a second call under the same key changes nothing. The key is the {@code Idempotency-Key}
 * header, or else the one in the body.
 */
public interface RestaurantDepositService {

    RestaurantReservationDto take(String reservationUid, String headerKey, TakeDepositRequest request);

    /** Gives money back in cash; needs {@code RESTAURANT.ORDER.VOID} or a manager's approval. */
    RestaurantReservationDto refund(String reservationUid, String headerKey,
                                    RefundDepositRequest request);

    /** Keeps all that is held after a no-show; the same authority as a refund. */
    RestaurantReservationDto keep(String reservationUid, String headerKey, KeepDepositRequest request);
}
