package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.products.domain.dto.VariantAttributeDto;
import com.erp.modules.sales.domain.dto.SalesReportRowDto;
import com.erp.modules.sales.domain.dto.VariantReportDto;
import com.erp.modules.sales.domain.dto.VariantReportGroupDto;
import com.erp.modules.sales.domain.dto.VariantReportRowDto;
import com.erp.modules.sales.domain.dto.VariantReportValueOptionDto;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.Ulid;
import com.erp.platform.security.BranchReadGuard;
import com.erp.support.ReportQueryTestBase;
import com.erp.support.ReportSeed.Invoice;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@link VariantReportQuery} against real Postgres. The sales side is checked against the live
 * {@link SalesReportQuery} rather than only against typed numbers, so the two cannot drift apart.
 */
class VariantReportQueryIT extends ReportQueryTestBase {

    private static final String GROUP = "Phone X";

    @Autowired private VariantReportQuery query;
    @Autowired private SalesReportQuery   salesReport;

    private long co;
    private long pcs;
    private long customer;
    private long agent;
    private long ownStore;
    private long otherStore;
    private long storage;
    private long colour;
    private long gb64;
    private long gb128;
    private long black;
    private long blue;
    private long group;
    private long black64;
    private long blue64;
    private long black128;
    private String foreignValueUid;
    private String foreignBranchUid;

    @BeforeEach
    void seedVariants() {
        co = company.getId();
        pcs = seed.unit(co, "PCS");
        customer = seed.customer(co, "WALK", "Walk-in");
        agent = seed.agent(co, "A1", "Counter");
        ownStore = seed.location(co, ownBranch.getId(), "MAIN");
        otherStore = seed.location(co, otherBranch.getId(), "MAIN2");

        storage = attribute(co, "Storage");
        colour = attribute(co, "Colour");
        gb64 = value(co, storage, "64GB", 1);
        gb128 = value(co, storage, "128GB", 2);
        black = value(co, colour, "Black", 1);
        blue = value(co, colour, "Blue", 2);

        group = group(co, GROUP, storage, colour);
        // Codes run against the attribute order on purpose: 128GB must still come after 64GB.
        black128 = variant(co, group, pcs, "V1", "Phone X 128GB Black", gb128, black);
        black64 = variant(co, group, pcs, "V2", "Phone X 64GB Black", gb64, black);
        blue64 = variant(co, group, pcs, "V3", "Phone X 64GB Blue", gb64, blue);

        stock(ownBranch, ownStore, black64, "12");
        stock(ownBranch, ownStore, blue64, "5");
        stock(otherBranch, otherStore, blue64, "3");

        seedSales();
        seedOtherCompany();
    }

    /** Sold: 64GB Black 3 - 1 returned, 64GB Blue 24 (two packs of 12) in the other branch. */
    private void seedSales() {
        Invoice first = invoice(ownBranch, "FINALISED", at(3, 10));
        line(first, 1, black64, "3", "3", "3000", "540");
        // Two lines for one variant on one invoice.
        line(first, 2, black128, "1", "1", "2000", "360");
        line(first, 3, black128, "1", "1", "1900", "342");
        returned(first, 1, "1", "1000", "180", at(1, 0));

        Invoice packs = invoice(otherBranch, "FINALISED", at(2, 9));
        line(packs, 1, blue64, "2", "24", "9000", "1620");

        // Midnight in the company's time zone, which is still the evening before in UTC.
        Invoice midnight = invoice(ownBranch, "FINALISED", at(3, 0));
        line(midnight, 1, blue64, "1", "1", "1000", "180");

        // Foreign currency: 10 at 2,500 to the base currency.
        Invoice usd = seed.invoice(co, ownBranch.getId(), customer, agent, null, root.getId(),
                "FINALISED", at(2, 12), "USD", bd("2500"));
        line(usd, 1, black64, "1", "1", "10", "1.80");

        // None of these is a sale inside the window.
        line(invoice(ownBranch, "DRAFT", null), 1, black64, "100", "100", "1", "0");
        line(invoice(ownBranch, "VOID", at(2, 9)), 1, black64, "100", "100", "1", "0");
        line(invoice(ownBranch, "FINALISED", at(4, 23)), 1, black64, "100", "100", "1", "0");

        // An ordinary product, in no group.
        long plain = seed.product(co, pcs, "PLAIN", "Charger", null);
        line(invoice(ownBranch, "FINALISED", at(2, 9)), 1, plain, "7", "7", "700", "126");
        stock(ownBranch, ownStore, plain, "70");
    }

