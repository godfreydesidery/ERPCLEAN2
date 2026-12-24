package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.stock.domain.dto.ReorderReportDto;
import com.erp.modules.stock.domain.dto.ReorderRowDto;
import com.erp.platform.common.domain.Ulid;
import com.erp.support.ReportQueryTestBase;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The Reorder Report's G-51 additions against real Postgres: the velocity suggestion (net sales in
 * the window, lead time + buffer, less branch on hand / on order / in transit), carried once per
 * product and branch; the last supplier; and the ids a purchase order or transfer needs.
 */
class ReorderVelocityIT extends ReportQueryTestBase {

    @Autowired private ReorderReportQuery query;

    private long co;
    private long own;
    private long other;
    private long unit;
    private long main;
    private long s2;

    @BeforeEach
    void seedStock() {
        co = company.getId();
        own = ownBranch.getId();
        other = otherBranch.getId();
        unit = seed.unit(co, "PCS");
        main = seed.location(co, own, "MAIN");
        jdbc.update("UPDATE stock_locations SET is_default = true WHERE id = ?", main);
        long back = seed.location(co, own, "BACK");
        long transit = seed.location(co, own, "TRANSIT-RPIT1");
        long o1 = seed.location(co, other, "O1");
        jdbc.update("UPDATE stock_locations SET is_default = true WHERE id = ?", o1);

        long s1 = seed.supplier(co, "S1", "First Supplier");
        jdbc.update("UPDATE suppliers SET lead_time_days = 5 WHERE id = ?", s1);
        s2 = seed.supplier(co, "S2", "Second Supplier");
        jdbc.update("UPDATE suppliers SET lead_time_days = 9 WHERE id = ?", s2);

        // V — two low rows in the own branch (MAIN is the default, so it carries the figures).
        long v = seed.product(co, unit, "V", "Fast mover", s1);
        seed.onHand(co, own, main, v, bd("20"), null, null, bd("50"), null);
        seed.onHand(co, own, back, v, bd("5"), null, null, bd("10"), null);
        seed.onHand(co, own, transit, v, bd("6"), null, null, null, null);  // not "on hand"
        // Net sales in 30 days: 60 + 40 - 10 = 90 → 3/day. The 500 at 40 days is outside.
        seed.movement(co, own, main, v, "SALE_ISSUE", bd("-60"), at(10, 9), null, null, null);
        seed.movement(co, own, back, v, "SALE_ISSUE", bd("-40"), at(20, 9), null, null, null);
        seed.movement(co, own, main, v, "SALE_REVERSAL", bd("10"), at(5, 9), null, null, null);
        seed.movement(co, own, main, v, "SALE_ISSUE", bd("-500"), at(40, 9), null, null, null);
        // Another branch's sales are not this branch's demand.
        seed.movement(co, other, o1, v, "SALE_ISSUE", bd("-300"), at(3, 9), null, null, null);

        // On order: placed PO, 30 ordered / 10 received → 20. A DRAFT PO is not on order.
        long po = purchaseOrder(own, s1, "ORDERED");
        poLine(po, own, v, bd("30"), bd("10"));
        long draft = purchaseOrder(own, s1, "DRAFT");
        poLine(draft, own, v, bd("100"), bd("0"));

        // In transit: 6 dispatched to the own branch; a DRAFT transfer is not on the road.
        long t = transfer(other, o1, own, main, "DISPATCHED");
        transferLine(t, v, bd("6"));
        long t2 = transfer(other, o1, own, main, "DRAFT");
        transferLine(t2, v, bd("50"));

        // W — no preferred supplier; last received from S2 (lead time 9). No sales.
        long w = seed.product(co, unit, "W", "Slow mover", null);
        seed.onHand(co, own, main, w, bd("1"), null, null, bd("5"), null);
        long poW = purchaseOrder(own, s2, "RECEIVED");
        long lineW = poLine(poW, own, w, bd("4"), bd("4"));
        goodsReceipt(poW, own, s2, lineW, w, bd("4"));

        // Z — in the other branch only.
        long z = seed.product(co, unit, "Z", "Other branch item", s1);
        seed.onHand(co, other, o1, z, bd("0"), null, null, bd("3"), null);
    }

