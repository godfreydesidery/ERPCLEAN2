package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.entity.PosOfflineReview;
import com.erp.modules.sales.domain.entity.RestaurantOrder;
import com.erp.modules.sales.domain.enums.OfflineReviewKind;
import com.erp.modules.sales.domain.enums.OfflineReviewStatus;
import com.erp.modules.sales.repository.PosOfflineReviewRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Which orders were paid without internet by a sale still waiting for a manager (ADR-0085 D-7).
 * Taking their money again, or cancelling them, would be wrong until the sale is posted or
 * dismissed. Read from the held sales themselves, so there is no second record to keep in step.
 */
@Component
class RestaurantHeldPayments {

    static final String WAITING = "Payment for this order is waiting for a manager.";

    private final PosOfflineReviewRepository reviews;
    private final ObjectMapper json;

    RestaurantHeldPayments(PosOfflineReviewRepository reviews, ObjectMapper json) {
        this.reviews = reviews;
        this.json = json;
    }

    /** The ids of those live orders of one company whose payment is held. */
    Set<Long> heldAmong(List<RestaurantOrder> orders) {
        Set<Long> held = new HashSet<>();
        var live = orders.stream().filter(o -> o.getStatus().isLive()).toList();
        live.stream().map(RestaurantOrder::getBranchId).distinct().forEach(branchId -> {
            var rows = reviews.findByCompanyIdAndBranchIdAndKindAndStatus(
                    live.get(0).getCompanyId(), branchId, OfflineReviewKind.HELD,
                    OfflineReviewStatus.OPEN);
            for (PosOfflineReview row : rows) {
                JsonNode r = restaurantOf(row.getHeldRequest());
                String orderUid = r.path("orderUid").asText("");
                String key = r.path("clientKey").asText("");
                live.stream()
                        .filter(o -> o.getBranchId().equals(branchId))
                        .filter(o -> o.getUid().equals(orderUid)
                                || o.getOfflineClientKey() != null
                                && RestaurantOfflineOrders.baseKey(o.getOfflineClientKey()).equals(key))
                        .forEach(o -> held.add(o.getId()));
            }
        });
        return held;
    }

    private JsonNode restaurantOf(String heldRequest) {
        try {
            return json.readTree(heldRequest).path("restaurant");
        } catch (JsonProcessingException ex) {
            return json.missingNode();
        }
    }
}
