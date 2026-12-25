package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.sales.domain.dto.CashierExceptionsReportDto;
import com.erp.modules.sales.domain.dto.CashierExceptionsReportDto.Row;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.domain.Ulid;
import com.erp.support.ReportQueryTestBase;
import com.erp.support.ReportSeed.Invoice;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Cashier exceptions against real Postgres.
 *
 * <pre>
 *   Own branch, session S-1 (cashier = clerk), closed 2 days ago 3 000 short:
 *     sale A voided by root  (gross 11 800)          → VOID_SALE, done by root
 *     sale B finalised, 1 000 line discount           → DISCOUNT 1 180 (VAT-inclusive)
 *     sale C finalised, 2 000 paid COMPLIMENTARY      → COMPLIMENTARY 2 000
 *     return R-1 of sale B, 590 refunded              → RETURN
 *     500 paid out "Fuel"                             → PAID_OUT
 *   Other branch, session S-2 (cashier = root), closed yesterday 400 over → TILL_OVER
 *   Own branch: a restaurant line voided by the clerk → KITCHEN_VOID
 *   Out of window (10 days ago): a voided sale on S-1 → ignored
 * </pre>
 */
class CashierExceptionsReportQueryIT extends ReportQueryTestBase {

    @Autowired CashierExceptionsReportQuery query;

    private long s1;

    @BeforeEach
    void seedTills() {
        long companyId = company.getId();
        long unit = seed.unit(companyId, "PCS");
        long product = seed.product(companyId, unit, "B1", "Beer", null);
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
        long s2 = session(otherBranch.getId(), till(otherBranch.getId(), "T2", cash), "S-2",
                root.getId(), at(1, 20), new BigDecimal("400"));

        Invoice a = posSale(customer, agent, "VOID", at(2, 9));
        seed.line(a, 1, product, unit, bd("1"), bd("1"), bd("10000"), bd("1800"), BigDecimal.ZERO);
        jdbc.update("UPDATE sales_invoices SET gross_total_amount = 11800, voided_at = ?, "
                + "voided_by = ?, void_reason = 'Wrong item' WHERE id = ?",
                at(2, 10), root.getId(), a.id());

        Invoice b = posSale(customer, agent, "FINALISED", at(2, 11));
        seed.line(b, 1, product, unit, bd("1"), bd("1"), bd("4000"), bd("720"), bd("1000"));

        Invoice c = posSale(customer, agent, "FINALISED", at(2, 12));
        seed.line(c, 1, product, unit, bd("1"), bd("1"), bd("2000"), BigDecimal.ZERO, BigDecimal.ZERO);
        seed.payment(c, "COMPLIMENTARY", bd("2000"), null, "TZS", at(2, 12), clerk.getId());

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
        jdbc.update("INSERT INTO pos_session_payouts (uid, pos_session_id, company_id, branch_id, "
                + "payout_type, amount, reason, created_at, created_by) "
                + "VALUES (?, ?, ?, ?, 'PAID_OUT', 500, 'Fuel', ?, ?)",
                Ulid.next(), s1, companyId, ownBranch.getId(), at(2, 14), clerk.getId());

        long order = jdbc.queryForObject("INSERT INTO restaurant_orders (uid, company_id, "
                + "branch_id, order_number, order_type, opened_by) VALUES (?, ?, ?, 'RO-1', 'TAKEAWAY', ?) "
                + "RETURNING id",
                Long.class, Ulid.next(), companyId, ownBranch.getId(), clerk.getId());
        jdbc.update("INSERT INTO restaurant_order_lines (uid, restaurant_order_id, company_id, "
                + "branch_id, line_no, product_id, unit_id, quantity, status, fire_round, sent_at, "
                + "voided_at, voided_by, void_reason) "
                + "VALUES (?, ?, ?, ?, 1, ?, ?, 2, 'VOIDED', 1, ?, ?, ?, 'Customer left')",
                Ulid.next(), order, companyId, ownBranch.getId(), product, unit, at(2, 15),
                at(2, 16), clerk.getId());

        Invoice old = posSale(customer, agent, "VOID", at(10, 9));
        jdbc.update("UPDATE sales_invoices SET voided_at = ?, voided_by = ?, void_reason = 'Old' "
                + "WHERE id = ?", at(10, 10), clerk.getId(), old.id());

        assertThat(s2).isPositive();
    }

    @Test
    void everyExceptionIsCountedOnTheDrawersCashier() {
        CashierExceptionsReportDto r =
                query.report(company.getId(), today().minusDays(3), today(), null, null);

        Row clerkRow = r.rows().stream().filter(x -> clerk.getUid().equals(x.cashierUid()))
                .findFirst().orElseThrow();
        assertThat(clerkRow.voidCount()).isEqualTo(1);
        assertThat(clerkRow.voidAmount()).isEqualByComparingTo("11800");
        assertThat(clerkRow.discountCount()).isEqualTo(1);
        assertThat(clerkRow.discountAmount()).isEqualByComparingTo("1180");
        assertThat(clerkRow.compAmount()).isEqualByComparingTo("2000");
        assertThat(clerkRow.returnAmount()).isEqualByComparingTo("590");
        assertThat(clerkRow.paidOutCount()).isEqualTo(1);
        assertThat(clerkRow.paidOutAmount()).isEqualByComparingTo("500");
        assertThat(clerkRow.shortAmount()).isEqualByComparingTo("3000");
        assertThat(clerkRow.kitchenVoids()).isEqualTo(1);

        assertThat(r.totals().overAmount()).isEqualByComparingTo("400");
        assertThat(r.events()).anySatisfy(e -> {
            assertThat(e.type()).isEqualTo("VOID_SALE");
            assertThat(e.actorName()).isNotNull();
            assertThat(e.reason()).isEqualTo("Wrong item");
        });
        assertThat(r.events()).anySatisfy(e -> {
            assertThat(e.type()).isEqualTo("RETURN");
            assertThat(e.authorisedBy()).isNotNull();
        });
        assertThat(r.cashiers()).hasSize(2);
    }

    @Test
    void cashierFilterKeepsThePickerWhole() {
        CashierExceptionsReportDto r = query.report(company.getId(), today().minusDays(3),
                today(), null, root.getUid());

        assertThat(r.rows()).singleElement()
                .satisfies(x -> assertThat(x.overCount()).isEqualTo(1));
        assertThat(r.events()).singleElement()
                .satisfies(e -> assertThat(e.type()).isEqualTo("TILL_OVER"));
        assertThat(r.cashiers()).hasSize(2);
    }

    @Test
    void branchLimitedCallerSeesOnlyTheirBranch() {
        asClerk();
        CashierExceptionsReportDto r =
                query.report(company.getId(), today().minusDays(3), today(), null, null);

        assertThat(r.totals().overCount()).isZero();
        assertThat(r.totals().shortCount()).isEqualTo(1);
        String other = jdbc.queryForObject("SELECT uid FROM branches WHERE id = ?", String.class,
                otherBranch.getId());
        assertThatThrownBy(() -> query.report(company.getId(), today().minusDays(3), today(),
                other, null)).isInstanceOf(ForbiddenException.class);
    }

    // -------------------------------------------------------------------------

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

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
