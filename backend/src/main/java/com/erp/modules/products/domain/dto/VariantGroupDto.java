package com.erp.modules.products.domain.dto;

import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.money.MoneyDto;
import java.util.List;

/**
 * A variant group (#489). {@code variants} is filled when one group is read and null in lists.
 */
public record VariantGroupDto(Long id, String uid, Long companyId, String name, MasterStatus status,
                              List<Attribute> attributes, long variantCount,
                              List<Variant> variants) {

    public record Attribute(String uid, String name) {}

    /**
     * One product of the group.
     *
     * @param prices  its base-unit prices, one per price list
     * @param barcode the barcode of the single item (not a pack's); null when it has none
     */
    public record Variant(String productUid, String code, String name, MasterStatus status,
                          boolean serialTracked, List<VariantAttributeDto> attributes,
                          List<Price> prices, String barcode) {}

    public record Price(String priceListUid, MoneyDto price) {}
}
