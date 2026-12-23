package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.sales.domain.dto.LeakageFeedDto;
import com.erp.modules.sales.domain.dto.LeakageFeedDto.Event;
import com.erp.modules.sales.domain.dto.LeakageFeedDto.TypeTotal;
import com.erp.modules.sales.domain.dto.ZReadBreakdownDto;
import com.erp.platform.common.domain.Ulid;
import com.erp.support.ReportQueryTestBase;
import com.erp.support.ReportSeed.Invoice;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Leakage feed and the Z-read's void/return figures against real Postgres.
 *
 * <pre>
 *   Own branch, session S-1 (cashier = clerk), closed 2 days ago 3 000 short:
 *     sale A voided by root (gross 11 800)            → VOID_SALE
 *     return R-1 of sale B, 590 refunded              → RETURN
 *   Other branch, session S-2 (root), 400 over        → TILL_OVER
 *   Own branch: 3 pcs written off DAMAGE by clerk, 4 500 at cost → STOCK_WRITE_OFF
 *   Own branch: +2 pcs adjustment                     → not leakage, ignored
 *   Other branch: 1 pc counted short                  → STOCK_WRITE_OFF (other branch)
 *   Company price list: Beer 1 000 → 800 (old-style trail row, previous from the row before),
 *                       then 800 → 750 (new-style row carrying previousAmount),
 *                       a re-save at 750 (no change)  → two PRICE_CHANGE, re-save ignored
 *   Own branch price 900 → 850                        → PRICE_CHANGE on the own branch
 *   Cost 600 → 400 by root                            → COST_CHANGE
 * </pre>
 */
class LeakageFeedQueryIT extends ReportQueryTestBase {

    @Autowired LeakageFeedQuery query;
    @Autowired ZReadBreakdownQuery zRead;

    private long s1;
    private long product;

