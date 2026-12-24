package com.erp.modules.products.domain.dto;

import java.util.List;

/**
 * What one till scan resolves to (G-54, POS-G08): the product side of the one-trip lookup.
 *
 * <p>The till used to make two to three calls in a row per scan (barcode lookup, then the product,
 * then its packs when the label named one) and two more for the price and the stock hint. This
 * carries the first three answers and the price together. A scan that matches nothing is NOT an
 * error here ({@code found = false}), so a 404 on the endpoint can only mean "this server predates
 * it" and the till falls back to the old calls.
 *
 * @param found     whether the code named a product the till may ring here
 * @param matchedBy {@code BARCODE} (a product barcode, exact or embedded) or {@code CODE} (an exact
 *                  product code from this branch's menu); null when not found
 * @param refusal   when not found: the barcode lookup's own words, e.g. "This item is not sold at
 *                  this branch." (ADR-0073), for the till to show if its search finds nothing too
 * @param barcode   the barcode row, with derived weight/price for embedded labels; null for CODE
 * @param product   the product, as {@code GET /products/uid/{uid}} returns it
 * @param packs     its configured bulk packs, as {@code GET /products/uid/{uid}/bulk-packs}
 * @param unitUid   the unit the scan sells in: the label's pack unit, or null for the base unit
 * @param price     the server's price for one {@code unitUid} (base when null) for the requested
 *                  customer and currency, as {@code POST /product-prices/resolve}; null when it
 *                  could not be read (the till then asks the resolver itself)
 */
public record PosScanMatchDto(
        boolean found,
        String matchedBy,
        String refusal,
        ProductBarcodeDto barcode,
        ProductDto product,
        List<ProductBulkPackDto> packs,
        String unitUid,
        ResolvedUnitPriceDto price) {

    public static final String BY_BARCODE = "BARCODE";
    public static final String BY_CODE = "CODE";

    public static PosScanMatchDto notFound(String refusal) {
        return new PosScanMatchDto(false, null, refusal, null, null, List.of(), null, null);
    }
}
