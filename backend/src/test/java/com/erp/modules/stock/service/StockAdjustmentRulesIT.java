package com.erp.modules.stock.service;

import static com.erp.support.TenantFixtures.inOrganisation;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.domain.entity.Permission;
import com.erp.modules.iam.domain.entity.Role;
import com.erp.modules.iam.domain.dto.GrantRoleRequest;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.CreateUnitOfMeasureRequest;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.UnitOfMeasureDto;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.products.service.UnitOfMeasureService;
import com.erp.modules.stock.domain.dto.AdjustStockRequest;
import com.erp.modules.stock.domain.dto.AdjustmentReasonDto;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.domain.enums.AdjustmentReason;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.platform.bulk.ImportContext;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportRow;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** ADR-0084 C-1: which reasons may move stock, which way, and who may use them. */
class StockAdjustmentRulesIT extends PostgresIntegrationTest {

    @Autowired private StockImportHandler handler;
    @Autowired private com.erp.modules.gl.service.ChartOfAccountService chartOfAccountService;
    @Autowired private com.erp.modules.gl.service.FiscalCalendarService fiscalCalendarService;
    @Autowired private com.erp.modules.gl.service.GlConfigService glConfigService;
    @Autowired private com.erp.modules.ap.service.ApGlSeeder apGlSeeder;
    @Autowired private StockService stockService;
    @Autowired private ProductService productService;
    @Autowired private UnitOfMeasureService unitService;
    @Autowired private StockOnHandRepository onHands;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;
    @Autowired private com.erp.modules.iam.repository.PermissionRepository permissions;
    @Autowired private com.erp.modules.iam.repository.RoleRepository roles;
    @Autowired private com.erp.modules.iam.service.UserRoleService userRoleService;
    @Autowired private com.erp.platform.security.PermissionResolver permissionResolver;
    @Autowired private JdbcTemplate jdbc;

    private Company companyA;
    private Branch branchA;
    private Long rootId;
    private String pcsUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        Organisation org = organisations.save(new Organisation("Stock Import Org"));
        companyA = companies.save(new Company(org, "SARC", "Stock Import Co"));
        branchA = branches.save(new Branch(companyA, "AR-A1", "SI Branch"));

        AppUser root = new AppUser("ar_root", passwordEncoder.encode("RootPass1!"), "SI Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root = users.save(root);
        rootId = root.getId();
        asRoot();

        // Chart of accounts + fiscal year + gl_configs: the Unit Cost column posts a real opening
        // valuation journal (DR Inventory / CR Opening Balance Equity), so this fixture now needs a
        // company that could actually post. The quantity-only tests never did — an adjustment with
        // no average cost skips the GL leg entirely, which is the gap the column closes.
        chartOfAccountService.seedDefaults(companyA.getId());
        fiscalCalendarService.seedCurrentYear(companyA.getId());
        glConfigService.seedDefaults(companyA.getId());
        apGlSeeder.seedDefaults(companyA.getId()); // OPENING_BALANCE_EQUITY (3100) — the credit leg

        UnitOfMeasureDto pcs = unitService.create(
                new CreateUnitOfMeasureRequest(companyA.getUid(), "PCS", "Pieces"));
        pcsUid = pcs.uid();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void lossDecrease_isSentToWriteOffs_evenForRoot() {
        ProductDto p = product("Soap", false);
        adjust(p, "10", AdjustmentReason.COUNT_CORRECTION);

        for (AdjustmentReason loss : List.of(AdjustmentReason.DAMAGE, AdjustmentReason.EXPIRY,
                AdjustmentReason.SHRINKAGE, AdjustmentReason.OTHER)) {
            assertThatThrownBy(() -> adjust(p, "-1", loss)).as(loss.name())
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Write-offs");
        }
        assertThat(onHand(p)).isEqualByComparingTo("10");
    }

    @Test
    void openingStock_cannotDecrease_andPostsToOpeningBalanceEquity() {
        ProductDto p = product("Rice", false);
        adjust(p, "4", AdjustmentReason.COUNT_CORRECTION);
        handler.process(companyA.getId(), row("Product Code", p.code(), "Unit Cost", "500"),
                ImportMode.COMMIT, new ImportContext());
        BigDecimal equity = net("3100");
        BigDecimal stock = net("1300");

        adjust(p, "6", AdjustmentReason.OPENING_STOCK);

        assertThat(net("3100").subtract(equity)).as("credit to opening equity")
                .isEqualByComparingTo("-3000");
        assertThat(net("1300").subtract(stock)).isEqualByComparingTo("3000");
        assertThatThrownBy(() -> adjust(p, "-1", AdjustmentReason.OPENING_STOCK))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("can only be added");
    }

    @Test
    void corrections_needTheStockCountPermission_onTheScreenAndTheImport() {
        ProductDto p = product("Sugar", false);
        adjust(p, "10", AdjustmentReason.COUNT_CORRECTION);
        asUserWith("AR_STORE", "STOCK.ADJUST", "STOCK.IMPORT");

        assertThatThrownBy(() -> adjust(p, "-1", AdjustmentReason.COUNT_CORRECTION))
                .isInstanceOf(ForbiddenException.class).hasMessageContaining("stock counts");
        assertThatThrownBy(() -> adjust(p, "1", AdjustmentReason.RECEIPT_CORRECTION))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> importLevel(p, "8", null)).isInstanceOf(ForbiddenException.class);
        assertThat(onHand(p)).isEqualByComparingTo("10");

        asUserWith("AR_COUNTER", "STOCK.ADJUST", "STOCK.IMPORT", "STOCK.COUNT.POST");
        adjust(p, "-1", AdjustmentReason.COUNT_CORRECTION);
        importLevel(p, "8", null);
        assertThat(onHand(p)).isEqualByComparingTo("8");
    }