    @BeforeEach
    void seedLeakage() {
        long companyId = company.getId();
        long unit = seed.unit(companyId, "PCS");
        product = seed.product(companyId, unit, "B1", "Beer", null);
        long customer = seed.customer(companyId, "WALK", "Walk-in");
        long agent = seed.agent(companyId, "A1", "Counter");

        long account = jdbc.queryForObject("INSERT INTO chart_of_accounts (uid, company_id, "
                + "account_code, name, account_type, normal_balance) "
                + "VALUES (?, ?, '1000', 'Cash', 'ASSET', 'DEBIT') RETURNING id", Long.class,
                Ulid.next(), companyId);
        long cash = jdbc.queryForObject("INSERT INTO cash_bank_accounts (uid, company_id, code, "
                + "name, account_type, currency, gl_account_id) "
                + "VALUES (?, ?, 'CASH', 'Cash', 'CASH', 'TZS', ?) RETURNING id", Long.class,
                Ulid.next(), companyId, account);

        s1 = session(ownBranch.getId(), till(ownBranch.getId(), "T1", cash), "S-1",
                clerk.getId(), at(2, 20), new BigDecimal("-3000"));
        session(otherBranch.getId(), till(otherBranch.getId(), "T2", cash), "S-2",
                root.getId(), at(1, 20), new BigDecimal("400"));

        Invoice a = posSale(customer, agent, "VOID", at(2, 9));
        jdbc.update("UPDATE sales_invoices SET gross_total_amount = 11800, voided_at = ?, "
                + "voided_by = ?, void_reason = 'Wrong item' WHERE id = ?",
                at(2, 10), root.getId(), a.id());
        Invoice b = posSale(customer, agent, "FINALISED", at(2, 11));
        long payout = jdbc.queryForObject("INSERT INTO pos_session_payouts (uid, pos_session_id, "
                + "company_id, branch_id, payout_type, amount, reason, created_at, created_by) "
                + "VALUES (?, ?, ?, ?, 'REFUND', 590, 'Return', ?, ?) RETURNING id", Long.class,
                Ulid.next(), s1, companyId, ownBranch.getId(), at(2, 13), clerk.getId());
        jdbc.update("INSERT INTO pos_sale_returns (uid, return_no, company_id, branch_id, "
                + "pos_session_id, sales_invoice_id, reason, net_amount, vat_amount, gross_amount, "
                + "payout_id, authorised_by, created_at, created_by) "
                + "VALUES (?, 'PRT-1', ?, ?, ?, ?, 'Flat', 500, 90, 590, ?, ?, ?, ?)",
                Ulid.next(), companyId, ownBranch.getId(), s1, b.id(), payout, root.getId(),
                at(2, 13), clerk.getId());

        long ownLoc = seed.location(companyId, ownBranch.getId(), "MAIN");
        long otherLoc = seed.location(companyId, otherBranch.getId(), "MAIN2");
        movement(ownBranch.getId(), ownLoc, "-3", "DAMAGE", "Dropped crate", null,
                "-4500", at(1, 9));
        movement(ownBranch.getId(), ownLoc, "2", "RECEIPT_CORRECTION", null, null, "3000",
                at(1, 10));
        movement(otherBranch.getId(), otherLoc, "-1", "COUNT_CORRECTION", null, "STOCK_COUNT",
                "-1500", at(1, 11));

        long priceList = jdbc.queryForObject("INSERT INTO price_lists (uid, company_id, code, "
                + "name) VALUES (?, ?, 'RETAIL', 'Retail') RETURNING id", Long.class,
                Ulid.next(), companyId);
        String plUid = seed.uidOf("price_lists", priceList);
        // Old-style rows (before the trail kept the previous price): first set, then a change.
        audit("PRODUCT.PRICE.SET", "product_prices", product, root.getId(), at(20, 9),
                "{\"priceListUid\":\"" + plUid + "\",\"amount\":1000,\"currency\":\"TZS\","
                        + "\"unit\":\"BASE\"}");
        audit("PRODUCT.PRICE.SET", "product_prices", product, clerk.getId(), at(1, 12),
                "{\"priceListUid\":\"" + plUid + "\",\"amount\":800,\"currency\":\"TZS\","
                        + "\"unit\":\"BASE\"}");
        audit("PRODUCT.PRICE.SET", "product_prices", product, clerk.getId(), at(1, 13),
                "{\"priceListUid\":\"" + plUid + "\",\"amount\":750,\"currency\":\"TZS\","
                        + "\"unit\":\"BASE\",\"unitUid\":\"\",\"previousAmount\":\"800.0000\"}");
        audit("PRODUCT.PRICE.SET", "product_prices", product, clerk.getId(), at(1, 14),
                "{\"priceListUid\":\"" + plUid + "\",\"amount\":750,\"currency\":\"TZS\","
                        + "\"unit\":\"BASE\",\"unitUid\":\"\",\"previousAmount\":\"750.0000\"}");
        String ownUid = seed.uidOf("branches", ownBranch.getId());
        audit("PRODUCT.UPDATE", "products", product, clerk.getId(), at(1, 15),
                "{\"action\":\"BRANCH_MENU\",\"branchUid\":\"" + ownUid + "\",\"soldHere\":\"true\","
                        + "\"branchPrice\":\"850\",\"previousSoldHere\":\"true\","
                        + "\"previousBranchPrice\":\"900.0000\",\"otherBranchesRecorded\":\"0\"}");
        audit("PRODUCT.UPDATE", "products", product, root.getId(), at(1, 16),
                "{\"action\":\"COST_CHANGE\",\"previousCost\":\"600.0000\",\"cost\":\"400\"}");
        // A plain product edit (no cost change) is not leakage.
        audit("PRODUCT.UPDATE", "products", product, root.getId(), at(1, 17), null);
    }

