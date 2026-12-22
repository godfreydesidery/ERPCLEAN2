package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.stock.domain.dto.StockMovementDetailRowDto;
import com.erp.modules.stock.domain.dto.StockMovementReportDto;
import com.erp.modules.stock.domain.dto.StockMovementReportFiltersDto;
import com.erp.modules.stock.domain.enums.AdjustmentReason;
import com.erp.modules.stock.domain.enums.MovementType;
import com.erp.modules.stock.domain.enums.StockMovementReportMode;
import com.erp.support.ReportQueryTestBase;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * B-26: the Stock Movement register can be narrowed to a movement type, an adjustment reason and
 * the user who posted — an adjustment register — while the running balance keeps counting every
 * movement, so each listed row still shows the product's true on-hand.
 */
class StockMovementReportFiltersIT extends ReportQueryTestBase {

    @Autowired private StockMovementReportQuery query;

    private long product;

    @BeforeEach
    void seedMovements() {
        long companyId = company.getId();
        long unit = seed.unit(companyId, "PCS");
        long loc = seed.location(companyId, ownBranch.getId(), "MAIN");
        product = seed.product(companyId, unit, "P1", "Widget", null);

        seed.movement(companyId, ownBranch.getId(), loc, product, "GOODS_RECEIPT", bd("10"),
                at(3, 9), null, null, null);
        seed.movement(companyId, ownBranch.getId(), loc, product, "SALE_ISSUE", bd("-2"),
                at(2, 9), null, null, null);
        seed.movement(companyId, ownBranch.getId(), loc, product, "ADJUSTMENT", bd("-1"),
                at(1, 9), null, null, null);
        // The adjustment was posted by the clerk; the receipt and sale by the system.
        jdbc.update("UPDATE stock_movements SET created_by = ? WHERE movement_type = 'ADJUSTMENT'",
                clerk.getId());
    }

    @Test
    void anAdjustmentRegister_listsOnlyAdjustments_withTheTrueRunningBalance() {
        StockMovementReportDto r = query.report(company.getId(), new StockMovementReportFiltersDto(
                today().minusDays(5), today(), StockMovementReportMode.DETAIL, null, null,
                MovementType.ADJUSTMENT, AdjustmentReason.COUNT_CORRECTION, null), 0, 50);

        assertThat(r.detailRows()).hasSize(1);
        StockMovementDetailRowDto adj = r.detailRows().get(0);
        assertThat(adj.movementType()).isEqualTo("ADJUSTMENT");
        // 10 received − 2 sold − 1 adjusted: the balance still counts the unlisted movements.
        assertThat(adj.runningBalance()).isEqualByComparingTo("7");
        assertThat(adj.userName()).isEqualTo("Report Clerk");
        assertThat(r.totalElements()).isEqualTo(1);
    }

    @Test
    void theUserFilter_andItsOptions_comeFromWhoPostedInThePeriod() {
        StockMovementReportDto all = query.report(company.getId(), new StockMovementReportFiltersDto(
                today().minusDays(5), today(), StockMovementReportMode.DETAIL, null, null), 0, 50);
        assertThat(all.detailRows()).hasSize(3);
        assertThat(all.users()).singleElement()
                .satisfies(u -> assertThat(u.uid()).isEqualTo(clerk.getUid()));

        StockMovementReportDto byClerk = query.report(company.getId(),
                new StockMovementReportFiltersDto(today().minusDays(5), today(),
                        StockMovementReportMode.DETAIL, null, null, null, null, clerk.getUid()),
                0, 50);
        assertThat(byClerk.detailRows()).extracting(StockMovementDetailRowDto::movementType)
                .containsExactly("ADJUSTMENT");
    }

    @Test
    void summaryMode_ignoresTheRowFilters() {
        StockMovementReportDto r = query.report(company.getId(), new StockMovementReportFiltersDto(
                today().minusDays(5), today(), StockMovementReportMode.SUMMARY, null, null,
                MovementType.ADJUSTMENT, null, null), 0, 50);

        assertThat(r.summaryRows()).singleElement()
                .satisfies(row -> assertThat(row.closingQty()).isEqualByComparingTo("7"));
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