    @Test
    void import_followsTheSameRules() {
        ProductDto p = product("Flour", false);
        importLevel(p, "10", "OPENING_STOCK");
        assertThat(onHand(p)).isEqualByComparingTo("10");

        assertThatThrownBy(() -> importLevel(p, "7", "DAMAGE"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Write-offs");
        assertThatThrownBy(() -> importLevel(p, "7", "OPENING_STOCK"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("can only be added");
        assertThat(onHand(p)).isEqualByComparingTo("10");
    }

    @Test
    void serialTrackedLoss_staysHere_butNeedsTheStockCountPermission() {
        ProductDto phone = product("Phone", true);
        adjustUnits(phone, "2", AdjustmentReason.COUNT_CORRECTION, "SN-1", "SN-2");

        asUserWith("AR_STORE2", "STOCK.ADJUST");
        assertThatThrownBy(() -> adjustUnits(phone, "-1", AdjustmentReason.DAMAGE, "SN-1"))
                .isInstanceOf(ForbiddenException.class);

        asUserWith("AR_COUNTER2", "STOCK.ADJUST", "STOCK.COUNT.POST");
        adjustUnits(phone, "-1", AdjustmentReason.DAMAGE, "SN-1");
        assertThat(onHand(phone)).isEqualByComparingTo("1");
    }

    @Test
    void reasons_listOnlyWhatTheCallerMayUse() {
        assertThat(stockService.adjustmentReasons(false)).contains(
                new AdjustmentReasonDto("COUNT_CORRECTION", true, true),
                new AdjustmentReasonDto("OPENING_STOCK", true, false),
                new AdjustmentReasonDto("DAMAGE", true, false));

        asUserWith("AR_STORE3", "STOCK.ADJUST");
        assertThat(stockService.adjustmentReasons(false))
                .noneMatch(AdjustmentReasonDto::allowDecrease)
                .extracting(AdjustmentReasonDto::code)
                .contains("OPENING_STOCK", "SHRINKAGE")
                .doesNotContain("COUNT_CORRECTION", "RECEIPT_CORRECTION");
    }

    // -----------------------------------------------------------------------

    private void adjust(ProductDto p, String qty, AdjustmentReason reason) {
        stockService.adjust(new AdjustStockRequest(p.uid(), new BigDecimal(qty), reason, null,
                null, null, null));
    }

    private void adjustUnits(ProductDto p, String qty, AdjustmentReason reason, String... serials) {
        stockService.adjust(new AdjustStockRequest(p.uid(), new BigDecimal(qty), reason, null,
                null, null, null, null, List.of(serials)));
    }

    private void importLevel(ProductDto p, String qty, String reason) {
        handler.process(companyA.getId(), reason == null
                        ? row("Product Code", p.code(), "New On-Hand Qty", qty)
                        : row("Product Code", p.code(), "New On-Hand Qty", qty, "Reason", reason),
                ImportMode.COMMIT, new ImportContext());
    }

    private ProductDto product(String name, boolean serialTracked) {
        ProductDto p = productService.create(new CreateProductRequest(
                companyA.getUid(), null, name, null, ProductType.GOODS, true, true, pcsUid,
                null, VatStatus.STANDARD, null, null, null, null, null, null, null, null, null));
        if (serialTracked) {
            jdbc.update("UPDATE products SET serial_tracked = true WHERE id = ?", p.id());
        }
        return p;
    }

    private BigDecimal onHand(ProductDto p) {
        return onHands.findAllByCompanyIdAndBranchIdAndProductId(
                        companyA.getId(), branchA.getId(), p.id()).stream()
                .map(StockOnHand::getQuantity).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Debits less credits on one account. */
    private BigDecimal net(String accountCode) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(l.debit_amount - l.credit_amount), 0) "
                + "FROM journal_lines l JOIN chart_of_accounts a ON a.id = l.account_id "
                + "WHERE a.company_id = ? AND a.account_code = ?", BigDecimal.class,
                companyA.getId(), accountCode);
    }

    private void asRoot() {
        RequestContext.set(new RequestContext.Principal(
                rootId, "ar_root", true, companyA.getId(), branchA.getId(), null));
    }

    private void asUserWith(String code, String... permissionCodes) {
        asRoot();
        AppUser user = users.save(inOrganisation(new AppUser(code.toLowerCase(),
                passwordEncoder.encode("ClerkPass1!"), code), companyA.getOrganisation().getId()));
        Set<Permission> granted = new HashSet<>();
        for (String p : permissionCodes) {
            granted.add(permissions.findByCode(p).orElseThrow());
        }
        Role role = new Role(code, code);
        role.setPermissions(granted);
        role = roles.save(role);
        testData.seedMembership(user.getUid(), companyA.getUid());
        userRoleService.grant(new GrantRoleRequest(
                user.getUid(), role.getUid(), companyA.getUid(), null));
        permissionResolver.invalidate();
        RequestContext.set(new RequestContext.Principal(
                user.getId(), user.getUsername(), false, companyA.getId(), branchA.getId(), null));
    }

    private static ImportRow row(String... kv) {
        Map<String, String> cells = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            cells.put(kv[i], kv[i + 1]);
        }
        return new ImportRow(2, cells);
    }
}
