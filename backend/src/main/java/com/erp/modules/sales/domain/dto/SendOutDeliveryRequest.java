package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.Size;

/** Sends a delivery out (ADR-0085 C-4); no rider = the one already chosen. */
public record SendOutDeliveryRequest(@Size(max = 26) String riderUid) {}
