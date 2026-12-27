package com.erp.modules.sales.service;

import com.erp.modules.products.domain.enums.PriceSource;
import com.erp.modules.sales.domain.dto.BillExtra;
import com.erp.modules.sales.domain.dto.RestaurantDeliveryDto;
import com.erp.modules.sales.domain.dto.RestaurantDeliveryRequest;
import com.erp.modules.sales.domain.entity.RestaurantDelivery;
import com.erp.modules.sales.domain.entity.RestaurantOrder;
import com.erp.modules.sales.domain.entity.RestaurantRider;
import com.erp.modules.sales.domain.entity.RestaurantSettings;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.modules.sales.repository.RestaurantDeliveryRepository;
import com.erp.modules.sales.repository.RestaurantRiderRepository;
import com.erp.modules.sales.repository.RestaurantSettingsRepository;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.money.CurrencyMinorUnits;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The delivery details behind DELIVERY orders (ADR-0085 C-4), shared by the order services. */
@Component
class RestaurantDeliveryStore {

    private static final String NO_FEE_ITEM = "Choose the service item the delivery fee is sold as"
            + " in the restaurant settings first.";

    private final RestaurantDeliveryRepository deliveries;
    private final RestaurantRiderRepository riders;
    private final RestaurantSettingsRepository settings;
    private final CurrencyMinorUnits minorUnits;
    private final JdbcTemplate jdbc;

    RestaurantDeliveryStore(RestaurantDeliveryRepository deliveries,
                            RestaurantRiderRepository riders,
                            RestaurantSettingsRepository settings, CurrencyMinorUnits minorUnits,
                            JdbcTemplate jdbc) {
        this.deliveries = deliveries;
        this.riders     = riders;
        this.settings   = settings;
        this.minorUnits = minorUnits;
        this.jdbc       = jdbc;
    }

    /**
     * The fee a delivery is given: what was typed, or the branch's usual one when nothing was.
     * Refused when no item is set up to sell it as, because it could then never be billed.
     */
    BigDecimal feeFor(RestaurantOrder order, BigDecimal typed) {
        var s = settings.findByCompanyIdAndBranchId(order.getCompanyId(), order.getBranchId())
                .orElse(null);
        BigDecimal fee = typed != null ? typed
                : s == null ? BigDecimal.ZERO : s.getDeliveryFeeAmount();
        if (fee.signum() == 0) {
            return BigDecimal.ZERO;
        }
        if (s == null || s.getDeliveryFeeProductId() == null) {
            throw new IllegalArgumentException(NO_FEE_ITEM);
        }
        if (typed != null && typed.stripTrailingZeros().scale()
                > minorUnits.of(baseCurrency(order.getCompanyId()))) {
            throw new IllegalArgumentException("The delivery fee has too many decimal places.");
        }
        return fee;
    }

    /** The fee as a line on this order's bill; empty when the order carries none. */
    Optional<BillExtra> feeLine(RestaurantOrder order, RestaurantSettings s, String currency) {
        if (order.getOrderType() != RestaurantOrderType.DELIVERY) {
            return Optional.empty();
        }
        BigDecimal fee = of(order).getFeeAmount();
        if (fee.signum() == 0) {
            return Optional.empty();
        }
        // The fee was agreed in the company's own currency; charging the same number in another
        // one would be a different price.
        String base = baseCurrency(order.getCompanyId());
        if (!base.equals(currency)) {
            throw new IllegalArgumentException(
                    "A delivery with a fee is charged in " + base + " only.");
        }
        if (s == null || s.getDeliveryFeeProductId() == null) {
            throw new IllegalArgumentException(NO_FEE_ITEM);
        }
        BigDecimal rounded = fee.setScale(minorUnits.of(currency), RoundingMode.HALF_UP);
        return rounded.signum() == 0 ? Optional.empty() : Optional.of(new BillExtra(
                PriceSource.DELIVERY_FEE, s.getDeliveryFeeProductId(), rounded));
    }

    private String baseCurrency(Long companyId) {
        return jdbc.queryForObject("SELECT base_currency FROM companies WHERE id = ?",
                String.class, companyId);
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
                feeFor(order, req.feeAmount()), riderId, actorId));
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
