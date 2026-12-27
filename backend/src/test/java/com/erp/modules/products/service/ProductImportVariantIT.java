package com.erp.modules.products.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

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
import com.erp.modules.products.domain.dto.CreateUnitOfMeasureRequest;
import com.erp.modules.products.domain.dto.ProductAttributeDto;
import com.erp.modules.products.domain.dto.VariantAttributeDto;
import com.erp.modules.products.domain.dto.VariantGroupDto;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.platform.bulk.BulkImportService;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportReport;
import com.erp.platform.bulk.RowOutcome;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.jwt.JwtService;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

/** Variant columns of the product import (#489), run by a non-root user on Postgres. */
@AutoConfigureMockMvc
class ProductImportVariantIT extends PostgresIntegrationTest {

    private static final String HEADER = "Code,Name,Type,Sellable,Stockable,Base Unit,"
            + "Variant Group,Variant Attributes\n";

    @Autowired private BulkImportService bulk;
    @Autowired private ProductVariantService variants;
    @Autowired private ProductAttributeService attributes;
    @Autowired private UnitOfMeasureService units;
    @Autowired private ProductRepository products;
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
    @Autowired private MockMvc mvc;

    private Organisation org;
    private Company company;
    private Branch branch;
    private AppUser root;
    private AppUser clerk;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        permissionResolver.invalidate();
        org = organisations.save(new Organisation("Import Variant Org"));
        company = companies.save(new Company(org, "IMV", "Import Variant Co"));
        branch = branches.save(new Branch(company, "IMV-1", "One"));
        root = new AppUser("impvar_root", passwordEncoder.encode("RootPass1!"), "Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root = users.save(root);
        asRoot();
        units.create(new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Piece"));
        clerk = new AppUser("impvar_clerk", passwordEncoder.encode("ClerkPass1!"), "Clerk");
        clerk.setOrganisationId(org.getId());
        clerk = users.save(clerk);
        UserBranch home = new UserBranch(clerk.getId(), branch, root.getId());
        home.markDefault();
        userBranches.save(home);
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
        testData.clearAll();
    }

    @Test
    void oneFileMakesTheGroupItsAttributesAndVariants_andReimportingChangesNothing() {
        as("PRODUCT.IMPORT", "PRODUCT.MANAGE");
        String[] rows = {
            row("PX-1", "Phone X 64 Black", "Phone X", "Storage=64GB; Colour=Black"),
            row("PX-2", "Phone X 128 Black", "phone x", "colour=black; storage=128GB"),
            row("", "Charger", "", "")};

        ImportReport check = run(ImportMode.VALIDATE, rows);
        assertThat(check.errors()).as(check.rows().toString()).isZero();
        assertThat(products.findByCompanyId(company.getId(), Pageable.unpaged())).isEmpty();
        assertThat(groups()).isEmpty();
        assertThat(attributes.list(company.getId())).isEmpty();

        ImportReport done = run(ImportMode.COMMIT, rows);
        assertThat(done.errors()).as(done.rows().toString()).isZero();
        assertThat(done.created()).isEqualTo(3);
        VariantGroupDto group = only();
        assertThat(group.name()).isEqualTo("Phone X");
        assertThat(group.attributes()).extracting(VariantGroupDto.Attribute::name)
                .containsExactly("Storage", "Colour");
        assertThat(group.variants()).hasSize(2);
        assertThat(group.variants().get(1).attributes()).extracting(VariantAttributeDto::value)
                .containsExactly("128GB", "Black");

        ImportReport again = run(ImportMode.COMMIT, rows);
        assertThat(again.errors()).as(again.rows().toString()).isZero();
        assertThat(again.updated()).isEqualTo(3);
        assertThat(only().variants()).hasSize(2);
        assertThat(attributes.list(company.getId())).hasSize(2)
                .allSatisfy(a -> assertThat(a.values()).isNotEmpty());
        assertThat(attributes.list(company.getId()).stream()
                .mapToInt(a -> a.values().size()).sum()).isEqualTo(3);
    }

    @Test
    void anExistingProductIsLinked_withoutNeedingItsOtherColumns() {
        as("PRODUCT.IMPORT", "PRODUCT.MANAGE");
        assertThat(run(ImportMode.COMMIT, row("PX-1", "Phone X", "", "")).errors()).isZero();

        ImportReport done = run(ImportMode.COMMIT, "PX-1,Phone X,,,,,Phone X,Colour=Black\n");

        assertThat(done.errors()).as(done.rows().toString()).isZero();
        assertThat(only().variants()).extracting(VariantGroupDto.Variant::code)
                .containsExactly("PX-1");
    }

    @Test
    void clashesInsideTheFileShowInTheDryRun_andSaveNothingForThatRow() {
        as("PRODUCT.IMPORT", "PRODUCT.MANAGE");
        String[] rows = {
            row("A-1", "A one", "Alpha", "Colour=Black"),
            row("A-2", "A two", "Alpha", "Colour=black"),
            row("A-3", "A three", "Alpha", "Storage=64GB"),
            row("A-1", "A one again", "Alpha", "Colour=Blue"),
            row("A-4", "A four", "Alpha", "Colour=Red")};

        for (ImportMode mode : ImportMode.values()) {
            ImportReport report = run(mode, rows);
            assertThat(report.rows()).extracting(RowOutcome::ok)
                    .as(mode + " " + report.rows())
                    .containsExactly(true, false, false, false, true);
            assertThat(report.rows().get(1).message()).contains("already uses these values");
            assertThat(report.rows().get(2).message()).contains("different attributes");
            assertThat(report.rows().get(3).message()).contains("more than once");
        }
        assertThat(only().variants()).hasSize(2);
        assertThat(products.findByCompanyIdAndCode(company.getId(), "A-2")).isEmpty();
    }

    @Test
    void clashesWithWhatIsAlreadySavedAreFriendlyRowErrors() {
        as("PRODUCT.IMPORT", "PRODUCT.MANAGE");
        assertThat(run(ImportMode.COMMIT, row("A-1", "A one", "Alpha", "Colour=Black"),
                row("B-1", "B one", "Beta", "Colour=Black")).errors()).isZero();
        String[] rows = {
            row("A-9", "Same values", "Alpha", "Colour=Black"),
            row("A-1", "A one", "Beta", "Colour=Blue"),
            row("A-8", "Wrong attributes", "Alpha", "Storage=64GB"),
            row("B-1", "B one", "Beta", "Colour=Green"),
            row("A-7", "Half filled", "Alpha", ""),
            row("A-6", "Malformed", "Alpha", "Black")};

        for (ImportMode mode : ImportMode.values()) {
            List<RowOutcome> out = run(mode, rows).rows();
            assertThat(out).extracting(RowOutcome::ok).containsOnly(false);
            assertThat(out.get(0).message()).isEqualTo("Alpha Black is already in this group.");
            assertThat(out.get(1).message()).contains("already in another variant group");
            assertThat(out.get(2).message()).startsWith("Alpha varies by Colour.");
            assertThat(out.get(3).message()).contains("different attribute values");
            assertThat(out.get(4).message()).contains("or leave both blank");
            assertThat(out.get(5).message()).contains("Colour=Black; Storage=128GB");
        }
        // Refused rows leave nothing behind: no product, no attribute, no value.
        assertThat(products.findByCompanyId(company.getId(), Pageable.unpaged())).hasSize(2);
        assertThat(attributes.list(company.getId())).extracting(ProductAttributeDto::name)
                .containsExactly("Colour");
        assertThat(attributes.list(company.getId()).get(0).values()).hasSize(1);
    }

    @Test
    void anotherCompanysGroupOfTheSameNameIsNotTouched() {
        Company other = companies.save(new Company(org, "OTH", "Other Co"));
        ProductAttributeDto theirs = attributes.create(
                new com.erp.modules.products.domain.dto.CreateProductAttributeRequest(
                        other.getUid(), "Colour", List.of("Black")));
        variants.create(new com.erp.modules.products.domain.dto.CreateVariantGroupRequest(
                other.getUid(), "Alpha", List.of(theirs.uid())));
        as("PRODUCT.IMPORT", "PRODUCT.MANAGE");

        assertThat(run(ImportMode.COMMIT, row("A-1", "A one", "Alpha", "Colour=Black")).errors())
                .isZero();

        assertThat(only().variants()).hasSize(1);
        asRoot();
        assertThat(variants.list(other.getId(), null, PageRequest.of(0, 9)).getContent())
                .extracting(VariantGroupDto::variantCount).containsExactly(0L);
    }

    @Test
    void withoutProductManage_variantRowsAreRefused_andOtherRowsImportAsBefore() {
        as("PRODUCT.IMPORT");
        String[] rows = {
            row("A-1", "A one", "Alpha", "Colour=Black"),
            row("P-1", "Plain", "", "")};

        for (ImportMode mode : ImportMode.values()) {
            List<RowOutcome> out = run(mode, rows).rows();
            assertThat(out).extracting(RowOutcome::ok).containsExactly(false, true);
            assertThat(out.get(0).message()).contains("permission to manage products");
        }
        assertThat(products.findByCompanyIdAndCode(company.getId(), "A-1")).isEmpty();
        assertThat(products.findByCompanyIdAndCode(company.getId(), "P-1")).isPresent();
        asRoot();
        assertThat(groups()).isEmpty();
    }

    @Test
    void overHttpTheSamePermissionsApply() throws Exception {
        String token = jwt.issueAccessToken(clerk, company.getId(), branch.getId()).value();
        MockMultipartFile file = csv(row("A-1", "A one", "Alpha", "Colour=Black"));
        assertThat(post(file, token)).contains("403");

        as("PRODUCT.IMPORT", "PRODUCT.MANAGE");
        RequestContext.clear();
        assertThat(post(file, token)).contains("200").contains("\"errors\":0");
    }

    // ---- helpers ------------------------------------------------------------------------------

    private String post(MockMultipartFile file, String token) throws Exception {
        var response = mvc.perform(multipart("/api/v1/bulk/products/commit").file(file)
                .header("Authorization", "Bearer " + token)).andReturn().getResponse();
        return response.getStatus() + " " + response.getContentAsString();
    }

    private static String row(String code, String name, String group, String attributeText) {
        return code + "," + name + ",GOODS,Yes,Yes,PCS," + group + "," + attributeText + "\n";
    }

    private static MockMultipartFile csv(String... rows) {
        return new MockMultipartFile("file", "products.csv", "text/csv",
                (HEADER + String.join("", rows)).getBytes(StandardCharsets.UTF_8));
    }

    private ImportReport run(ImportMode mode, String... rows) {
        return bulk.run("products", csv(rows), mode);
    }

    private List<VariantGroupDto> groups() {
        return variants.list(company.getId(), null, PageRequest.of(0, 20)).getContent();
    }

    private VariantGroupDto only() {
        assertThat(groups()).filteredOn(g -> g.variantCount() > 0).isNotEmpty();
        return variants.get(groups().stream().filter(g -> g.name().equals("Phone X")
                || g.name().equals("Alpha")).findFirst().orElseThrow().uid());
    }

    private void asRoot() {
        RequestContext.set(new RequestContext.Principal(root.getId(), root.getUsername(), true,
                company.getId(), branch.getId(), null, org.getId()));
    }

    /** Grants the clerk exactly these codes and continues as the clerk. */
    private void as(String... codes) {
        asRoot();
        Role role = new Role("IMPVAR", "IMPVAR");
        role.setPermissions(new java.util.HashSet<>(java.util.Arrays.stream(codes)
                .map(c -> permissions.findByCode(c).orElseThrow()).toList()));
        testData.seedMembership(clerk.getUid(), company.getUid());
        userRoles.grant(new GrantRoleRequest(clerk.getUid(), roles.save(role).getUid(),
                company.getUid(), null));
        permissionResolver.invalidate();
        RequestContext.set(new RequestContext.Principal(clerk.getId(), clerk.getUsername(), false,
                company.getId(), branch.getId(), null, org.getId()));
    }
}