    /** The same group and value names in another company, with stock and sales of their own. */
    private void seedOtherCompany() {
        Company other = companies.save(new Company(org, "RPIT9", "Unrelated Co"));
        Branch branch = branches.save(new Branch(other, "RPIT91", "Unrelated Branch"));
        jdbc.update("UPDATE companies SET time_zone = ?, base_currency = 'TZS' WHERE id = ?",
                ZONE.getId(), other.getId());
        foreignBranchUid = branch.getUid();
        long id = other.getId();
        long unit = seed.unit(id, "PCS");
        long theirColour = attribute(id, "Colour");
        long gold = value(id, theirColour, "Gold", 1);
        foreignValueUid = seed.uidOf("product_attribute_values", gold);
        long theirs = variant(id, group(id, "Phone X Foreign", theirColour), unit, "F1",
                "Phone X Foreign Gold", gold);
        seed.onHand(id, branch.getId(), seed.location(id, branch.getId(), "F"), theirs, bd("999"),
                null, null, null, null);
        Invoice inv = seed.invoice(id, branch.getId(), seed.customer(id, "W", "W"),
                seed.agent(id, "A", "A"), null, root.getId(), "FINALISED", at(2, 9));
        seed.line(inv, 1, theirs, unit, bd("9"), bd("9"), bd("9000"), bd("1620"), BigDecimal.ZERO);
    }

    @Test
    void groupTotalsAndSplitPerVariant() {
        VariantReportDto r = report(null, null, null);

        assertThat(r.groups()).extracting(VariantReportGroupDto::groupName).containsExactly(GROUP);
        VariantReportGroupDto g = r.groups().get(0);
        assertThat(g.variants()).extracting(VariantReportRowDto::productCode)
                .as("64GB Black, 64GB Blue, 128GB Black").containsExactly("V2", "V3", "V1");
        assertThat(g.baseUnit()).isEqualTo("PCS");
        assertThat(g.mixedUnits()).isFalse();
        assertThat(g.onHand()).isEqualByComparingTo("20");
        assertThat(row(r, "V2").onHand()).isEqualByComparingTo("12");
        assertThat(row(r, "V3").onHand()).isEqualByComparingTo("8");
        assertThat(row(r, "V1").onHand()).isEqualByComparingTo("0");
        assertThat(row(r, "V2").attributes()).extracting(VariantAttributeDto::value)
                .containsExactly("64GB", "Black");

        assertThat(row(r, "V2").qtySold()).as("3 sold, 1 returned, 1 in USD")
                .isEqualByComparingTo("3");
        assertThat(row(r, "V2").salesAmount()).as("3540 - 1180 + 11.80 x 2500")
                .isEqualByComparingTo("31860");
        assertThat(row(r, "V3").qtySold()).as("2 packs of 12, and 1 at midnight")
                .isEqualByComparingTo("25");
        assertThat(row(r, "V1").qtySold()).isEqualByComparingTo("2");
        assertThat(g.qtySold()).isEqualByComparingTo("30");
        assertThat(g.salesAmount()).isEqualByComparingTo(r.totalSalesAmount());
        assertThat(r.variantCount()).isEqualTo(3);
        assertThat(r.branchLabel()).isEqualTo("All branches");
    }

    @Test
    void salesAgreeWithTheSalesReport() {
        // Whole window, each day alone (the return falls on a day of its own), and one branch.
        assertAgrees(3, 0, null);
        assertAgrees(3, 3, null);
        assertAgrees(2, 2, null);
        assertAgrees(1, 1, null);
        assertAgrees(3, 0, ownBranch.getUid());
        assertAgrees(3, 0, otherBranch.getUid());
        asClerk();
        assertAgrees(3, 0, null);
    }

    @Test
    void aReturnOnItsOwnDay_isNegative() {
        VariantReportDto r = query.report(co, today().minusDays(1), today().minusDays(1), null,
                null, null, true, true);

        assertThat(row(r, "V2").qtySold()).isEqualByComparingTo("-1");
        assertThat(row(r, "V2").salesAmount()).isEqualByComparingTo("-1180");
        assertThat(r.totalSalesAmount()).isEqualByComparingTo("-1180");
    }

