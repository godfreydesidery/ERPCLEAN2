package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.CreateVariantGroupRequest;
import com.erp.modules.products.domain.dto.GenerateVariantsRequest;
import com.erp.modules.products.domain.dto.LinkVariantRequest;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.UpdateVariantGridRequest;
import com.erp.modules.products.domain.dto.UpdateVariantGroupRequest;
import com.erp.modules.products.domain.dto.VariantGroupDto;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Products that are one item in several colours or sizes (#489, ADR-0079). Every variant is an
 * ordinary product: this service only creates them together and records which belong together.
 */
public interface ProductVariantService {

    Page<VariantGroupDto> list(Long companyId, String q, Pageable pageable);

    /** One group with its variants, their prices and barcodes. */
    VariantGroupDto get(String uid);

    VariantGroupDto create(CreateVariantGroupRequest req);

    VariantGroupDto update(String uid, UpdateVariantGroupRequest req);

    /** Creates the listed variants as new products; one that cannot be created stops them all. */
    VariantGroupDto generate(String uid, GenerateVariantsRequest req);

    VariantGroupDto link(String uid, LinkVariantRequest req);

    /**
     * Puts a product in the group of that name as one variant, by the names a spreadsheet carries
     * (#489). A missing group, attribute or value is created. Nothing happens when the product is
     * already that variant.
     *
     * @param attributeValues attribute name to value, in naming order for a new group
     */
    void assignByName(Long companyId, String productUid, String groupName,
                      Map<String, String> attributeValues);

    /** Takes a product out of the group. It stays on sale as before. */
    VariantGroupDto unlink(String uid, String productUid);

    /** Sets prices and barcodes for several variants, all or none. */
    VariantGroupDto updateGrid(String uid, UpdateVariantGridRequest req);

    /** The variants the caller's branch can sell, for the till's picker. */
    List<ProductDto> sellableHere(String uid);

    /** Adds group and attribute values to products of one company, in a single query. */
    List<ProductDto> withVariants(Long companyId, List<ProductDto> products);
}
