package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.entity.PrepStation;
import com.erp.modules.sales.domain.entity.PrepStationCategory;
import com.erp.modules.sales.repository.PrepStationCategoryRepository;
import com.erp.modules.sales.repository.PrepStationRepository;
import com.erp.platform.common.domain.MasterStatus;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Category to station for one branch, with the catch-all; null station = no stations at all. */
record RestaurantStationRouter(Map<String, Long> byCategory, Long fallback) {

    Long stationFor(String category) {
        String key = PrepStationCategory.key(category);
        Long routed = key == null ? null : byCategory.get(key);
        return routed != null ? routed : fallback;
    }

    static RestaurantStationRouter load(PrepStationRepository stations,
                                        PrepStationCategoryRepository routes,
                                        Long companyId, Long branchId) {
        var active = stations.findByCompanyIdAndBranchIdAndStatus(companyId, branchId,
                MasterStatus.ACTIVE);
        Set<Long> activeIds = active.stream().map(PrepStation::getId).collect(Collectors.toSet());
        Map<String, Long> byCategory = new HashMap<>();
        for (var r : routes.findByCompanyIdAndBranchIdOrderByCategoryAsc(companyId, branchId)) {
            if (activeIds.contains(r.getPrepStationId())) {
                byCategory.put(PrepStationCategory.key(r.getCategory()), r.getPrepStationId());
            }
        }
        // The default station; if none is marked (e.g. it was deactivated), the first active one,
        // so an unrouted item is never silently left without a slip.
        Long fallback = active.stream().filter(PrepStation::isDefaultStation)
                .map(PrepStation::getId).findFirst()
                .orElseGet(() -> active.stream()
                        .min(Comparator.comparing(PrepStation::getName, String.CASE_INSENSITIVE_ORDER))
                        .map(PrepStation::getId).orElse(null));
        return new RestaurantStationRouter(byCategory, fallback);
    }
}
