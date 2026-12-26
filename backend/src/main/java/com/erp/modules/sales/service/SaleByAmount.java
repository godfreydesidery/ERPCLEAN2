package com.erp.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * "Sugar for 500 shillings" (#487): turns the money a customer wants to spend into a quantity.
 *
 * <p>The amount is what the customer pays, VAT included. A VAT-inclusive price divides into it
 * directly; a VAT-exclusive price is grossed up first. The quantity is kept to the 6 decimals the
 * line column holds. On a VAT-exclusive price list the line total can still differ from the amount
 * by one minor unit, because net and VAT are rounded separately (847 + 152 = 999, 848 + 153 = 1001);
 * the till shows that total before payment.
 */
final class SaleByAmount {

    /** Decimals of {@code sales_invoice_lines.quantity}. */
    private static final int QUANTITY_SCALE = 6;

    private SaleByAmount() {
    }

    static BigDecimal quantityFor(String productName, BigDecimal amount, BigDecimal unitPrice,
                                  boolean vatInclusive, BigDecimal vatRate) {
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Enter an amount greater than zero.");
        }
        if (unitPrice == null || unitPrice.signum() <= 0) {
            throw new IllegalStateException(
                    productName + " has no selling price, so it cannot be sold by amount.");
        }
        BigDecimal grossPrice = vatInclusive || vatRate == null
                ? unitPrice : unitPrice.multiply(BigDecimal.ONE.add(vatRate));
        BigDecimal quantity = amount.divide(grossPrice, QUANTITY_SCALE, RoundingMode.HALF_UP);
        if (quantity.signum() <= 0) {
            throw new IllegalStateException(
                    productName + ": that amount is too small to sell.");
        }
        return quantity;
    }
}
