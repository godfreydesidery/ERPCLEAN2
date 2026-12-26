package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/**
 * An order priced as it would be paid; send {@code grossTotal} back as {@code expectedTotal}.
 *
 * <p>{@code undiscountedTotal} and {@code discountTotal} are about the food only:
 * {@code undiscountedTotal - discountTotal + serviceChargeAmount + deliveryFeeAmount = grossTotal}.
 */
public record RestaurantQuoteDto(
        String orderUid,
        String currency,
        BigDecimal undiscountedTotal,
        BigDecimal discountTotal,
        BigDecimal netTotal,
        BigDecimal vatTotal,
        BigDecimal grossTotal,
        BigDecimal serviceChargePercent,
        BigDecimal serviceChargeAmount,
        boolean serviceChargeRemoved,
        BigDecimal deliveryFeeAmount,
        /** A booking deposit that could still be used on this bill; 0 when there is none. */
        BigDecimal depositAvailable,
        /** {@code grossTotal} less {@code depositAvailable}, never below zero. */
        BigDecimal amountDue,
        /** ADR-0086: what offers take off, VAT included, already out of {@code undiscountedTotal}. */
        BigDecimal offerSaving
) {}
