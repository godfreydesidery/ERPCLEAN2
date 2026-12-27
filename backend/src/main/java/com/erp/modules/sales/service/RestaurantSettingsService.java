package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.RestaurantSettingsDto;
import com.erp.modules.sales.domain.dto.UpdateRestaurantSettingsRequest;

/** A branch's service charge and delivery fee (ADR-0085 A-2). */
public interface RestaurantSettingsService {

    /** @param branchUid null for the caller's active branch */
    RestaurantSettingsDto get(String branchUid);

    RestaurantSettingsDto update(String branchUid, UpdateRestaurantSettingsRequest request);
}