    @Test
    void attributeValueFilter_keepsMatchingVariantsAndTheirTotals() {
        VariantReportDto r = report(null, null, seed.uidOf("product_attribute_values", gb64));

        assertThat(r.attributeFilter()).isEqualTo("Storage: 64GB");
        assertThat(r.groups().get(0).variants()).extracting(VariantReportRowDto::productCode)
                .containsExactly("V2", "V3");
        assertThat(r.groups().get(0).onHand()).isEqualByComparingTo("20");
        assertThat(r.groups().get(0).qtySold()).isEqualByComparingTo("28");
        assertThat(row(r, "V2").attributes()).as("every value is still shown").hasSize(2);
        assertThat(r.attributeOptions()).as("the filter still offers every value in use")
                .extracting(VariantReportValueOptionDto::value)
                .containsExactly("Black", "Blue", "64GB", "128GB");
    }

    @Test
    void groupSearch_ignoresCase_andTreatsWildcardsAsText() {
        group(co, "Empty group", colour);
        long shirt = group(co, "Shirt 100% cotton", colour);
        variant(co, shirt, pcs, "S1", "Shirt Black", black);

        assertThat(report(null, "phone", null).groups())
                .extracting(VariantReportGroupDto::groupName).containsExactly(GROUP);
        assertThat(report(null, "%", null).groups())
                .extracting(VariantReportGroupDto::groupName).containsExactly("Shirt 100% cotton");
        assertThat(report(null, null, null).groups())
                .extracting(VariantReportGroupDto::groupName)
                .containsExactly(GROUP, "Shirt 100% cotton");
    }

    @Test
    void differentBaseUnits_areNeverAddedTogether() {
        long box = seed.unit(co, "BOX");
        long mixed = group(co, "Cable", colour);
        long piece = variant(co, mixed, pcs, "C1", "Cable Black", black);
        long boxed = variant(co, mixed, box, "C2", "Cable Blue", blue);
        stock(ownBranch, ownStore, piece, "10");
        stock(ownBranch, ownStore, boxed, "2");
        Invoice inv = invoice(ownBranch, "FINALISED", at(2, 9));
        line(inv, 1, piece, "1", "1", "100", "18");
        line(inv, 2, boxed, "1", "1", "1000", "180");

        VariantReportGroupDto g = report(null, "Cable", null).groups().get(0);

        assertThat(g.mixedUnits()).isTrue();
        assertThat(g.baseUnit()).isNull();
        assertThat(g.onHand()).isNull();
        assertThat(g.qtySold()).isNull();
        assertThat(g.salesAmount()).as("money still adds up").isEqualByComparingTo("1298");
        assertThat(g.variants()).extracting(VariantReportRowDto::baseUnit)
                .containsExactly("PCS", "BOX");
    }

    @Test
    void discontinuedVariant_staysOnlyWhileItHasFigures() {
        jdbc.update("UPDATE products SET status = 'ARCHIVED' WHERE id IN (?, ?)", black128, blue64);
        jdbc.update("DELETE FROM stock_on_hand WHERE product_id = ?", blue64);

        assertThat(report(null, null, null).groups().get(0).variants())
                .extracting(VariantReportRowDto::productCode).containsExactly("V2", "V3", "V1");
        VariantReportDto todayOnly = query.report(co, today(), today(), null, null, null, true, true);
        assertThat(todayOnly.groups().get(0).variants())
                .extracting(VariantReportRowDto::productCode).containsExactly("V2");
    }

    @Test
    void figuresTheCallerMayNotSee_areLeftOut() {
        VariantReportDto stockOnly = query.report(co, null, null, null, null, null, true, false);
        assertThat(stockOnly.salesVisible()).isFalse();
        assertThat(stockOnly.fromDate()).isNull();
        assertThat(stockOnly.totalSalesAmount()).isNull();
        assertThat(stockOnly.groups().get(0).onHand()).isEqualByComparingTo("20");
        assertThat(stockOnly.groups().get(0).qtySold()).isNull();
        assertThat(stockOnly.groups().get(0).salesAmount()).isNull();
        assertThat(stockOnly.groups().get(0).variants())
                .allMatch(v -> v.qtySold() == null && v.salesAmount() == null);

        VariantReportDto salesOnly = query.report(co, today().minusDays(3), today(), null, null,
                null, false, true);
        assertThat(salesOnly.stockVisible()).isFalse();
        assertThat(salesOnly.groups().get(0).onHand()).isNull();
        assertThat(salesOnly.groups().get(0).variants()).allMatch(v -> v.onHand() == null);
        assertThat(salesOnly.groups().get(0).qtySold()).isEqualByComparingTo("30");
    }

