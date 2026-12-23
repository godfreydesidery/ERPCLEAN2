package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.products.service.ProductService;
import com.erp.support.ReportQueryTestBase;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@code GET /stock/on-hand/by-product/uid/{uid}} used to list every branch's rows (with value and
 * average cost) to any STOCK.VIEW holder. A branch-limited caller now reads only their branches,
 * and value/cost are withheld unless the caller holds INVENTORY.VALUATION.VIEW.
 */
class LocationOnHandByProductBranchScopeIT extends ReportQueryTestBase {

    @Autowired private LocationOnHandQuery query;
    @Autowired private ProductService productService;

    private String productUid;
    private long productId;
    private long ownLoc;
    private long otherLoc;

    @BeforeEach
    void seedStock() {
        long companyId = company.getId();
        long unit = seed.unit(companyId, "PCS");
        productId = seed.product(companyId, unit, "MILK", "Milk", null);
        ownLoc = seed.location(companyId, ownBranch.getId(), "OWN");
        otherLoc = seed.location(companyId, otherBranch.getId(), "OTHER");
        seed.onHand(companyId, ownBranch.getId(), ownLoc, productId, new BigDecimal("5"),
                new BigDecimal("50"), new BigDecimal("10"), null, null);
        seed.onHand(companyId, otherBranch.getId(), otherLoc, productId, new BigDecimal("7"),
                new BigDecimal("70"), new BigDecimal("10"), null, null);
        asRoot();
        productUid = productService.getById(productId).uid();
    }

    @Test
    void branchLimitedCallerSeesOnlyTheirBranch() {
        asClerk();
        var rows = query.queryForProductByUid(company.getId(), productUid, true);
        assertThat(rows).extracting(r -> r.locationId()).containsExactly(ownLoc);
    }

    @Test
    void rootSeesEveryBranch() {
        asRoot();
        var rows = query.queryForProductByUid(company.getId(), productUid, true);
        assertThat(rows).extracting(r -> r.locationId())
                .containsExactlyInAnyOrder(ownLoc, otherLoc);
        assertThat(rows).allMatch(r -> r.avgCost() != null && r.onHandValue() != null);
    }

    @Test
    void costIsWithheldWithoutValuationPermission() {
        asRoot();
        var rows = query.queryForProductByUid(company.getId(), productUid, false);
        assertThat(rows).hasSize(2);
        assertThat(rows).allMatch(r -> r.avgCost() == null && r.onHandValue() == null);
    }
}
