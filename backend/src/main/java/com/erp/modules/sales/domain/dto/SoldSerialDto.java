package com.erp.modules.sales.domain.dto;

import java.time.LocalDate;

/**
 * A unit on a sale or delivery line and the warranty given on it (ADR-0078).
 *
 * @param warrantyMonths months given at the sale; null = no warranty
 * @param warrantyUntil  last day covered; null while the sale is a draft, or without warranty
 * @param returned       the unit came back (return or void), so it is no longer on this sale
 */
public record SoldSerialDto(String serialNumber, Integer warrantyMonths, LocalDate warrantyUntil,
                            boolean returned) {
}
