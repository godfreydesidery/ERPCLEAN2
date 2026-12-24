package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.platform.common.api.ForbiddenException;
import com.erp.support.ReportQueryTestBase;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;

/**
 * {@code GET /stock/on-hand/by-location} took {@code branchId} from the caller and returned value
 * and cost for any branch of the company. A branch-limited caller now gets a 403 for a branch they
 * are not assigned to, and value/cost are withheld without INVENTORY.VALUATION.VIEW.
 */
class LocationOnHandByLocationBranchScopeIT extends ReportQueryTestBase {

    @Autowired private LocationOnHandQuery query;

    @BeforeEach
    void seedStock() {
        long companyId = company.getId();
        long unit = seed.unit(companyId, "PCS");
        long product = seed.product(companyId, unit, "MILK", "Milk", null);
        long ownLoc = seed.location(companyId, ownBranch.getId(), "OWN");
        long otherLoc = seed.location(companyId, otherBranch.getId(), "OTHER");
        seed.onHand(companyId, ownBranch.getId(), ownLoc, product, new BigDecimal("5"),
                new BigDecimal("50"), new BigDecimal("10"), null, null);
        seed.onHand(companyId, otherBranch.getId(), otherLoc, product, new BigDecimal("7"),
                new BigDecimal("70"), new BigDecimal("10"), null, null);
    }

    @Test
    void branchLimitedCallerReadsTheirOwnBranch() {
        asClerk();
        var page = query.queryForBranch(company.getId(), ownBranch.getId(), PageRequest.of(0, 50), true);
        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).avgCost()).isNotNull();
    }

    @Test
    void branchLimitedCallerIsRefusedAnotherBranch() {
        asClerk();
        assertThatThrownBy(() -> query.queryForBranch(company.getId(), otherBranch.getId(),
                PageRequest.of(0, 50), true)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void rootReadsAnyBranch() {
        asRoot();
        var page = query.queryForBranch(company.getId(), otherBranch.getId(), PageRequest.of(0, 50), true);
        assertThat(page.getContent()).hasSize(1);
    }

    @Test
    void costIsWithheldWithoutValuationPermission() {
        asRoot();
        var rows = query.queryForBranch(company.getId(), ownBranch.getId(), PageRequest.of(0, 50), false)
                .getContent();
        assertThat(rows).hasSize(1);
        assertThat(rows).allMatch(r -> r.avgCost() == null && r.onHandValue() == null);
    }
}
