package com.erp.modules.products.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.products.domain.dto.ChangedPricesDto;
import com.erp.modules.products.domain.dto.CreatePriceListRequest;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.CreateUnitOfMeasureRequest;
import com.erp.modules.products.domain.dto.MassPriceChangeRequest;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.SetBranchMenuRequest;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.enums.MassPriceChangeType;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.sales.service.ProductLabelService;
import com.erp.platform.common.money.MoneyDto;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** "Price changed since" for shelf labels (#493): only a change to the price the till charges counts. */
class ChangedPriceQueryIT extends PostgresIntegrationTest {

    @Autowired private ChangedPriceQuery changedPrices;
    @Autowired private ProductLabelService labels;
    @Autowired private ProductService productService;
    @Autowired private PriceListService priceListService;
    @Autowired private PriceMassChangeService massChange;
    @Autowired private UnitOfMeasureService unitService;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;
    @Autowired private CompanyCalendar calendar;
    @Autowired private JdbcTemplate jdbc;

    private Organisation org;
    private Company company;
    private Branch town;
    private Branch market;
    private Long rootId;
    private String retail;
    private String wholesale;
    private ProductDto rice;
    private ProductDto sugar;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        org = organisations.save(new Organisation("Changed Price Org"));
        company = companies.save(new Company(org, "CHPR", "Changed Price Co"));
        town = branches.save(new Branch(company, "CP-TWN", "Town"));
        market = branches.save(new Branch(company, "CP-MKT", "Market"));
        AppUser root = new AppUser("chpr_root", passwordEncoder.encode("RootPass1!"), "Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        rootId = users.save(root).getId();
        at(company, town);

        retail = list(company, "RETAIL");
        priceListService.setDefaultByUid(retail);
        wholesale = list(company, "WHOLESALE");
        String unit = unit(company);
        rice = product(company, unit, "Rice");
        sugar = product(company, unit, "Sugar");
        for (ProductDto p : List.of(rice, sugar)) {
            price(p, retail, "1000");
            price(p, wholesale, "900");
        }
        today = calendar.today(company.getId());
        everythingSoFarWasLongAgo();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
        testData.clearAll();
    }

    @Test
    void aChangedPrice_isListed_andAnUnchangedOneIsNot() {
        price(rice, retail, "1200");
        price(sugar, retail, "1000.00");   // Product Master sends every price again on each save

        assertThat(changed()).containsExactly(rice.id());
        assertThat(labels.rows(company.getId(), changed()).get(0).price()).startsWith("TZS 1,200");
        assertThat(changedPrices.changedSince(company.getId(), today.minusDays(60), null, 500)
                .productIds()).containsExactly(rice.id(), sugar.id());
    }

    @Test
    void anotherPriceList_doesNotCount_butAMassChangeOnTheTillsListDoes() {
        massChange(wholesale);
        assertThat(changed()).isEmpty();
        massChange(retail);
        assertThat(changed()).containsExactly(rice.id(), sugar.id());
    }

    @Test
    void aBranchPrice_countsAtThatBranchOnly_andHidesACompanyPriceChangeThere() {
        branchMenu(rice, market, true, "1100", null);
        assertThat(changed()).isEmpty();
        at(company, market);
        assertThat(changed()).containsExactly(rice.id());
        assertThat(labels.rows(company.getId(), changed()).get(0).price()).startsWith("TZS 1,100");

        everythingSoFarWasLongAgo();
        price(rice, retail, "1300");
        assertThat(changed()).isEmpty();           // Market still charges 1,100
        at(company, town);
        assertThat(changed()).containsExactly(rice.id());

        at(company, market);
        branchMenu(rice, market, null, null, true);   // back to the company price
        assertThat(changed()).containsExactly(rice.id());
    }

    @Test
    void anItemNotSoldAtTheBranch_isLeftOut() {
        branchMenu(rice, market, false, null, null);
        price(rice, retail, "1300");
        assertThat(changed()).containsExactly(rice.id());
        at(company, market);
        assertThat(changed()).isEmpty();
    }

    @Test
    void aRemovedPrice_aNewDefaultList_andAStartingPrice_areListed() {
        productService.removePrice(rice.uid(), wholesale, null);
        assertThat(changed()).isEmpty();           // the till never used it
        productService.removePrice(sugar.uid(), retail, null);
        assertThat(changed()).containsExactly(sugar.id());   // now priced by the other list

        price(rice, wholesale, "900");
        everythingSoFarWasLongAgo();
        priceListService.setDefaultByUid(wholesale);
        assertThat(changed()).contains(rice.id());

        everythingSoFarWasLongAgo();
        assertThat(changed()).isEmpty();
        jdbc.update("UPDATE product_prices SET effective_from = ? WHERE product_id = ? AND price_list_id ="
                + " (SELECT id FROM price_lists WHERE uid = ?)", today, rice.id(), wholesale);
        assertThat(changed()).containsExactly(rice.id());
    }

    @Test
    void anotherCompany_isNeverSeen() {
        Company other = companies.save(new Company(org, "CHPO", "Other Co"));
        Branch otherBranch = branches.save(new Branch(other, "CP-OTH", "Other"));
        at(other, otherBranch);
        String otherList = list(other, "RETAIL");
        ProductDto theirs = product(other, unit(other), "Rice");
        price(theirs, otherList, "5000");
        assertThat(changedPrices.changedSince(other.getId(), today, null, 500).productIds())
                .containsExactly(theirs.id());

        at(company, town);
        price(rice, retail, "1200");
        assertThat(changed()).containsExactly(rice.id());
        assertThatThrownBy(() -> changedPrices.changedSince(other.getId(), today, null, 500))
                .hasMessageContaining("Switch to a branch of that company");
        // An ordinary user of this company may not ask about the other at all.
        RequestContext.set(new RequestContext.Principal(
                rootId + 1000, "clerk", false, company.getId(), town.getId(), null, org.getId()));
        assertThatThrownBy(() -> changedPrices.changedSince(other.getId(), today, null, 500))
                .isInstanceOf(com.erp.platform.common.api.ForbiddenException.class);
    }

    @Test
    void aLongList_comesInParts_andAFutureDateIsRefused() {
        massChange(retail);
        ChangedPricesDto first = changedPrices.changedSince(company.getId(), today, null, 1);
        assertThat(first.productIds()).containsExactly(rice.id());
        ChangedPricesDto rest =
                changedPrices.changedSince(company.getId(), today, first.nextAfterId(), 1);
        assertThat(rest.productIds()).containsExactly(sugar.id());
        assertThat(rest.nextAfterId()).isNull();
        assertThatThrownBy(() -> changedPrices.changedSince(company.getId(), today.plusDays(1), null, 1))
                .hasMessage("Choose today or an earlier date.");
    }

    // -------------------------------------------------------------------------

    private List<Long> changed() {
        return changedPrices.changedSince(company.getId(), today, null, 500).productIds();
    }

    private void everythingSoFarWasLongAgo() {
        jdbc.update("UPDATE product_prices SET created_at = created_at - INTERVAL '30 days',"
                + " updated_at = updated_at - INTERVAL '30 days'");
        jdbc.update("UPDATE audit_logs SET at = at - INTERVAL '30 days'");
    }

    private void at(Company c, Branch b) {
        RequestContext.set(new RequestContext.Principal(
                rootId, "chpr_root", true, c.getId(), b.getId(), null, org.getId()));
    }

    private String list(Company c, String code) {
        return priceListService.create(new CreatePriceListRequest(c.getUid(), code, code)).uid();
    }

    private String unit(Company c) {
        return unitService.create(new CreateUnitOfMeasureRequest(c.getUid(), "PCS", "Pieces")).uid();
    }

    private ProductDto product(Company c, String unitUid, String name) {
        return productService.create(new CreateProductRequest(c.getUid(), null, name, null,
                ProductType.GOODS, true, true, unitUid, null, VatStatus.EXEMPT,
                null, null, null, null, null, null, null, null, null));
    }

    private void price(ProductDto p, String listUid, String amount) {
        productService.setPrice(p.uid(), new SetProductPriceRequest(listUid, new MoneyDto(amount, "TZS")));
    }

    private void massChange(String listUid) {
        massChange.apply(new MassPriceChangeRequest(listUid, MassPriceChangeType.PERCENT,
                BigDecimal.TEN, null, false));
    }

    private void branchMenu(ProductDto p, Branch b, Boolean soldHere, String amount, Boolean clear) {
        productService.setBranchMenu(p.uid(), new SetBranchMenuRequest(b.getUid(), soldHere,
                amount == null ? null : new BigDecimal(amount), clear));
    }
}
