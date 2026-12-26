package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.NotNull;

/** Make, or stop making, a till the branch's restaurant main till (ADR-0085 D-1). */
public record RestaurantOfflineMainRequest(@NotNull Boolean main) {}
