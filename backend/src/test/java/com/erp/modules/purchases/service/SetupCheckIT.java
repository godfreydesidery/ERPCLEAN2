package com.erp.modules.purchases.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.purchases.domain.dto.GoodsReceiptDto;
import com.erp.modules.reporting.domain.dto.SetupCheckItemDto;
import com.erp.modules.reporting.domain.dto.TenantHealthDto;
import com.erp.modules.reporting.service.SetupCheckService;
import com.erp.modules.subscription.service.SubscriptionGate;
import com.erp.platform.common.api.NotFoundException;
import com.erp.support.ReportSeed;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** ADR-0094: every check fires on the fault it names, and a company that is set up sees nothing. */
class SetupCheckIT extends PurchaseReportFixture {

    @Autowired private SetupCheckService checks;
    @Autowired private SubscriptionGate  gate;

    private ReportSeed seed;
    private final OffsetDateTime now = OffsetDateTime.now();
    private long unitId;
    private long customerId;
    private long agentId;
    private long locationId;

    @BeforeEach
    void seedSales() {
        seed = new ReportSeed(jdbc);
        unitId = jdbc.queryForObject("SELECT id FROM units_of_measure WHERE uid = ?", Long.class, pcsUid);
        customerId = seed.customer(company.getId(), "WALK", "Walk-in");
        agentId = seed.agent(company.getId(), "AG", "Agent");
        locationId = seed.location(company.getId(), branchA.getId(), "SHOP");
        jdbc.update("UPDATE companies SET tax_id = '123456789', legal_name = 'PurchRpt Ltd', vrn = '40-1'"
                + " WHERE id = ?", company.getId());
    }

    private Map<String, SetupCheckItemDto> found() {
        return checks.check(company.getId()).stream()
                .collect(Collectors.toMap(SetupCheckItemDto::code, Function.identity()));
    }

    /** Sells one of {@code productId}; its cost is recorded when {@code cost} is given. */
    private ReportSeed.Invoice sell(long productId, String net, String vat, String cost, OffsetDateTime at) {
        ReportSeed.Invoice inv = seed.invoice(company.getId(), branchA.getId(), customerId, agentId, null,
                root.getId(), "FINALISED", at);
        jdbc.update("UPDATE sales_invoices SET finalised_by = ? WHERE id = ?", root.getId(), inv.id());
        seed.line(inv, 1, productId, unitId, BigDecimal.ONE, BigDecimal.ONE, new BigDecimal(net),
                new BigDecimal(vat), BigDecimal.ZERO);
        if (cost != null) {
            seed.movement(company.getId(), branchA.getId(), locationId, productId, "SALE_ISSUE",
                    BigDecimal.ONE.negate(), at, new BigDecimal(cost), new BigDecimal(cost).negate(), inv.uid());
        }
        return inv;
    }

    @Test
    void aCompanyThatIsSetUp_seesNothing() {
        assertThat(checks.check(company.getId())).isEmpty();
    }

    @Test
    void companyAndTax() {
        jdbc.update("UPDATE companies SET tax_id = ' ', legal_name = NULL, vrn = NULL,"
                + " vat_registered = TRUE WHERE id = ?", company.getId());
        long goods = seed.product(company.getId(), unitId, "VAT", "Costed with VAT", null);
        price(goods);
        for (int i = 0; i < 20; i++) {
            sell(goods, "100", "18", "110", now.minusDays(2));
        }
        Map<String, SetupCheckItemDto> found = found();
        assertThat(found.get("COMPANY_DETAILS").examples()).containsExactly("TIN", "Legal name");
        assertThat(found).containsKey("VRN_MISSING");
        assertThat(found.get("COST_WITH_VAT").examples()).containsExactly("20 of 20 sales");

        // Sold at a real loss, or at a profit: not this fault.
        for (int i = 0; i < 20; i++) {
            sell(goods, "100", "18", i % 2 == 0 ? "150" : "60", now.minusDays(1));
        }
        assertThat(found()).doesNotContainKey("COST_WITH_VAT");
    }

    @Test
    void money() {
        long goods = seed.product(company.getId(), unitId, "M1", "Soap", null);
        price(goods);
        sell(goods, "100", "0", "60", now.minusDays(40));
        ReportSeed.Invoice inv = sell(goods, "100", "0", "60", now.minusDays(1));
        seed.payment(inv, "MOBILE_MONEY", new BigDecimal("60"), BigDecimal.ZERO, "TZS", now.minusDays(1), root.getId());
        seed.payment(inv, "CASH", new BigDecimal("40"), BigDecimal.ZERO, "TZS", now.minusDays(1), root.getId());
        GoodsReceiptDto old = receiveDirect(supplier1, priced("Rice"), "4", "50");
        receiveDirect(supplier1, priced("Beans"), "4", "50");
        jdbc.update("UPDATE goods_receipts SET received_at = now() - INTERVAL '20 days' WHERE uid = ?", old.uid());

        Map<String, SetupCheckItemDto> found = found();
        assertThat(found.get("TAKINGS_IN_CASH").examples()).containsExactly("Mobile money");
        assertThat(found.get("NO_EXPENSE").examples()).containsExactly("None recorded yet");
        assertThat(found.get("RECEIPTS_UNBILLED").examples()).containsExactly(old.receiptNumber());
    }

