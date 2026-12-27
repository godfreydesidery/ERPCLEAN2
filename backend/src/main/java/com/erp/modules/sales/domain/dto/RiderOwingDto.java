package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/**
 * What a rider still has to hand in (ADR-0085 C-4): unpaid orders sent out with them.
 *
 * @param orders   every unpaid order, priced or not
 * @param amount   what the priced ones come to; null when none of them could be priced
 * @param unpriced how many of {@code orders} could not be priced and are missing from {@code amount}
 */
public record RiderOwingDto(String riderUid, String riderName, long orders, BigDecimal amount,
                            long unpriced) {}
