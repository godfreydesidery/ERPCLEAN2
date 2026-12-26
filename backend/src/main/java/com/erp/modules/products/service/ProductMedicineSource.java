package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.ProductMedicineInfoDto;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * The medicine details every product answer carries (ADR-0087). Owned by products and implemented
 * by pharmacy, so products never depends on it.
 */
public interface ProductMedicineSource {

    /** Details of the given products of one company, in one read; products with none are absent. */
    Map<Long, ProductMedicineInfoDto> medicinesOf(Long companyId, Collection<Long> productIds);

    /** The product with its details, when it has any. */
    default ProductDto attach(ProductDto product) {
        return attach(product.companyId(), List.of(product)).get(0);
    }

    /** {@link #attach(ProductDto)} for a list of one company's products, with one read. */
    default List<ProductDto> attach(Long companyId, List<ProductDto> products) {
        if (products.isEmpty()) {
            return products;
        }
        Map<Long, ProductMedicineInfoDto> byId =
                medicinesOf(companyId, products.stream().map(ProductDto::id).toList());
        return byId.isEmpty() ? products : products.stream()
                .map(p -> byId.containsKey(p.id()) ? p.withMedicine(byId.get(p.id())) : p)
                .toList();
    }
}
