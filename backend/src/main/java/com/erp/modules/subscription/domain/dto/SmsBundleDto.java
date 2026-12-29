package com.erp.modules.subscription.domain.dto;

import java.math.BigDecimal;

/** An SMS bundle on sale (ADR-0090). The price is before VAT. */
public record SmsBundleDto(String uid, String name, int messages, BigDecimal price,
                           String currencyCode, boolean active) {
}
