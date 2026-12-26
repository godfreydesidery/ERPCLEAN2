package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;

/**
 * One paid restaurant bill: the order, where it was served, the waiter who opened it, the cashier
 * who took the money, the receipt it became and how it was paid. {@code amount} is base currency and
 * <b>net of POS item returns</b> (ADR-0072); {@code returned} is the part given back (0 when none).
 */
public record RestaurantBillRowDto(
        String     orderUid,
        String     orderNumber,
        String     servedAt,
        String     waiterName,
        String     cashierName,
        String     invoiceNumber,
        String     invoiceStatus,
        Integer    guests,
        String     openedAt,
        String     paidAt,
        BigDecimal amount,
        String     tenders,
        BigDecimal returned,
        /**
         * What was bought, as sold: "2× Burger, Coffee, Cake" in line order (a quantity of 1 is left
         * unwritten). Additive — the daily sales log reads each bill at a glance.
         */
        String     items,
        /** The customer name typed on the bill at the till, or null when none was entered. Additive. */
        String     customerName,
        /** ADR-0085 A-4: the service charge inside {@code amount}, net of returns; 0 when none. */
        BigDecimal serviceCharge,
        /** ADR-0085 C-4: the delivery fee inside {@code amount}, net of returns; 0 when none. */
        BigDecimal deliveryFee) {

    /** The shape before {@code items} and {@code customerName}. */
    public RestaurantBillRowDto(String orderUid, String orderNumber, String servedAt,
                                String waiterName, String cashierName, String invoiceNumber,
                                String invoiceStatus, Integer guests, String openedAt, String paidAt,
                                BigDecimal amount, String tenders, BigDecimal returned) {
        this(orderUid, orderNumber, servedAt, waiterName, cashierName, invoiceNumber, invoiceStatus,
                guests, openedAt, paidAt, amount, tenders, returned, null, null, BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