    @Test
    void everyKindOfLeakageIsInOneNewestFirstFeed() {
        LeakageFeedDto r = query.feed(company.getId(), today().minusDays(3), today(), null, null);

        assertThat(r.totals()).extracting(TypeTotal::type).containsExactly("VOID_SALE", "RETURN",
                "TILL_OVER", "TILL_SHORT", "PRICE_CHANGE", "COST_CHANGE", "STOCK_WRITE_OFF");
        assertThat(total(r, "STOCK_WRITE_OFF").count()).isEqualTo(2);
        assertThat(total(r, "STOCK_WRITE_OFF").amount()).isEqualByComparingTo("6000");
        assertThat(total(r, "PRICE_CHANGE").count()).isEqualTo(3);
        assertThat(total(r, "PRICE_CHANGE").amount()).isNull();
        assertThat(total(r, "TILL_SHORT").amount()).isEqualByComparingTo("3000");

        List<String> times = r.events().stream().map(Event::at).toList();
        assertThat(times).isSortedAccordingTo(java.util.Comparator.reverseOrder());

        assertThat(r.events()).anySatisfy(e -> {
            assertThat(e.type()).isEqualTo("STOCK_WRITE_OFF");
            assertThat(e.reference()).isEqualTo("B1 Beer");
            assertThat(e.amount()).isEqualByComparingTo("4500");
            assertThat(e.quantity()).isEqualByComparingTo("3");
            assertThat(e.reason()).isEqualTo("DAMAGE: Dropped crate");
            assertThat(e.personName()).isEqualTo(clerk.getDisplayName());
            assertThat(e.actorName()).isNull();
        });
        assertThat(r.events()).anySatisfy(e -> {
            assertThat(e.type()).isEqualTo("STOCK_WRITE_OFF");
            assertThat(e.reference()).isEqualTo("B1 Beer (stock count)");
        });
        // Old-style row: previous price from the row before it; new-style row: from its detail.
        assertThat(r.events()).anySatisfy(e -> {
            assertThat(e.type()).isEqualTo("PRICE_CHANGE");
            assertThat(e.reference()).isEqualTo("B1 Beer - Retail");
            assertThat(e.amount()).isEqualByComparingTo("800");
            assertThat(e.previousAmount()).isEqualByComparingTo("1000");
            assertThat(e.branchName()).isEqualTo("All branches");
        });
        assertThat(r.events()).anySatisfy(e -> {
            assertThat(e.type()).isEqualTo("PRICE_CHANGE");
            assertThat(e.amount()).isEqualByComparingTo("750");
            assertThat(e.previousAmount()).isEqualByComparingTo("800");
        });
        assertThat(r.events()).anySatisfy(e -> {
            assertThat(e.type()).isEqualTo("PRICE_CHANGE");
            assertThat(e.reference()).isEqualTo("B1 Beer - branch price");
            assertThat(e.amount()).isEqualByComparingTo("850");
            assertThat(e.previousAmount()).isEqualByComparingTo("900");
            assertThat(e.branchName()).isNotEqualTo("All branches");
        });
        assertThat(r.events()).anySatisfy(e -> {
            assertThat(e.type()).isEqualTo("COST_CHANGE");
            assertThat(e.amount()).isEqualByComparingTo("400");
            assertThat(e.previousAmount()).isEqualByComparingTo("600");
        });
        assertThat(r.eventsTruncated()).isFalse();
    }

