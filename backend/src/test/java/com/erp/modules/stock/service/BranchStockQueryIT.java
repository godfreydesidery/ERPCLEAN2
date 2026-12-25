package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.stock.domain.dto.BranchStockDto;
import com.erp.modules.stock.domain.dto.BranchStockRowDto;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.Ulid;
import com.erp.support.ReportQueryTestBase;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@link BranchStockQuery} (G-51 / PSL-03): one item's stock per branch, limited to the branches
 * the caller may read, never another tenant's item.
 */
class BranchStockQueryIT extends ReportQueryTestBase {

    @Autowired private BranchStockQuery query;

    private String itemUid;

    @BeforeEach
    void seedStock() {
        long co = company.getId();
        long own = ownBranch.getId();
        long other = otherBranch.getId();
        long unit = seed.unit(co, "PCS");
        long main = seed.location(co, own, "MAIN");
        long back = seed.location(co, own, "BACK");
        long transit = seed.location(co, own, "TRANSIT-RPIT1");
        long o1 = seed.location(co, other, "O1");

        long item = seed.product(co, unit, "IT", "Item", null);
        itemUid = seed.uidOf("products", item);
        seed.onHand(co, own, main, item, bd("10"), null, null, null, null);
        seed.onHand(co, own, back, item, bd("2"), null, null, null, null);
        seed.onHand(co, own, transit, item, bd("4"), null, null, null, null);
        jdbc.update("UPDATE stock_on_hand SET reserved_qty = 3 WHERE location_id = ? AND product_id = ?",
                main, item);
        seed.onHand(co, other, o1, item, bd("40"), null, null, null, null);

        long t = jdbc.queryForObject("INSERT INTO stock_transfers (uid, company_id, transfer_number, "
                + "status, transfer_mode, source_branch_id, source_location_id, dest_branch_id, "
                + "dest_location_id, transfer_date, dispatched_at) VALUES (?, ?, 'TRF-BS1', "
                + "'DISPATCHED', 'IN_TRANSIT', ?, ?, ?, ?, CURRENT_DATE, now()) RETURNING id",
                Long.class, Ulid.next(), co, other, o1, own, main);
        jdbc.update("INSERT INTO stock_transfer_lines (uid, stock_transfer_id, company_id, line_no, "
                + "product_id, product_code, product_name, qty_transferred, qty_transferred_base) "
                + "VALUES (?, ?, ?, 1, ?, 'IT', 'Item', 4, 4)", Ulid.next(), t, co, item);
    }

    @Test
    void root_seesEveryBranch() {
        BranchStockDto dto = query.forProduct(itemUid);

        assertThat(dto.productCode()).isEqualTo("IT");
        assertThat(dto.stockable()).isTrue();
        assertThat(dto.rows()).extracting(BranchStockRowDto::branchName)
                .containsExactly("Other Branch", "Own Branch");

        BranchStockRowDto ownRow = row(dto, "Own Branch");
        assertThat(ownRow.onHand()).as("MAIN + BACK, not the transit location").isEqualByComparingTo("12");
        assertThat(ownRow.reserved()).isEqualByComparingTo("3");
        assertThat(ownRow.available()).isEqualByComparingTo("9");
        assertThat(ownRow.inTransit()).isEqualByComparingTo("4");
        assertThat(ownRow.current()).as("the active branch").isTrue();

        BranchStockRowDto otherRow = row(dto, "Other Branch");
        assertThat(otherRow.onHand()).isEqualByComparingTo("40");
        assertThat(otherRow.inTransit()).isEqualByComparingTo("0");
        assertThat(otherRow.current()).isFalse();
    }

    @Test
    void branchLimitedClerk_seesOnlyTheirOwnBranch() {
        asClerk();
        BranchStockDto dto = query.forProduct(itemUid);
        assertThat(dto.rows()).extracting(BranchStockRowDto::branchName).containsExactly("Own Branch");
    }

    @Test
    void anotherCompanysItem_isNotFound() {
        Company foreign = companies.save(new Company(org, "RPX", "Foreign Co"));
        long fUnit = seed.unit(foreign.getId(), "PCS");
        long fItem = seed.product(foreign.getId(), fUnit, "FX", "Foreign item", null);
        String fUid = seed.uidOf("products", fItem);

        assertThatThrownBy(() -> query.forProduct(fUid)).isInstanceOf(NotFoundException.class);
        asClerk();
        assertThatThrownBy(() -> query.forProduct(fUid)).isInstanceOf(NotFoundException.class);
    }

    private static BranchStockRowDto row(BranchStockDto dto, String name) {
        return dto.rows().stream().filter(r -> name.equals(r.branchName())).findFirst().orElseThrow();
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
