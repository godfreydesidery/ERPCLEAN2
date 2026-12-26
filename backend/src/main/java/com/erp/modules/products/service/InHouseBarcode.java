package com.erp.modules.products.service;

/**
 * Barcodes the shop makes for items that have none (#493): an EAN-13 of {@value #PREFIX}, the
 * product id in ten digits and the check digit. EAN numbers starting 20-29 are reserved for use
 * inside a store, so it can never clash with a manufacturer's. Built from the product id, it is
 * unique without a counter, and asking twice gives the same number.
 */
final class InHouseBarcode {

    static final String PREFIX = "29";

    private InHouseBarcode() {
    }

    static String forProduct(long productId) {
        if (productId <= 0 || productId > 9_999_999_999L) {
            throw new IllegalStateException("A barcode cannot be made for this product.");
        }
        String digits = PREFIX + String.format("%010d", productId);
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += (digits.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        }
        return digits + (10 - sum % 10) % 10;
    }
}
