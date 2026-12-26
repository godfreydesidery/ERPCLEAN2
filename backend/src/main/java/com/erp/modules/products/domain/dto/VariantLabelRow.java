package com.erp.modules.products.domain.dto;

/** One product's value for one attribute of its variant group; a query row, not an API shape. */
public record VariantLabelRow(Long productId, String groupUid, String groupName, String attributeUid,
                              String attributeName, String valueUid, String value, Short sortOrder) {}
