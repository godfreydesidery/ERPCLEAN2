package com.erp.modules.products.domain.dto;

import java.util.List;

/**
 * One product of the till's offline catalogue page (G-54, POS-G30; ADR-0068 D-2 phase 3): the
 * product with every barcode and bulk pack it has, so a till fills its offline cache in one request
 * per page instead of two requests per product.
 *
 * @param product  the product, as the till's product list returns it
 * @param barcodes all of its barcodes (any unit)
 * @param packs    all of its configured bulk packs
 */
public record PosCatalogueItemDto(
        ProductDto product,
        List<ProductBarcodeDto> barcodes,
        List<ProductBulkPackDto> packs) {
}
