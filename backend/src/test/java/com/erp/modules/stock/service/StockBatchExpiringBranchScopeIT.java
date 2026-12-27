package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.support.ReportQueryTestBase;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;

/**
 * The expiry report ({@code GET /stock-batches/expiring}) used to list every branch's batches to
 * any caller with INVENTORY.EXPIRY.VIEW. A branch-limited caller now reads only their own branches;
 * root still reads the whole company.
 */
class StockBatchExpiringBranchScopeIT extends ReportQueryTestBase {

    @Autowired private StockBatchService batchService;

    @BeforeEach
    void seedBatches() {
        long companyId = company.getId();
        long unit = seed.unit(companyId, "PCS");
        long product = seed.product(companyId, unit, "MILK", "Milk", null);
        long ownLoc = seed.location(companyId, ownBranch.getId(), "OWN");
        long otherLoc = seed.location(companyId, otherBranch.getId(), "OTHER");
        asRoot();
        LocalDate expiry = today().plusDays(5);
        batchService.receiveQty(companyId, ownBranch.getId(), ownLoc, product, "LOT-OWN",
                null, expiry, new java.math.BigDecimal("5"), root.getId(), null);
        batchService.receiveQty(companyId, otherBranch.getId(), otherLoc, product, "LOT-OTHER",
                null, expiry, new java.math.BigDecimal("7"), root.getId(), null);
    }

    @Test
    void branchLimitedCallerSeesOnlyTheirBranch() {
        asClerk();
        var page = batchService.listExpiring(company.getId(), today().plusDays(30),
                PageRequest.of(0, 50));
        assertThat(page.getContent()).extracting(b -> b.lotNumber()).containsExactly("LOT-OWN");
        assertThat(page.getContent()).allMatch(b -> b.branchId().equals(ownBranch.getId()));
    }

    @Test
    void rootSeesEveryBranch() {
        asRoot();
        var page = batchService.listExpiring(company.getId(), today().plusDays(30),
                PageRequest.of(0, 50));
        assertThat(page.getContent()).extracting(b -> b.lotNumber())
                .containsExactlyInAnyOrder("LOT-OWN", "LOT-OTHER");
    }
}
