package com.erp.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.repository.GlConfigRepository;
import com.erp.modules.gl.repository.JournalLineRepository;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.UserBranch;
import com.erp.modules.stock.service.InventoryGlSeeder;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * A kitchen (ADR-0085 B): tomatoes and onions with a cost, a cook with the shipped KITCHEN role and a
 * branch manager with the shipped BRANCH_MANAGER role, neither of them root.
 */
public abstract class KitchenTestBase extends ReportQueryTestBase {

    @Autowired protected ChartOfAccountService chartOfAccountService;
    @Autowired protected FiscalCalendarService fiscalCalendarService;
    @Autowired protected GlConfigService glConfigService;
    @Autowired protected GlConfigRepository glConfigRepo;
    @Autowired protected JournalLineRepository journalLines;
    @Autowired protected InventoryGlSeeder inventoryGlSeeder;

    protected long companyId;
    protected long kg;
    protected long store;
    protected long tomato;
    protected long onion;
    protected AppUser cook;
    protected AppUser manager;

    @BeforeEach
    void setUpKitchen() {
        companyId = company.getId();
        kg = seed.unit(companyId, "KG");
        store = seed.location(companyId, ownBranch.getId(), "STORE");
        jdbc.update("UPDATE stock_locations SET is_default = true WHERE id = ?", store);
        chartOfAccountService.seedDefaults(companyId);
        fiscalCalendarService.seedCurrentYear(companyId);
        glConfigService.seedDefaults(companyId);
        inventoryGlSeeder.seedDefaults(companyId);
        tomato = ingredient("TOMATO", "Tomato", "10", "100");
        onion = ingredient("ONION", "Onion", "4", "50.3333");
        cook = member("k_cook", "Cook", "KITCHEN");
        manager = member("k_manager", "Manager", "BRANCH_MANAGER");
        asRoot();
    }

    protected long ingredient(String code, String name, String quantity, String cost) {
        long id = seed.product(companyId, kg, code, name, null);
        BigDecimal value = cost == null ? null : bd(quantity).multiply(bd(cost))
                .setScale(4, java.math.RoundingMode.HALF_UP);
        seed.onHand(companyId, ownBranch.getId(), store, id, bd(quantity), value,
                cost == null ? null : bd(cost), null, null);
        return id;
    }

    protected void component(long dish, long part, String quantity, String yield) {
        jdbc.update("INSERT INTO product_components (composed_product_id, component_product_id, "
                + "quantity, yield_percent) VALUES (?, ?, ?, ?)", dish, part, bd(quantity), bd(yield));
    }

    /** Someone with one shipped role, at this branch only. */
    protected AppUser member(String username, String name, String role) {
        AppUser u = new AppUser(username, passwordEncoder.encode("K1tchen@Pass!"), name);
        u.setOrganisationId(org.getId());
        u = users.save(u);
        testData.seedMembership(u.getUid(), company.getUid());
        userBranches.save(new UserBranch(u.getId(), ownBranch, root.getId()));
        assertThat(jdbc.update("""
                INSERT INTO user_role (uid, user_id, role_id, company_id, branch_id, granted_at,
                                       granted_by, version)
                SELECT ?, ?, r.id, ?, ?, now(), ?, 0 FROM roles r
                WHERE r.code = ? AND r.organisation_id IS NULL""",
                "UR-" + username, u.getId(), companyId, ownBranch.getId(), root.getId(), role)).isEqualTo(1);
        return u;
    }

    protected void as(AppUser user) {
        RequestContext.set(new RequestContext.Principal(user.getId(), user.getUsername(), false,
                companyId, ownBranch.getId(), null, org.getId()));
    }

    protected String uid(long productId) {
        return seed.uidOf("products", productId);
    }

    protected String storeUid() {
        return seed.uidOf("stock_locations", store);
    }

    protected BigDecimal onHand(long productId) {
        return jdbc.queryForObject("SELECT COALESCE(sum(quantity), 0) FROM stock_on_hand "
                + "WHERE product_id = ?", BigDecimal.class, productId);
    }

    protected BigDecimal valueOf(long productId) {
        return jdbc.queryForObject("SELECT COALESCE(sum(on_hand_value), 0) FROM stock_on_hand "
                + "WHERE product_id = ?", BigDecimal.class, productId);
    }

    protected BigDecimal avgOf(long productId) {
        return jdbc.queryForObject("SELECT max(avg_cost) FROM stock_on_hand WHERE product_id = ?",
                BigDecimal.class, productId);
    }

    protected BigDecimal totalStockValue() {
        return jdbc.queryForObject("SELECT sum(on_hand_value) FROM stock_on_hand WHERE company_id = ?",
                BigDecimal.class, companyId);
    }

    protected BigDecimal balance(GlConfigKey key) {
        return glConfigRepo.findByCompanyIdAndConfigKey(companyId, key)
                .map(c -> journalLines.accountBalance(companyId, c.getAccountId()))
                .orElse(BigDecimal.ZERO);
    }

    protected long journalCount() {
        return jdbc.queryForObject("SELECT count(*) FROM journal_entries", Long.class);
    }

    protected List<String> lots(long productId) {
        return jdbc.queryForList("SELECT lot_number || '=' || trim_scale(qty_on_hand) "
                + "FROM stock_batches WHERE product_id = ? ORDER BY lot_number", String.class,
                productId);
    }

    protected static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