    @Test
    void typeFilterNarrowsTheFeedAndTheTotals() {
        LeakageFeedDto r = query.feed(company.getId(), today().minusDays(3), today(), null,
                "COST_CHANGE");

        assertThat(r.events()).singleElement()
                .satisfies(e -> assertThat(e.type()).isEqualTo("COST_CHANGE"));
        assertThat(r.totals()).singleElement()
                .satisfies(t -> assertThat(t.count()).isEqualTo(1));
        assertThatThrownBy(() -> query.feed(company.getId(), today(), today(), null, "BOGUS"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void branchLimitedCallerSeesOnlyTheirBranch_andNoCompanyWideChanges() {
        asClerk();
        LeakageFeedDto r = query.feed(company.getId(), today().minusDays(3), today(), null, null);

        assertThat(r.events()).allSatisfy(e ->
                assertThat(e.branchName()).isEqualTo(ownBranch.getName()));
        assertThat(r.totals()).extracting(TypeTotal::type)
                .doesNotContain("TILL_OVER", "COST_CHANGE");
        assertThat(total(r, "PRICE_CHANGE").count()).as("the branch price only").isEqualTo(1);
        assertThat(total(r, "STOCK_WRITE_OFF").count()).isEqualTo(1);
    }

    @Test
    void ownerFilteringOneBranchStillSeesCompanyWideChanges() {
        String other = seed.uidOf("branches", otherBranch.getId());
        LeakageFeedDto r = query.feed(company.getId(), today().minusDays(3), today(), other, null);

        assertThat(r.totals()).extracting(TypeTotal::type)
                .contains("TILL_OVER", "COST_CHANGE", "STOCK_WRITE_OFF")
                .doesNotContain("VOID_SALE", "TILL_SHORT");
        assertThat(total(r, "PRICE_CHANGE").count()).as("price-list changes only").isEqualTo(2);
    }

    @Test
    void zReadCountsTheSessionsVoidsAndReturns() {
        ZReadBreakdownDto b = zRead.forSession(company.getId(), s1);

        assertThat(b.voidCount()).isEqualTo(1);
        assertThat(b.voidAmount()).isEqualByComparingTo("11800");
        assertThat(b.returnCount()).isEqualTo(1);
        assertThat(b.returnAmount()).isEqualByComparingTo("590");
    }

    // -------------------------------------------------------------------------

    private static TypeTotal total(LeakageFeedDto r, String type) {
        return r.totals().stream().filter(t -> t.type().equals(type)).findFirst().orElseThrow();
    }

    private void movement(long branchId, long locationId, String qty, String reason, String note,
                          String sourceType, String value, OffsetDateTime at) {
        jdbc.update("INSERT INTO stock_movements (uid, company_id, branch_id, location_id, "
                + "product_id, movement_type, quantity, reason_code, note, source_document_type, "
                + "occurred_at, created_by, unit_cost_amount, value_amount) "
                + "VALUES (?, ?, ?, ?, ?, 'ADJUSTMENT', ?, ?, ?, ?, ?, ?, 1500, ?)",
                Ulid.next(), company.getId(), branchId, locationId, product, new BigDecimal(qty),
                reason, note, sourceType, at, clerk.getId(), new BigDecimal(value));
    }

    private void audit(String action, String targetType, long targetId, long actor,
                       OffsetDateTime at, String detailJson) {
        jdbc.update("INSERT INTO audit_logs (actor_user_id, action, target_type, target_id, "
                + "company_id, detail, at) VALUES (?, ?, ?, ?, ?, CAST(? AS JSONB), ?)",
                actor, action, targetType, targetId, company.getId(), detailJson, at);
    }

    private long till(long branchId, String name, long cashAccount) {
        return jdbc.queryForObject("INSERT INTO pos_tills (uid, company_id, branch_id, name, "
                + "cash_bank_account_id) VALUES (?, ?, ?, ?, ?) RETURNING id", Long.class,
                Ulid.next(), company.getId(), branchId, name, cashAccount);
    }

    private long session(long branchId, long till, String number, long cashier,
                         OffsetDateTime closedAt, BigDecimal variance) {
        return jdbc.queryForObject("INSERT INTO pos_sessions (uid, company_id, branch_id, "
                + "session_number, pos_till_id, status, cashier_id, opening_float_amount, "
                + "opened_at, closed_at, counted_cash_amount, expected_cash_amount, "
                + "variance_amount) VALUES (?, ?, ?, ?, ?, 'CLOSED', ?, 0, ?, ?, 0, 0, ?) "
                + "RETURNING id", Long.class,
                Ulid.next(), company.getId(), branchId, number, till, cashier,
                closedAt.minusHours(12), closedAt, variance);
    }

    private Invoice posSale(long customer, long agent, String status, OffsetDateTime at) {
        Invoice inv = seed.invoice(company.getId(), ownBranch.getId(), customer, agent, null,
                clerk.getId(), status, at);
        jdbc.update("UPDATE sales_invoices SET pos_session_id = ?, origin = 'POS' WHERE id = ?",
                s1, inv.id());
        return inv;
    }
}