    @Test
    void velocity_isPerBranch_andCarriedOnce() {
        ReorderReportDto r = query.report(co, null, null, true,
                new ReorderReportQuery.Velocity(30, null, 14));

        assertThat(r.velocityDays()).isEqualTo(30);
        assertThat(r.bufferDays()).isEqualTo(14);
        assertThat(r.leadTimeDays()).isNull();

        List<ReorderRowDto> vRows = rows(r, "V");
        assertThat(vRows).hasSize(2);
        ReorderRowDto primary = vRows.stream().filter(x -> "MAIN".equals(x.locationCode()))
                .findFirst().orElseThrow();
        ReorderRowDto secondary = vRows.stream().filter(x -> "BACK".equals(x.locationCode()))
                .findFirst().orElseThrow();

        assertThat(primary.avgDailySales()).isEqualByComparingTo("3");
        assertThat(primary.leadTimeDays()).as("the preferred supplier's").isEqualTo(5);
        assertThat(primary.coverDays()).isEqualTo(19);
        assertThat(primary.branchOnHand()).as("MAIN + BACK, not the transit location")
                .isEqualByComparingTo("25");
        assertThat(primary.onOrder()).isEqualByComparingTo("20");
        assertThat(primary.inTransit()).isEqualByComparingTo("6");
        // 3 x 19 = 57 - 25 - 20 - 6 = 6
        assertThat(primary.velocitySuggestedQty()).isEqualByComparingTo("6");

        assertThat(secondary.avgDailySales()).isNull();
        assertThat(secondary.velocitySuggestedQty()).isNull();

        assertThat(primary.branchUid()).isEqualTo(ownBranch.getUid());
        assertThat(primary.locationUid()).isEqualTo(seed.uidOf("stock_locations", main));
        assertThat(primary.unitUid()).isEqualTo(seed.uidOf("units_of_measure", unit));
    }

    @Test
    void leadTimeOverride_replacesEachItemsOwn() {
        ReorderReportDto r = query.report(co, null, null, true,
                new ReorderReportQuery.Velocity(30, 0, 30));
        ReorderRowDto v = rows(r, "V").stream()
                .filter(x -> "MAIN".equals(x.locationCode())).findFirst().orElseThrow();
        assertThat(r.leadTimeDays()).isZero();
        assertThat(v.leadTimeDays()).isZero();
        assertThat(v.coverDays()).isEqualTo(30);
        // 3 x 30 = 90 - 51 = 39
        assertThat(v.velocitySuggestedQty()).isEqualByComparingTo("39");
    }

    @Test
    void lastSupplier_isTheLatestReceipt_andItsLeadTimeIsTheFallback() {
        ReorderReportDto r = query.report(co, null, null, true, ReorderReportQuery.Velocity.DEFAULT);
        ReorderRowDto w = rows(r, "W").get(0);
        assertThat(w.supplierUid()).isNull();
        assertThat(w.lastSupplierUid()).isEqualTo(seed.uidOf("suppliers", s2));
        assertThat(w.lastSupplierName()).isEqualTo("Second Supplier");
        assertThat(w.leadTimeDays()).isEqualTo(9);
        assertThat(w.avgDailySales()).isEqualByComparingTo("0");
        assertThat(w.velocitySuggestedQty()).as("no sales, no velocity order").isEqualByComparingTo("0");
    }

    @Test
    void oldSignature_usesTheDefaults() {
        ReorderReportDto r = query.report(co, null, null, false);
        assertThat(r.velocityDays()).isEqualTo(30);
        assertThat(r.bufferDays()).isEqualTo(7);
        ReorderRowDto v = rows(r, "V").stream()
                .filter(x -> "MAIN".equals(x.locationCode())).findFirst().orElseThrow();
        assertThat(v.coverDays()).isEqualTo(12);
        // 3 x 12 = 36 - 51 → nothing to order on velocity.
        assertThat(v.velocitySuggestedQty()).isEqualByComparingTo("0");
    }

    @Test
    void nonRootClerk_seesOnlyTheirBranchesRows() {
        asClerk();
        ReorderReportDto r = query.report(co, null, null, false, ReorderReportQuery.Velocity.DEFAULT);
        assertThat(r.rows()).extracting(ReorderRowDto::productCode)
                .containsExactlyInAnyOrder("V", "V", "W");
        assertThat(r.rows()).allMatch(x -> ownBranch.getUid().equals(x.branchUid()));
    }

