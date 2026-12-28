package com.erp.modules.notifications.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** Messages per day; null goes back to the default. */
public record DailyLimitRequest(@Min(1) @Max(1_000_000) Integer dailyLimit) {
}
