package com.erp.modules.products.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.erp.modules.iam.domain.dto.GrantRoleRequest;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.domain.entity.Role;
import com.erp.modules.iam.domain.entity.UserBranch;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.iam.repository.PermissionRepository;
import com.erp.modules.iam.repository.RoleRepository;
import com.erp.modules.iam.repository.UserBranchRepository;
import com.erp.modules.iam.service.UserRoleService;
import com.erp.platform.common.money.MoneyDto;
import com.erp.modules.products.domain.dto.AddBarcodeRequest;
import com.erp.modules.products.domain.dto.CreateBulkPackRequest;
import com.erp.modules.products.domain.dto.CreatePriceListRequest;
import com.erp.modules.products.domain.dto.CreateProductAttributeRequest;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.CreateUnitOfMeasureRequest;
import com.erp.modules.products.domain.dto.CreateVariantGroupRequest;
import com.erp.modules.products.domain.dto.GenerateVariantsRequest;
import com.erp.modules.products.domain.dto.LinkVariantRequest;
import com.erp.modules.products.domain.dto.PosCatalogueItemDto;
import com.erp.modules.products.domain.dto.ProductAttributeDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.SaveAttributeValueRequest;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.dto.UnitOfMeasureDto;
import com.erp.modules.products.domain.dto.UpdateProductRequest;
import com.erp.modules.products.domain.dto.UpdateVariantGridRequest;
import com.erp.modules.products.domain.dto.UpdateVariantGroupRequest;
import com.erp.modules.products.domain.dto.VariantAttributeDto;
import com.erp.modules.products.domain.dto.VariantGroupDto;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.repository.ProductBarcodeRepository;
import com.erp.modules.products.repository.ProductBranchRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.subscription.domain.entity.OrganisationSubscription;
import com.erp.modules.subscription.domain.enums.BillingCycle;
import com.erp.modules.subscription.domain.enums.PlanCode;
import com.erp.modules.subscription.repository.OrganisationSubscriptionRepository;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.jwt.JwtService;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Variant groups end to end on Postgres (#489, ADR-0079). */
@AutoConfigureMockMvc
class ProductVariantIT extends PostgresIntegrationTest {

    @Autowired private ProductVariantService variants;
    @Autowired private ProductAttributeService attributes;
    @Autowired private ProductService productService;
    @Autowired private PosLookupService posLookup;
    @Autowired private UnitOfMeasureService units;
    @Autowired private PriceListService priceLists;
    @Autowired private ProductRepository products;
    @Autowired private ProductBranchRepository productBranches;
    @Autowired private ProductBarcodeRepository barcodes;
    @Autowired private OrganisationSubscriptionRepository subscriptions;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private UserBranchRepository userBranches;
    @Autowired private RoleRepository roles;
    @Autowired private PermissionRepository permissions;
    @Autowired private UserRoleService userRoles;
    @Autowired private PermissionResolver permissionResolver;
    @Autowired private JwtService jwt;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;
    @Autowired private EntityManagerFactory emf;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;

    private Organisation org;
    private Company company;
    private Branch branch;
    private Branch otherBranch;
    private AppUser root;
    private UnitOfMeasureDto pcs;
    private String retail;
    private ProductAttributeDto storage;
    private ProductAttributeDto colour;
    private VariantGroupDto phone;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        permissionResolver.invalidate();
        org = organisations.save(new Organisation("Variant Org"));
        company = companies.save(new Company(org, "VAR", "Variant Co"));
        branch = branches.save(new Branch(company, "VAR-1", "One"));
        otherBranch = branches.save(new Branch(company, "VAR-2", "Two"));
        root = new AppUser("variant_root", passwordEncoder.encode("RootPass1!"), "Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root = users.save(root);
        asRoot();
        pcs = units.create(new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Piece"));
        retail = priceLists.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();
        storage = attribute(company, "Storage", "64GB", "128GB");
        colour = attribute(company, "Colour", "Black", "Blue");
        phone = variants.create(new CreateVariantGroupRequest(company.getUid(), "Phone X",
                List.of(storage.uid(), colour.uid())));
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
        testData.clearAll();
    }

    // ---- generate -------------------------------------------------------------------------

    @Test
    void twoByTwo_makesFourOrdinaryProducts_eachWithItsOwnCodeAndPrice() {
        VariantGroupDto made = generateFour();

        assertThat(made.variantCount()).isEqualTo(4);
        assertThat(made.variants()).extracting(VariantGroupDto.Variant::name).containsExactly(
                "Phone X 64GB Black", "Phone X 64GB Blue",
                "Phone X 128GB Black", "Phone X 128GB Blue");
        assertThat(made.variants()).extracting(VariantGroupDto.Variant::code)
                .doesNotContainNull().doesNotHaveDuplicates();
        assertThat(made.variants()).extracting(v -> new BigDecimal(v.prices().get(0).price().amount())
                .intValue()).containsExactly(100, 200, 300, 400);
        assertThat(made.variants()).allSatisfy(v -> {
            ProductDto p = productService.getByUid(v.productUid());
            assertThat(p.sellable()).isTrue();
            assertThat(p.stockable()).isTrue();
        });
    }

    @Test
    void aGivenNameCodeAndBarcodeAreKept() {
        VariantGroupDto made = generate(new GenerateVariantsRequest.Row(
                pick("64GB", "Black"), "Phone X small", "PX-S", null, " 6001234567892 "));

        VariantGroupDto.Variant v = made.variants().get(0);
        assertThat(v.name()).isEqualTo("Phone X small");
        assertThat(v.code()).isEqualTo("PX-S");
        assertThat(v.barcode()).isEqualTo("6001234567892");
    }

    @Test
    void copying_takesSettingsPacksAndMenu_butNoPriceOrBarcode() {
        UnitOfMeasureDto box = units.create(
                new CreateUnitOfMeasureRequest(company.getUid(), "BOX", "Box"));
        ProductDto source = productService.create(new CreateProductRequest(company.getUid(), null,
                "Old phone", null, ProductType.GOODS, true, true, pcs.uid(), null, null, null, null,
                null, null, null, null, null, null, null, "Phones", "Acme", null, null, null, null,
                null, true, null, branch.getUid(), 12, null));
        productService.addBulkPack(source.uid(),
                new CreateBulkPackRequest(box.uid(), new BigDecimal("10")));
        productService.addBarcode(source.uid(), new AddBarcodeRequest("111", true));

        VariantGroupDto made = variants.generate(phone.uid(), new GenerateVariantsRequest(
                source.uid(), null, null, null, List.of(row("64GB", "Black", null))));

        ProductDto p = productService.getByUid(made.variants().get(0).productUid());
        assertThat(p.category()).isEqualTo("Phones");
        assertThat(p.brand()).isEqualTo("Acme");
        assertThat(p.serialTracked()).isTrue();
        assertThat(p.warrantyMonths()).isEqualTo(12);
        assertThat(productService.listBulkPacks(p.uid())).hasSize(1);
        assertThat(productBranches.findByProductId(p.id()))
                .extracting(b -> b.getBranchId()).containsExactly(branch.getId());
        assertThat(made.variants().get(0).prices()).isEmpty();
        assertThat(made.variants().get(0).barcode()).isNull();
    }

    @Test
    void theSameCombinationTwiceIsRefused_andNothingIsCreated() {
        generate(row("64GB", "Black", null));
        long before = products.count();

        assertThatThrownBy(() -> generate(row("64GB", "Blue", null), row("64GB", "Black", null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Phone X 64GB Black is already in this group");
        assertThat(products.count()).isEqualTo(before);
    }

    @Test
    void aColourAddedLaterCanBeGenerated_andSortsAfterTheOthers() {
        generateFour();
        colour = attributes.addValue(colour.uid(), new SaveAttributeValueRequest("Red", null, null));

        VariantGroupDto made = generate(row("64GB", "Red", null));

        assertThat(made.variants()).extracting(VariantGroupDto.Variant::name)
                .startsWith("Phone X 64GB Black", "Phone X 64GB Blue", "Phone X 64GB Red")
                .hasSize(5);
    }

    @Test
    void aValueForEveryAttributeIsNeeded() {
        assertThatThrownBy(() -> generate(new GenerateVariantsRequest.Row(
                List.of(value(storage, "64GB")), null, null, null, null)))
                .hasMessageContaining("Choose one value for each attribute");
        assertThatThrownBy(() -> generate(new GenerateVariantsRequest.Row(
                List.of(value(storage, "64GB"), value(storage, "128GB")), null, null, null, null)))
                .hasMessageContaining("Choose one value for each attribute");
        assertThat(products.count()).isZero();
    }

    @Test
    void anArchivedValueOrGroupTakesNoNewVariants() {
        attributes.updateValue(value(colour, "Blue"),
                new SaveAttributeValueRequest("Blue", null, MasterStatus.ARCHIVED));
        assertThatThrownBy(() -> generate(row("64GB", "Blue", null)))
                .hasMessageContaining("Blue is no longer in use");

        variants.update(phone.uid(), new UpdateVariantGroupRequest("Phone X", MasterStatus.ARCHIVED));
        assertThatThrownBy(() -> generate(row("64GB", "Black", null)))
                .hasMessageContaining("archived");
    }

    @Test
    void thePlansProductLimitStopsThemAll() {
        OrganisationSubscription plan =
                new OrganisationSubscription(org.getId(), PlanCode.BASIC, root.getId());
        plan.changeTerms(PlanCode.BASIC, false, false, false, BillingCycle.MONTHLY, null, null, 7, 7,
                null, null, null, null, 2, null, root.getId());
        subscriptions.save(plan);

        assertThatThrownBy(this::generateFour).isInstanceOf(ConflictException.class);

        assertThat(products.count()).isZero();
        assertThat(variants.get(phone.uid()).variants()).isEmpty();
    }

    // ---- link, unlink, rename ---------------------------------------------------------------

    @Test
    void linkingAnExistingProduct_changesNothingOnIt_andUnlinkingLeavesItOnSale() {
        ProductDto old = productService.getByUid(plain("Phone X black small").uid());

        VariantGroupDto linked = variants.link(phone.uid(),
                new LinkVariantRequest(old.uid(), pick("64GB", "Black")));

        assertThat(linked.variants()).extracting(VariantGroupDto.Variant::productUid)
                .containsExactly(old.uid());
        assertThat(productService.getByUid(old.uid())).isEqualTo(old);
        assertThatThrownBy(() -> variants.link(phone.uid(),
                new LinkVariantRequest(old.uid(), pick("64GB", "Blue"))))
                .isInstanceOf(ConflictException.class);

        assertThat(variants.unlink(phone.uid(), old.uid()).variants()).isEmpty();
        assertThat(productService.getByUid(old.uid())).isEqualTo(old);
        // The combination is free again.
        assertThat(generate(row("64GB", "Black", null)).variants()).hasSize(1);
    }

    @Test
    void renamingAValueOrTheGroupLeavesProductNamesAlone() {
        generate(row("64GB", "Black", null));

        attributes.updateValue(value(colour, "Black"),
                new SaveAttributeValueRequest("Midnight", null, null));
        VariantGroupDto after = variants.update(phone.uid(),
                new UpdateVariantGroupRequest("Phone X 2026", null));

        assertThat(after.name()).isEqualTo("Phone X 2026");
        assertThat(after.variants().get(0).name()).isEqualTo("Phone X 64GB Black");
        assertThat(after.variants().get(0).attributes()).extracting(VariantAttributeDto::value)
                .containsExactly("64GB", "Midnight");
    }

    @Test
    void namesAreUniqueWhateverTheCase() {
        assertThatThrownBy(() -> attribute(company, "COLOUR")).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> attributes.addValue(colour.uid(),
                new SaveAttributeValueRequest(" black", null, null)))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> variants.create(new CreateVariantGroupRequest(company.getUid(),
                "phone x", List.of(colour.uid())))).isInstanceOf(ConflictException.class);
    }

    // ---- grid -------------------------------------------------------------------------------

    @Test
    void theGridSetsPricesAndBarcodesTogether_orNotAtAll() {
        List<VariantGroupDto.Variant> v = generateFour().variants();

        VariantGroupDto saved = variants.updateGrid(phone.uid(), new UpdateVariantGridRequest(
                retail, null, List.of(
                        gridRow(v.get(0), "900", "5550001", null),
                        gridRow(v.get(1), "900", null, true))));

        assertThat(saved.variants().get(0).barcode()).isEqualTo("5550001");
        assertThat(saved.variants().get(1).barcode()).isNotBlank();
        assertThat(saved.variants()).extracting(x -> new BigDecimal(x.prices().get(0).price().amount())
                .intValue()).containsExactly(900, 900, 300, 400);

        assertThatThrownBy(() -> variants.updateGrid(phone.uid(), new UpdateVariantGridRequest(
                retail, null, List.of(gridRow(v.get(2), "950", null, null),
                        gridRow(v.get(3), "950", "5550001", null)))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already used by Phone X 64GB Black");
        assertThat(new BigDecimal(variants.get(phone.uid()).variants().get(2).prices().get(0).price()
                .amount())).isEqualByComparingTo("300");
        assertThatThrownBy(() -> variants.updateGrid(phone.uid(), new UpdateVariantGridRequest(
                retail, null, List.of(gridRow(v.get(0), null, "5550009", null)))))
                .hasMessageContaining("already has a barcode");
        assertThat(barcodes.count()).isEqualTo(2);
    }

    // ---- the lists that already existed -------------------------------------------------------

    @Test
    void aPriceKeepsItsCurrency_andANewOneTakesTheLists() {
        String export = priceLists.create(new CreatePriceListRequest(company.getUid(), "EXPORT",
                "Export", "USD", null, null, null, null, null)).uid();
        List<VariantGroupDto.Variant> v = generateFour().variants();
        productService.setPrice(v.get(0).productUid(),
                new SetProductPriceRequest(retail, new MoneyDto("250", "USD")));

        VariantGroupDto onRetail = variants.updateGrid(phone.uid(), new UpdateVariantGridRequest(
                retail, null, List.of(gridRow(v.get(0), "260", null, null),
                        gridRow(v.get(1), "270", null, null))));
        assertThat(onRetail.variants()).extracting(x -> x.prices().get(0).price().currency())
                .startsWith("USD", company.getBaseCurrency());

        VariantGroupDto onExport = variants.updateGrid(phone.uid(), new UpdateVariantGridRequest(
                export, null, List.of(gridRow(v.get(2), "99", null, null))));
        assertThat(onExport.variants().get(2).prices())
                .filteredOn(x -> x.priceListUid().equals(export))
                .extracting(x -> x.price().currency()).containsExactly("USD");
    }

    @Test
    void aPackLeftOverFromAnOldBaseUnitDoesNotStopCopying() {
        UnitOfMeasureDto box = units.create(
                new CreateUnitOfMeasureRequest(company.getUid(), "BOX", "Box"));
        ProductDto source = plain("Old phone");
        productService.addBulkPack(source.uid(),
                new CreateBulkPackRequest(box.uid(), new BigDecimal("10")));
        productService.updateByUid(source.uid(), new UpdateProductRequest("Old phone", null,
                ProductType.GOODS, true, true, box.uid(), null, null, null, null, null, null, null,
                null, null, null, null));

        VariantGroupDto made = variants.generate(phone.uid(), new GenerateVariantsRequest(
                source.uid(), null, null, null, List.of(row("64GB", "Black", null))));

        assertThat(productService.listBulkPacks(made.variants().get(0).productUid())).isEmpty();
    }

    @Test
    void theListShowsTheGroup_andAProductWithoutOneHasOnlyNullFields() throws Exception {
        ProductDto plain = productService.getByUid(plain("Charger").uid());
        generate(row("64GB", "Black", null));

        JsonNode list = ok(get("/api/v1/products").param("companyId", company.getId().toString()));
        for (JsonNode p : list) {
            boolean variant = !p.path("uid").asText().equals(plain.uid());
            assertThat(p.path("variantGroupName").asText(null))
                    .isEqualTo(variant ? "Phone X" : null);
            assertThat(p.path("attributes").size()).isEqualTo(variant ? 2 : 0);
        }
        assertThat(list.size()).isEqualTo(2);

        // Apart from the three null fields, exactly what the product itself says.
        Map<?, ?> shown = json.convertValue(
                ok(get("/api/v1/products/uid/" + plain.uid())), Map.class);
        assertThat(shown.get("variantGroupUid")).isNull();
        assertThat(shown.get("attributes")).isNull();
        assertThat(json.writeValueAsString(shown)).isEqualTo(json.writeValueAsString(
                json.convertValue(json.valueToTree(plain), Map.class)));
    }

    @Test
    void anArchivedGroupNoLongerShowsOnTheTill() {
        generate(row("64GB", "Black", null));
        assertThat(posLookup.cataloguePage(company.getId(), 0, 10).getContent())
                .extracting(PosCatalogueItemDto::product)
                .allSatisfy(p -> assertThat(p.variantGroupUid()).isEqualTo(phone.uid()));

        variants.update(phone.uid(), new UpdateVariantGroupRequest("Phone X", MasterStatus.ARCHIVED));

        assertThat(posLookup.cataloguePage(company.getId(), 0, 10).getContent())
                .extracting(PosCatalogueItemDto::product)
                .allSatisfy(p -> assertThat(p.variantGroupUid()).isNull());
    }

    @Test
    void theListAndTheTillCatalogueTakeTheSameNumberOfQueriesHoweverManyVariants() throws Exception {
        colour = attributes.addValue(colour.uid(), new SaveAttributeValueRequest("Red", null, null));
        generate(row("64GB", "Black", null));
        long listOne = queriesFor(this::listProducts);
        long catalogueOne = queriesFor(() -> posLookup.cataloguePage(company.getId(), 0, 50));

        generate(row("64GB", "Blue", null), row("64GB", "Red", null), row("128GB", "Black", null),
                row("128GB", "Blue", null), row("128GB", "Red", null));
        plain("Charger");

        assertThat(queriesFor(this::listProducts)).isEqualTo(listOne);
        assertThat(queriesFor(() -> posLookup.cataloguePage(company.getId(), 0, 50)))
                .isEqualTo(catalogueOne);
    }

    @Test
    void thePickerListsOnlyWhatThisBranchSells() {
        List<VariantGroupDto.Variant> v = generateFour().variants();
        productBranches.save(new com.erp.modules.products.domain.entity.ProductBranch(
                products.findByUid(v.get(0).productUid()).orElseThrow(), otherBranch.getId(),
                root.getId()));

        assertThat(variants.sellableHere(phone.uid())).extracting(ProductDto::name).containsExactly(
                "Phone X 64GB Blue", "Phone X 128GB Black", "Phone X 128GB Blue");
        assertThat(variants.sellableHere(phone.uid()))
                .allSatisfy(p -> assertThat(p.attributes()).hasSize(2));
    }

    // ---- who may do what ----------------------------------------------------------------------

    @Test
    void anotherCompanysAttributeValueOrProductIsNotFound() {
        Company other = companies.save(new Company(org, "VAR2", "Second Co"));
        ProductAttributeDto theirs = attribute(other, "Colour", "Black");

        assertThatThrownBy(() -> variants.create(new CreateVariantGroupRequest(company.getUid(),
                "Mixed", List.of(theirs.uid())))).isInstanceOf(NotFoundException.class);
        assertThat(variants.list(company.getId(), "Mixed",
                PageRequest.of(0, 5))).isEmpty();
        assertThatThrownBy(() -> generate(new GenerateVariantsRequest.Row(
                List.of(value(storage, "64GB"), value(theirs, "Black")), null, null, null, null)))
                .hasMessageContaining("Choose one value for each attribute");

        UnitOfMeasureDto theirPcs =
                units.create(new CreateUnitOfMeasureRequest(other.getUid(), "PCS", "Piece"));
        ProductDto theirProduct = productService.create(request(other, theirPcs, "Theirs"));
        assertThatThrownBy(() -> variants.link(phone.uid(),
                new LinkVariantRequest(theirProduct.uid(), pick("64GB", "Black"))))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void aUserOfAnotherCompanyIsRefusedEverywhere() {
        VariantGroupDto made = generate(row("64GB", "Black", null));
        Company other = companies.save(new Company(org, "VAR3", "Third Co"));
        Branch theirs = branches.save(new Branch(other, "VAR-3", "Three"));
        AppUser outsider =
                new AppUser("variant_out", passwordEncoder.encode("OutPass123!"), "Out");
        outsider.setOrganisationId(org.getId());
        outsider = users.save(outsider);
        RequestContext.set(new RequestContext.Principal(outsider.getId(), "variant_out", false,
                other.getId(), theirs.getId(), null, org.getId()));
        String product = made.variants().get(0).productUid();

        List<Runnable> calls = List.of(
                () -> attributes.list(company.getId()),
                () -> attributes.create(new CreateProductAttributeRequest(company.getUid(), "Size", null)),
                () -> attributes.update(colour.uid(),
                        new com.erp.modules.products.domain.dto.SaveProductAttributeRequest("X", null)),
                () -> attributes.addValue(colour.uid(), new SaveAttributeValueRequest("X", null, null)),
                () -> attributes.updateValue(value(colour, "Blue"),
                        new SaveAttributeValueRequest("X", null, null)),
                () -> variants.list(company.getId(), null,
                        PageRequest.of(0, 5)),
                () -> variants.get(phone.uid()),
                () -> variants.sellableHere(phone.uid()),
                () -> variants.create(new CreateVariantGroupRequest(company.getUid(), "X",
                        List.of(colour.uid()))),
                () -> variants.update(phone.uid(), new UpdateVariantGroupRequest("X", null)),
                () -> generate(row("64GB", "Blue", null)),
                () -> variants.link(phone.uid(),
                        new LinkVariantRequest(product, pick("64GB", "Blue"))),
                () -> variants.unlink(phone.uid(), product),
                () -> variants.updateGrid(phone.uid(), new UpdateVariantGridRequest(retail, null,
                        List.of(gridRow(made.variants().get(0), "1", null, null)))));
        for (int i = 0; i < calls.size(); i++) {
            Runnable call = calls.get(i);
            assertThatThrownBy(call::run).as("call " + i).isInstanceOf(ForbiddenException.class);
        }
    }

    @Test
    void aNonRootUserNeedsProductViewToRead_andProductManageToChange() throws Exception {
        AppUser clerk = new AppUser("variant_clerk", passwordEncoder.encode("ClerkPass1!"), "Clerk");
        clerk.setOrganisationId(org.getId());
        clerk = users.save(clerk);
        UserBranch home = new UserBranch(clerk.getId(), branch, root.getId());
        home.markDefault();
        userBranches.save(home);
        String token = jwt.issueAccessToken(clerk, company.getId(), branch.getId()).value();
        MockHttpServletRequestBuilder list = get("/api/v1/product-variant-groups")
                .param("companyId", company.getId().toString());
        String add = "/api/v1/product-attributes/uid/" + colour.uid() + "/values";

        assertThat(status(list, token)).isEqualTo(403);

        grant(clerk, "VAR_VIEW", "PRODUCT.VIEW");
        assertThat(status(list, token)).isEqualTo(200);
        assertThat(status(body(post(add), Map.of("value", "Green")), token)).isEqualTo(403);

        grant(clerk, "VAR_MANAGE", "PRODUCT.VIEW", "PRODUCT.MANAGE");
        assertThat(status(body(post(add), Map.of("value", "Green")), token)).isEqualTo(201);
        assertThat(status(body(post("/api/v1/product-variant-groups"), Map.of("companyUid",
                company.getUid(), "name", "Shirt", "attributeUids", List.of(colour.uid()))), token))
                .isEqualTo(201);
        assertThat(status(body(post("/api/v1/product-variant-groups/uid/" + phone.uid() + "/generate"),
                Map.of("settings", Map.of("baseUnitUid", pcs.uid()), "variants",
                        List.of(Map.of("valueUids", pick("64GB", "Black"))))), token))
                .isEqualTo(201);
        assertThat(status(get("/api/v1/product-variant-groups/uid/" + phone.uid() + "/sellable"),
                token)).isEqualTo(200);
    }

    // ---- helpers ------------------------------------------------------------------------------

    private void asRoot() {
        RequestContext.set(new RequestContext.Principal(root.getId(), root.getUsername(), true,
                company.getId(), branch.getId(), null, org.getId()));
    }

    private ProductAttributeDto attribute(Company of, String name, String... values) {
        return attributes.create(
                new CreateProductAttributeRequest(of.getUid(), name, List.of(values)));
    }

    private static String value(ProductAttributeDto a, String value) {
        return a.values().stream().filter(v -> v.value().equals(value)).findFirst().orElseThrow()
                .uid();
    }

    private List<String> pick(String gb, String shade) {
        return List.of(value(colour, shade), value(storage, gb));
    }

    private GenerateVariantsRequest.Row row(String gb, String shade, String price) {
        return new GenerateVariantsRequest.Row(pick(gb, shade), null, null,
                price == null ? null : new BigDecimal(price), null);
    }

    private VariantGroupDto generate(GenerateVariantsRequest.Row... rows) {
        return variants.generate(phone.uid(), new GenerateVariantsRequest(null,
                new GenerateVariantsRequest.Settings(pcs.uid(), null, null, null, null, null),
                retail, null, List.of(rows)));
    }

    private VariantGroupDto generateFour() {
        return generate(row("64GB", "Black", "100"), row("64GB", "Blue", "200"),
                row("128GB", "Black", "300"), row("128GB", "Blue", "400"));
    }

    private static UpdateVariantGridRequest.Row gridRow(VariantGroupDto.Variant v, String price,
                                                        String barcode, Boolean make) {
        return new UpdateVariantGridRequest.Row(v.productUid(),
                price == null ? null : new BigDecimal(price), barcode, make);
    }

    private ProductDto plain(String name) {
        return productService.create(request(company, pcs, name));
    }

    private static CreateProductRequest request(Company of, UnitOfMeasureDto unit, String name) {
        return new CreateProductRequest(of.getUid(), null, name, null, ProductType.GOODS, true, true,
                unit.uid(), null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null);
    }

    private interface Work {
        void run() throws Exception;
    }

    private long queriesFor(Work work) throws Exception {
        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        boolean was = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            stats.clear();
            work.run();
            return stats.getPrepareStatementCount();
        } finally {
            stats.setStatisticsEnabled(was);
        }
    }

    private void listProducts() {
        variants.withVariants(company.getId(), productService.list(company.getId(), null,
                PageRequest.of(0, 50)).getContent());
    }

    private void grant(AppUser user, String code, String... codes) {
        asRoot();
        Role role = new Role(code, code);
        role.setPermissions(new java.util.HashSet<>(new ArrayList<>(List.of(codes)).stream()
                .map(c -> permissions.findByCode(c).orElseThrow()).toList()));
        testData.seedMembership(user.getUid(), company.getUid());
        userRoles.grant(new GrantRoleRequest(user.getUid(), roles.save(role).getUid(),
                company.getUid(), null));
        permissionResolver.invalidate();
    }

    private MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder r, Object body)
            throws Exception {
        return r.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }

    private int status(MockHttpServletRequestBuilder r, String token) throws Exception {
        return mvc.perform(r.header("Authorization", "Bearer " + token)).andReturn().getResponse()
                .getStatus();
    }

    private JsonNode ok(MockHttpServletRequestBuilder r) throws Exception {
        String token = jwt.issueAccessToken(root, company.getId(), branch.getId()).value();
        MvcResult result = mvc.perform(r.header("Authorization", "Bearer " + token)).andReturn();
        String body = result.getResponse().getContentAsString();
        assertThat(result.getResponse().getStatus()).as(body).isEqualTo(200);
        return json.readTree(body).path("data");
    }
}
