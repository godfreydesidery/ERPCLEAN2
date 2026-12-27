package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.RestaurantDeliveryRequest;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.enums.RestaurantDeliveryStatus;
import java.time.LocalDate;
import java.util.List;

/** Delivery orders on their way (ADR-0085 C-4). Every call answers with the order. */
public interface RestaurantDeliveryService {

    /**
     * Delivery orders by the day they were opened. With no dates: every one still unpaid, whatever
     * its day, and today's.
     */
    List<RestaurantOrderDto> list(String branchUid, List<RestaurantDeliveryStatus> statuses,
                                  String riderUid, LocalDate from, LocalDate to);

    RestaurantOrderDto change(String orderUid, RestaurantDeliveryRequest request);

    RestaurantOrderDto sendOut(String orderUid, String riderUid);

    RestaurantOrderDto delivered(String orderUid);

    RestaurantOrderDto returned(String orderUid, String reason);
}