    @Test
    void shiftsNobodyCanReconcile() {
        long account = jdbc.queryForObject("INSERT INTO cash_bank_accounts (uid, company_id, code, name,"
                + " account_type, currency, gl_account_id) SELECT ?, a.company_id, 'T1', 'Till', 'CASH', 'TZS', a.id"
                + " FROM chart_of_accounts a WHERE a.company_id = ? ORDER BY a.id LIMIT 1 RETURNING id", Long.class,
                uid(), company.getId());
        long till = jdbc.queryForObject("INSERT INTO pos_tills (uid, company_id, branch_id, name,"
                + " cash_bank_account_id) VALUES (?, ?, ?, 'Till', ?) RETURNING id", Long.class, uid(),
                company.getId(), branchA.getId(), account);
        jdbc.update("INSERT INTO pos_sessions (uid, company_id, branch_id, session_number, pos_till_id, status,"
                + " cashier_id, opening_float_amount, opened_at, closed_at) VALUES (?, ?, ?, 'PS-1', ?, 'CLOSED', ?, 0,"
                + " now() - INTERVAL '5 days', now() - INTERVAL '4 days')", uid(), company.getId(),
                branchA.getId(), till, clerk.getId());
        assertThat(found().get("SHIFTS_NOBODY_CAN_RECONCILE").examples()).containsExactly("PS-1");

        AppUser manager = member("purchrpt_manager");
        jdbc.update("INSERT INTO user_role (uid, user_id, role_id, company_id, granted_by)"
                + " SELECT ?, ?, r.id, ?, ? FROM roles r JOIN role_permission rp ON rp.role_id = r.id"
                + " JOIN permissions p ON p.id = rp.permission_id WHERE p.code = 'POS.SESSION.RECONCILE'"
                + " AND r.status = 'ACTIVE' ORDER BY r.id LIMIT 1", uid(), manager.getId(), company.getId(), root.getId());
        assertThat(found()).as("has never signed in").containsKey("SHIFTS_NOBODY_CAN_RECONCILE");
        jdbc.update("UPDATE app_users SET last_login_at = now() WHERE id = ?", manager.getId());
        assertThat(found()).doesNotContainKey("SHIFTS_NOBODY_CAN_RECONCILE");
    }

    @Test
    void products() {
        long loose = seed.product(company.getId(), unitId, "L1", "Water", null);
        price(loose);
        jdbc.update("UPDATE products SET stockable = FALSE WHERE id = ?", loose);
        for (int i = 0; i < 5; i++) {
            sell(loose, "100", "0", null, now.minusDays(1));
        }
        for (String name : List.of("Phone X(358162970481731)", "Radio S/N: AB1234", "Glasses/napkins 12345",
                "Carton 6001234567890")) {
            priced(name);
        }
        product("No price");

        Map<String, SetupCheckItemDto> found = found();
        assertThat(found.get("SOLD_NOT_STOCKED").examples()).containsExactly("Water");
        assertThat(found.get("SERIAL_IN_NAME").examples())
                .containsExactly("Phone X(358162970481731)", "Radio S/N: AB1234");
        assertThat(found.get("NO_SELLING_PRICE").examples()).containsExactly("No price");
    }

    @Test
    void openingStockCorrectedHeavily() {
        for (int i = 0; i < 12; i++) {
            long p = seed.product(company.getId(), unitId, "O" + i, "Opened " + i, null);
            price(p);
            adjust(p, "OPENING_STOCK", now.minusDays(20));
            if (i < 10) {
                adjust(p, "COUNT_CORRECTION", now.minusDays(18));
            }
        }
        assertThat(found().get("OPENING_STOCK_CORRECTED").examples()).containsExactly("10 of 12 products");
        jdbc.update("UPDATE stock_movements SET occurred_at = occurred_at - INTERVAL '60 days' WHERE company_id = ?",
                company.getId());
        assertThat(found()).doesNotContainKey("OPENING_STOCK_CORRECTED");
    }