    @Test
    void nonRootClerk_readsOnlyTheirBranch() {
        asClerk();
        VariantReportDto r = report(null, null, null);

        assertThat(r.branchLabel()).isEqualTo("Branches: Own Branch");
        assertThat(row(r, "V3").onHand()).as("the other branch's 3 are not shown")
                .isEqualByComparingTo("5");
        assertThat(row(r, "V3").qtySold()).as("nor its 24 sold").isEqualByComparingTo("1");
        assertThatThrownBy(() -> report(otherBranch.getUid(), null, null))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage(BranchReadGuard.branchNotAssigned().getMessage());
    }

    @Test
    void anotherCompany_isInvisible() {
        VariantReportDto r = report(null, null, null);

        assertThat(r.groups()).extracting(VariantReportGroupDto::groupName)
                .doesNotContain("Phone X Foreign");
        assertThat(r.attributeOptions()).extracting(VariantReportValueOptionDto::value)
                .doesNotContain("Gold");
        assertThatThrownBy(() -> report(null, null, foreignValueUid))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> report(foreignBranchUid, null, null))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void datesAreChecked() {
        assertThatThrownBy(() -> query.report(co, null, today(), null, null, null, true, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> query.report(co, today(), today().minusDays(1), null, null, null,
                true, true)).isInstanceOf(IllegalArgumentException.class);
    }

    // -------------------------------------------------------------------------

    /** Every variant's quantity and amount equal its own Sales Report row (no row = nothing). */
    private void assertAgrees(int fromDaysAgo, int toDaysAgo, String branchUid) {
        var from = today().minusDays(fromDaysAgo);
        var to = today().minusDays(toDaysAgo);
        var register = salesReport.report(co, from, to, null, null, null, branchUid).rows().stream()
                .collect(Collectors.toMap(SalesReportRowDto::productCode, Function.identity()));
        VariantReportDto r = query.report(co, from, to, branchUid, null, null, true, true);

        List<VariantReportRowDto> variants = r.groups().stream()
                .flatMap(g -> g.variants().stream()).toList();
        assertThat(variants).hasSize(3);
        assertThat(register.keySet()).as("the window has variant sales").containsAnyOf("V1", "V2", "V3");
        for (VariantReportRowDto v : variants) {
            SalesReportRowDto expected = register.get(v.productCode());
            assertThat(v.qtySold()).as("qty of " + v.productCode())
                    .isEqualByComparingTo(expected != null ? expected.qtySold() : BigDecimal.ZERO);
            assertThat(v.salesAmount()).as("amount of " + v.productCode())
                    .isEqualByComparingTo(expected != null ? expected.amount() : BigDecimal.ZERO);
            if (expected != null) {
                assertThat(v.onHand()).as("stock of " + v.productCode())
                        .isEqualByComparingTo(expected.currentStock());
            }
        }
    }

    private VariantReportDto report(String branchUid, String search, String valueUid) {
        return query.report(co, today().minusDays(3), today(), branchUid, search, valueUid,
                true, true);
    }

    private static VariantReportRowDto row(VariantReportDto r, String code) {
        return r.groups().stream().flatMap(g -> g.variants().stream())
                .filter(v -> v.productCode().equals(code)).findFirst().orElseThrow();
    }

    private Invoice invoice(Branch branch, String status, OffsetDateTime finalisedAt) {
        return seed.invoice(co, branch.getId(), customer, agent, null, root.getId(), status,
                finalisedAt);
    }

    private void line(Invoice inv, int no, long product, String qty, String base, String net,
                      String vat) {
        seed.line(inv, no, product, pcs, bd(qty), bd(base), bd(net), bd(vat), BigDecimal.ZERO);
    }

    private void stock(Branch branch, long location, long product, String qty) {
        seed.onHand(co, branch.getId(), location, product, bd(qty), null, null, null, null);
    }

    /** A till return of part of one sold line, with the session it needs. */
    private void returned(Invoice inv, int lineNo, String qty, String net, String vat,
                          OffsetDateTime when) {
        long account = id("INSERT INTO chart_of_accounts (uid, company_id, account_code, name, "
                + "account_type, normal_balance) VALUES (?, ?, '1000', 'Cash', 'ASSET', 'DEBIT') "
                + "RETURNING id", Ulid.next(), co);
        long cash = id("INSERT INTO cash_bank_accounts (uid, company_id, code, name, account_type, "
                + "currency, gl_account_id) VALUES (?, ?, 'CASH', 'Cash', 'CASH', 'TZS', ?) "
                + "RETURNING id", Ulid.next(), co, account);
        long till = id("INSERT INTO pos_tills (uid, company_id, branch_id, name, "
                + "cash_bank_account_id) VALUES (?, ?, ?, 'T1', ?) RETURNING id",
                Ulid.next(), co, inv.branchId(), cash);
        long session = id("INSERT INTO pos_sessions (uid, company_id, branch_id, session_number, "
                + "pos_till_id, status, cashier_id, opening_float_amount, opened_at, closed_at, "
                + "counted_cash_amount, expected_cash_amount, variance_amount) "
                + "VALUES (?, ?, ?, 'S-1', ?, 'CLOSED', ?, 0, ?, ?, 0, 0, 0) RETURNING id",
                Ulid.next(), co, inv.branchId(), till, clerk.getId(), at(3, 8), at(1, 20));
        BigDecimal gross = bd(net).add(bd(vat));
        long ret = id("INSERT INTO pos_sale_returns (uid, return_no, company_id, branch_id, "
                + "pos_session_id, sales_invoice_id, reason, net_amount, vat_amount, gross_amount, "
                + "created_at) VALUES (?, 'PRT-1', ?, ?, ?, ?, 'Faulty', ?, ?, ?, ?) RETURNING id",
                Ulid.next(), co, inv.branchId(), session, inv.id(), bd(net), bd(vat), gross, when);
        jdbc.update("INSERT INTO pos_sale_return_lines (uid, pos_sale_return_id, company_id, "
                + "line_no, sales_invoice_line_id, product_id, qty_returned, qty_returned_base, "
                + "net_amount, vat_amount, gross_amount) "
                + "SELECT ?, ?, ?, 1, l.id, l.product_id, ?, ?, ?, ?, ? "
                + "FROM sales_invoice_lines l WHERE l.invoice_id = ? AND l.line_no = ?",
                Ulid.next(), ret, co, bd(qty), bd(qty), bd(net), bd(vat), gross, inv.id(), lineNo);
    }

    private long attribute(long companyId, String name) {
        return id("INSERT INTO product_attributes (uid, company_id, name) VALUES (?, ?, ?) "
                + "RETURNING id", Ulid.next(), companyId, name);
    }

    private long value(long companyId, long attribute, String value, int order) {
        return id("INSERT INTO product_attribute_values (uid, company_id, attribute_id, value, "
                + "sort_order) VALUES (?, ?, ?, ?, ?) RETURNING id",
                Ulid.next(), companyId, attribute, value, order);
    }

    private long group(long companyId, String name, long... attributes) {
        long id = id("INSERT INTO product_variant_groups (uid, company_id, name) VALUES (?, ?, ?) "
                + "RETURNING id", Ulid.next(), companyId, name);
        for (int i = 0; i < attributes.length; i++) {
            jdbc.update("INSERT INTO product_variant_group_attributes (company_id, group_id, "
                    + "attribute_id, position) VALUES (?, ?, ?, ?)", companyId, id, attributes[i], i);
        }
        return id;
    }

    private long variant(long companyId, long groupId, long unit, String code, String name,
                         long... values) {
        long product = seed.product(companyId, unit, code, name, null);
        jdbc.update("INSERT INTO product_variants (product_id, company_id, group_id, variant_key) "
                + "VALUES (?, ?, ?, ?)", product, companyId, groupId, code);
        for (long v : values) {
            jdbc.update("INSERT INTO product_variant_values (company_id, product_id, attribute_id, "
                    + "attribute_value_id) SELECT ?, ?, attribute_id, id "
                    + "FROM product_attribute_values WHERE id = ?", companyId, product, v);
        }
        return product;
    }

    private long id(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
