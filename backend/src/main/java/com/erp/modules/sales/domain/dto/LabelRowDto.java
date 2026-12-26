package com.erp.modules.sales.domain.dto;

/**
 * What would be printed for one product (#493), shown before printing.
 *
 * @param price   the walk-in price at the caller's branch, VAT included; null when none is set
 * @param barcode the barcode that rings the base unit; null when the product has none
 */
public record LabelRowDto(Long productId, String productUid, String code, String name, String unit,
                          String price, String barcode) {}