    @Test
    void people() {
        AppUser idle = member("purchrpt_idle");
        jdbc.update("UPDATE app_users SET created_at = now() - INTERVAL '8 days' WHERE id = ?", idle.getId());
        assertThat(found().get("NEVER_SIGNED_IN").examples()).containsExactly("purchrpt_idle");

        long goods = seed.product(company.getId(), unitId, "P1", "Soap", null);
        price(goods);
        for (int i = 0; i < 50; i++) {
            sell(goods, "100", "0", "60", now.minusDays(1));
        }
        receiveDirect(supplier1, priced("Rice"), "4", "50");
        assertThat(found().get("ONE_ACCOUNT_DOES_ALL").examples()).containsExactly("purchrpt_root");
        jdbc.update("UPDATE goods_receipts SET received_by = ? WHERE company_id = ?", clerk.getId(), company.getId());
        assertThat(found()).doesNotContainKey("ONE_ACCOUNT_DOES_ALL");
    }

    @Test
    void closeToThePlansLimit_isANote() {
        jdbc.update("INSERT INTO organisation_subscriptions (uid, organisation_id, plan_code, billing_cycle,"
                + " max_products_override, max_branches_override, max_companies_override)"
                + " VALUES (?, ?, 'BASIC', 'MONTHLY', 10, 2, 1)", uid(), org.getId());
        gate.evict(org.getId());
        try {
            for (int i = 0; i < 9; i++) {
                priced("Item " + i);
            }
            SetupCheckItemDto limit = found().get("PLAN_LIMIT");
            assertThat(limit.note()).isTrue();
            assertThat(limit.examples()).containsExactly("2 of 2 branches", "9 of 10 products");
        } finally {
            jdbc.update("DELETE FROM organisation_subscriptions WHERE organisation_id = ?", org.getId());
            gate.evict(org.getId());
        }
    }

    @Test
    void aPersonSeesOnlyWhatTheyMayPutRight_andNoOtherCompany() {
        product("No price");
        asClerk();
        assertThat(checks.check(company.getId())).as("the clerk may fix nothing").isEmpty();
        Company other = companies.save(new Company(org, "OTHR", "Other Co"));
        assertThatThrownBy(() -> checks.check(other.getId())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> checks.tenants()).isInstanceOf(NotFoundException.class);
    }

    @Test
    void theOperatorSeesEveryTenant() {
        product("No price");
        jdbc.update("UPDATE app_users SET last_login_at = now() WHERE id = ?", clerk.getId());
        Organisation twin = organisations.save(new Organisation("PurchRpt IT Org. Limited"));
        Organisation sameTin = organisations.save(new Organisation("Another name"));
        Company c = companies.save(new Company(sameTin, "TWIN", "Another name"));
        jdbc.update("UPDATE companies SET tax_id = '123-456-789' WHERE id = ?", c.getId());
        jdbc.update("UPDATE organisations SET created_at = now() - INTERVAL '30 days' WHERE id IN (?, ?)",
                org.getId(), twin.getId());

        Map<String, TenantHealthDto> all = checks.tenants().stream()
                .collect(Collectors.toMap(TenantHealthDto::organisationUid, Function.identity()));
        TenantHealthDto mine = all.get(org.getUid());
        assertThat(mine.openItems()).isEqualTo(1);
        assertThat(mine.lastSignInAt()).isNotNull();
        assertThat(mine.abandoned()).as("somebody signed in today").isFalse();
        assertThat(mine.possibleDuplicates()).containsExactlyInAnyOrder("PurchRpt IT Org. Limited", "Another name");
        assertThat(all.get(twin.getUid()).abandoned()).isTrue();
        assertThat(all.get(sameTin.getUid()).abandoned()).as("signed up today").isFalse();
    }

    private ProductDto priced(String name) {
        ProductDto p = product(name);
        price(jdbc.queryForObject("SELECT id FROM products WHERE uid = ?", Long.class, p.uid()));
        return p;
    }

    private void price(long productId) {
        jdbc.update("INSERT INTO price_lists (uid, company_id, code, name, currency) SELECT ?, ?, 'RETAIL', 'Retail', 'TZS'"
                + " WHERE NOT EXISTS (SELECT 1 FROM price_lists WHERE company_id = ?)", uid(), company.getId(),
                company.getId());
        jdbc.update("INSERT INTO product_prices (product_id, price_list_id, company_id, amount, currency)"
                + " SELECT ?, MIN(id), ?, 100, 'TZS' FROM price_lists WHERE company_id = ?", productId,
                company.getId(), company.getId());
    }

    private void adjust(long productId, String reason, OffsetDateTime at) {
        seed.movement(company.getId(), branchA.getId(), locationId, productId, "ADJUSTMENT", BigDecimal.ONE, at,
                BigDecimal.TEN, BigDecimal.TEN, null);
        jdbc.update("UPDATE stock_movements SET reason_code = ? WHERE product_id = ? AND occurred_at = ?",
                reason, productId, at);
    }

    private AppUser member(String username) {
        AppUser u = new AppUser(username, passwordEncoder.encode("PurchRpt@1!Xx"), username);
        u.setOrganisationId(org.getId());
        AppUser saved = users.save(u);
        testData.seedMembership(saved.getUid(), company.getUid());
        return saved;
    }
}