    // -------------------------------------------------------------------------

    private long purchaseOrder(long branchId, long supplierId, String status) {
        return id("INSERT INTO purchase_orders (uid, company_id, branch_id, order_number, status, "
                + "supplier_id, supplier_code, supplier_name, currency) "
                + "VALUES (?, ?, ?, ?, ?, ?, 'S', 'S', 'TZS') RETURNING id",
                Ulid.next(), co, branchId,
                "DRAFT".equals(status) ? null : "PO-" + Ulid.next().substring(18),
                status, supplierId);
    }

    private long poLine(long poId, long branchId, long productId, BigDecimal ordered,
                        BigDecimal received) {
        Integer next = jdbc.queryForObject(
                "SELECT COALESCE(MAX(line_no), 0) + 1 FROM purchase_order_lines WHERE purchase_order_id = ?",
                Integer.class, poId);
        return id("INSERT INTO purchase_order_lines (uid, purchase_order_id, company_id, branch_id, "
                + "line_no, product_id, product_code, product_name, unit_id, unit_name, ordered_qty, "
                + "ordered_qty_in_base, received_qty_in_base, unit_cost_amount, line_total_amount, "
                + "currency) VALUES (?, ?, ?, ?, ?, ?, 'P', 'P', ?, 'PCS', ?, ?, ?, 1, ?, 'TZS') "
                + "RETURNING id",
                Ulid.next(), poId, co, branchId, next, productId, unit, ordered, ordered, received,
                ordered);
    }

    private void goodsReceipt(long poId, long branchId, long supplierId, long poLineId,
                              long productId, BigDecimal qty) {
        long gr = id("INSERT INTO goods_receipts (uid, company_id, branch_id, purchase_order_id, "
                + "receipt_number, status, supplier_id, received_at) "
                + "VALUES (?, ?, ?, ?, ?, 'RECEIVED', ?, now()) RETURNING id",
                Ulid.next(), co, branchId, poId, "GRN-" + Ulid.next().substring(18), supplierId);
        jdbc.update("INSERT INTO goods_receipt_lines (uid, goods_receipt_id, purchase_order_line_id, "
                + "company_id, branch_id, line_no, product_id, product_code, product_name, unit_id, "
                + "unit_name, received_qty, qty_in_base, unit_cost_amount, line_cost_amount, currency) "
                + "VALUES (?, ?, ?, ?, ?, 1, ?, 'P', 'P', ?, 'PCS', ?, ?, 1, ?, 'TZS')",
                Ulid.next(), gr, poLineId, co, branchId, productId, unit, qty, qty, qty);
    }

    private long transfer(long srcBranch, long srcLoc, long dstBranch, long dstLoc, String status) {
        return id("INSERT INTO stock_transfers (uid, company_id, transfer_number, status, "
                + "transfer_mode, source_branch_id, source_location_id, dest_branch_id, "
                + "dest_location_id, transfer_date, dispatched_at) "
                + "VALUES (?, ?, ?, ?, 'IN_TRANSIT', ?, ?, ?, ?, CURRENT_DATE, ?) RETURNING id",
                Ulid.next(), co, "TRF-" + Ulid.next().substring(18), status, srcBranch, srcLoc,
                dstBranch, dstLoc,
                "DRAFT".equals(status) ? null : java.sql.Timestamp.from(java.time.Instant.now()));
    }

    private void transferLine(long transferId, long productId, BigDecimal qty) {
        jdbc.update("INSERT INTO stock_transfer_lines (uid, stock_transfer_id, company_id, line_no, "
                + "product_id, product_code, product_name, qty_transferred, qty_transferred_base) "
                + "VALUES (?, ?, ?, 1, ?, 'P', 'P', ?, ?)",
                Ulid.next(), transferId, co, productId, qty, qty);
    }

    private long id(String sql, Object... args) {
        Long id = jdbc.queryForObject(sql, Long.class, args);
        if (id == null) {
            throw new IllegalStateException("insert returned no id");
        }
        return id;
    }

    private static List<ReorderRowDto> rows(ReorderReportDto r, String code) {
        return r.rows().stream().filter(x -> code.equals(x.productCode())).toList();
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
