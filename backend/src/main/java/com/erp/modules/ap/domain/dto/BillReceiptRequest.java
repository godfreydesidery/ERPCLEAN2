package com.erp.modules.ap.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Enter the supplier's bill for everything on one goods receipt (ADR-0093).
 *
 * @param supplierInvoiceNo the number on the supplier's paper; blank uses the receipt's own number,
 *                          for a supplier who gives none
 * @param vatAmount         VAT on the supplier's tax invoice, on top of the cost; null or zero for none
 */
public record BillReceiptRequest(
        @NotBlank String goodsReceiptUid,
        @Size(max = 60) String supplierInvoiceNo,
        @NotNull LocalDate billDate,
        @PositiveOrZero BigDecimal vatAmount
) {}
