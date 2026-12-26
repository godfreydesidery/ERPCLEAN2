package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.RestaurantDeliveryDto;
import com.erp.modules.sales.domain.dto.RestaurantDeliveryRequest;
import com.erp.modules.sales.domain.entity.RestaurantDelivery;
import com.erp.modules.sales.domain.entity.RestaurantOrder;
import com.erp.modules.sales.domain.entity.RestaurantRider;
import com.erp.modules.sales.repository.RestaurantDeliveryRepository;
import com.erp.modules.sales.repository.RestaurantRiderRepository;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** The delivery details behind DELIVERY orders (ADR-0085 C-4), shared by the order services. */
@Component
class RestaurantDeliveryStore {

    private final RestaurantDeliveryRepository deliveries;
    private final RestaurantRiderRepository riders;

    RestaurantDeliveryStore(RestaurantDeliveryRepository deliveries,
                            RestaurantRiderRepository riders) {
        this.deliveries = deliveries;
        this.riders     = riders;
    }

    /** What a new delivery order must bring, checked before the order is saved. */
    static void assertComplete(String customerName, RestaurantDeliveryRequest req) {
        if (customerName == null || customerName.isBlank()) {
            throw new IllegalArgumentException("Enter the customer's name for a delivery.");
        }
        if (req == null || req.phone() == null || req.phone().isBlank()) {
            throw new IllegalArgumentException("Enter the customer's phone number for a delivery.");
        }
        if (req.address() == null || req.address().isBlank()) {
            throw new IllegalArgumentException("Enter the delivery address.");
        }
    }

    /** Records where a new order goes. */
    void attach(RestaurantOrder order, RestaurantDeliveryRequest req, Long actorId) {
        Long riderId = req.riderUid() == null || req.riderUid().isBlank() ? null
                : activeRider(order, req.riderUid()).getId();
        deliveries.save(new RestaurantDelivery(order, req.phone().trim(), req.address().trim(),
                req.feeAmount() == null ? BigDecimal.ZERO : req.feeAmount(), riderId, actorId));
    }

    RestaurantDelivery of(RestaurantOrder order) {
        return deliveries.findByCompanyIdAndRestaurantOrderId(order.getCompanyId(), order.getId())
                .orElseThrow(() -> new IllegalArgumentException("This order is not a delivery."));
    }

    RestaurantRider activeRider(RestaurantOrder order, String riderUid) {
        var rider = riders.findByCompanyIdAndUid(order.getCompanyId(), riderUid.trim())
                .orElseThrow(() -> NotFoundException.of("RestaurantRider", riderUid));
        if (!rider.getBranchId().equals(order.getBranchId())) {
            throw new IllegalArgumentException("That rider belongs to another branch.");
        }
        if (rider.getStatus() != MasterStatus.ACTIVE) {
            throw new IllegalArgumentException(rider.getName() + " is no longer an active rider.");
        }
        return rider;
    }

    /** By order id; an order that is not a delivery is absent. */
    Map<Long, RestaurantDeliveryDto> byOrder(Long companyId, Collection<Long> orderIds) {
        if (orderIds.isEmpty()) {
            return Map.of();
        }
        List<RestaurantDelivery> found =
                deliveries.findByCompanyIdAndRestaurantOrderIdIn(companyId, orderIds);
        var riderIds = found.stream().map(RestaurantDelivery::getRiderId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, RestaurantRider> riderById = riderIds.isEmpty() ? Map.of()
                : riders.findByCompanyIdAndIdIn(companyId, riderIds).stream()
                        .collect(Collectors.toMap(RestaurantRider::getId, Function.identity()));
        Map<Long, RestaurantDeliveryDto> out = new HashMap<>();
        for (RestaurantDelivery d : found) {
            RestaurantRider r = d.getRiderId() == null ? null : riderById.get(d.getRiderId());
            out.put(d.getRestaurantOrderId(), new RestaurantDeliveryDto(d.getPhone(),
                    d.getAddress(), d.getFeeAmount(), r == null ? null : r.getUid(),
                    r == null ? null : r.getName(), d.getStatus(), d.getSentOutAt(),
                    d.getDeliveredAt(), d.getReturnedAt(), d.getReturnReason()));
        }
        return out;
    }
}
