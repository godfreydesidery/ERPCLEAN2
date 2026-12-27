package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantReservationDto;
import com.erp.modules.sales.domain.dto.RestaurantReservationRequest;
import com.erp.modules.sales.domain.dto.SeatReservationRequest;
import com.erp.modules.sales.domain.enums.RestaurantReservationStatus;
import java.time.LocalDate;
import java.util.List;

/** Table bookings (ADR-0085 C-1). */
public interface RestaurantReservationService {

    /** The branch's bookings for these days: {@code from} absent = today, {@code to} = that day. */
    List<RestaurantReservationDto> list(String branchUid, LocalDate from, LocalDate to,
                                        List<RestaurantReservationStatus> statuses);

    RestaurantReservationDto get(String uid);

    RestaurantReservationDto create(RestaurantReservationRequest request);

    RestaurantReservationDto update(String uid, RestaurantReservationRequest request);

    /** Opens the guests' DINE_IN order and returns it. */
    RestaurantOrderDto seat(String uid, SeatReservationRequest request);

    RestaurantReservationDto cancel(String uid, String reason);

    RestaurantReservationDto noShow(String uid);
}
