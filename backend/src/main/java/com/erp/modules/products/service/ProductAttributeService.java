package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.CreateProductAttributeRequest;
import com.erp.modules.products.domain.dto.ProductAttributeDto;
import com.erp.modules.products.domain.dto.SaveAttributeValueRequest;
import com.erp.modules.products.domain.dto.SaveProductAttributeRequest;
import java.util.List;

/** What products vary by (Colour, Storage) and the choices for each (#489, ADR-0079). */
public interface ProductAttributeService {

    List<ProductAttributeDto> list(Long companyId);

    ProductAttributeDto create(CreateProductAttributeRequest req);

    ProductAttributeDto update(String uid, SaveProductAttributeRequest req);

    ProductAttributeDto addValue(String attributeUid, SaveAttributeValueRequest req);

    ProductAttributeDto updateValue(String valueUid, SaveAttributeValueRequest req);
}
