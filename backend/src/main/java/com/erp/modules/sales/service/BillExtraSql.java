package com.erp.modules.sales.service;

import com.erp.modules.products.domain.enums.PriceSource;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * SQL that tells the lines a server adds to a restaurant bill — service charge, delivery fee
 * (ADR-0085 A-3) — from the food, for the restaurant reports. Every fragment is a literal; aliases
 * are those of {@link PosReturnSql}: {@code i} the receipt.
 */
final class BillExtraSql {

    private static final String EXTRAS = Arrays.stream(PriceSource.values())
            .filter(PriceSource::isBillExtra).map(k -> "'" + k.name() + "'")
            .collect(Collectors.joining(", "));

    private BillExtraSql() {}

    /** {@code AND} the line is something the guest ordered, not a charge the server added. */
    static String foodOnly(String line) {
        return " AND COALESCE(" + line + ".price_source, '') NOT IN (" + EXTRAS + ")";
    }

    /** The charges of {@code kinds} on receipt {@code i}, at gross in the base currency. */
    static String onReceipt(int baseScale, PriceSource... kinds) {
        return "COALESCE((SELECT SUM("
                + BaseCurrencySql.grossToBase("ex.net_amount", "ex.vat_amount", "i.fx_rate",
                        baseScale)
                + ") FROM sales_invoice_lines ex WHERE ex.invoice_id = i.id"
                + " AND ex.price_source IN (" + names(kinds) + ")), 0)";
    }

    /** What item returns gave back of the charges of {@code kinds} on receipt {@code i}. */
    static String returnedOnReceipt(int baseScale, PriceSource... kinds) {
        return "COALESCE((SELECT SUM("
                + BaseCurrencySql.grossToBase("er.net_amount", "er.vat_amount", "i.fx_rate",
                        baseScale)
                + ") FROM pos_sale_return_lines er"
                + " JOIN sales_invoice_lines ex ON ex.id = er.sales_invoice_line_id"
                + " WHERE ex.invoice_id = i.id AND ex.price_source IN (" + names(kinds) + ")), 0)";
    }

    static String names(PriceSource... kinds) {
        return Arrays.stream(kinds).map(k -> "'" + k.name() + "'")
                .collect(Collectors.joining(", "));
    }
}
