package com.erp.modules.products.domain.dto;

/** One attribute value of a variant: Colour = Black. {@code sortOrder} orders the choices. */
public record VariantAttributeDto(String attributeUid, String name, String valueUid, String value,
                                  int sortOrder) {}
