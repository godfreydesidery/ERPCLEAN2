package com.erp.modules.products.service;

import com.erp.modules.products.domain.dto.CostBasisDto;

/** How a cost should be typed, and the selling price it must stay under (issue #598). */
public interface CostBasisService {

    /**
     * @param productId null for a product that is not saved yet: only the VAT facts are returned
     * @param unitId    null for the product's base unit
     * @param branchId  the branch whose own price applies, or null
     */
    CostBasisDto of(Long companyId, Long productId, Long unitId, Long branchId);

    /** The same, for the caller's company and branch, by uid. */
    CostBasisDto forCaller(String productUid, String unitUid);
}
