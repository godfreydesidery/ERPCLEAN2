package com.erp.modules.sales.domain.dto;

import com.erp.platform.common.domain.MasterStatus;

/** Someone who carries a branch's deliveries (ADR-0085 C-3). */
public record RestaurantRiderDto(String uid, String name, String phone, MasterStatus status) {}
