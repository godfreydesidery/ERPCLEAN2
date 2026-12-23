package com.erp.modules.products.service;

import static com.erp.support.TenantFixtures.inOrganisation;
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
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.CreateUnitOfMeasureRequest;
import com.erp.modules.products.domain.dto.ProductBulkPackDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.UnitOfMeasureDto;
import com.erp.modules.products.domain.enums.DimensionType;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.platform.bulk.ImportContext;
import com.erp.platform.bulk.ImportMode;
import com.erp.platform.bulk.ImportRow;
import com.erp.platform.bulk.RowAction;
import com.erp.platform.bulk.RowOutcome;
import com.erp.platform.common.money.MoneyDto;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Pack sizes import (G-52): a row adds a pack, a changed size updates it, the same size is
 * skipped, a duplicate in the file and an unknown unit are refused, and export round-trips.
 */
class PackSizeImportIT extends PostgresIntegrationTest {

    @Autowired private PackSizeImportHandler handler;
    @Autowired private ProductService productService;
    @Autowired private UnitOfMeasureService unitService;
    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;

    private Company company;
    private String productCode;
    private String productUid;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        Organisation org = organisations.save(new Organisation("Pack Import Org"));
        company = companies.save(new Company(org, "PKIC", "Pack Import Co"));
        Branch branch = branches.save(new Branch(company, "PK-A1", "PK Branch"));
        AppUser root = new AppUser("pk_root", passwordEncoder.encode("RootPass1!"), "PK Root");
        root.setRoot(true);
        root = users.save(inOrganisation(root, org.getId()));
        RequestContext.set(new RequestContext.Principal(
                root.getId(), "pk_root", true, company.getId(), branch.getId(), null));

        UnitOfMeasureDto pcs = unitService.create(new CreateUnitOfMeasureRequest(
                company.getUid(), "PCS", "Pieces", null, DimensionType.COUNT, null, null));
        unitService.create(new CreateUnitOfMeasureRequest(
                company.getUid(), "CRATE", "Crate", null, DimensionType.COUNT, null, null));
        unitService.create(new CreateUnitOfMeasureRequest(
                company.getUid(), "CTN", "Carton", null, DimensionType.COUNT, null, null));

        ProductDto product = productService.create(new CreateProductRequest(
                company.getUid(), null, "Soda 300ml", null, ProductType.GOODS, true, true, pcs.uid(),
                new MoneyDto("500.00", "TZS"), null, null, null, null, null, null, null, null, null, null));
        productCode = product.code();
        productUid = product.uid();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void addsThenUpdatesThenSkipsAndExportsRoundTrip() {
        RowOutcome added = handler.process(company.getId(),
                row("Product Code", productCode, "Pack Unit Code", "crate", "Base Units per Pack", "24"),
                ImportMode.COMMIT, new ImportContext());
        assertThat(added.action()).isEqualTo(RowAction.CREATE);
        assertThat(packFactor("CRATE")).isEqualTo("24");

        RowOutcome updated = handler.process(company.getId(),
                row("Product Code", productCode, "Pack Unit Code", "CRATE", "Base Units per Pack", "12"),
                ImportMode.COMMIT, new ImportContext());
        assertThat(updated.action()).isEqualTo(RowAction.UPDATE);
        assertThat(updated.message()).contains("Was 24, now 12");
        assertThat(packFactor("CRATE")).isEqualTo("12");

        RowOutcome same = handler.process(company.getId(),
                row("Product Code", productCode, "Pack Unit Code", "CRATE", "Base Units per Pack", "12"),
                ImportMode.COMMIT, new ImportContext());
        assertThat(same.action()).isEqualTo(RowAction.SKIP);

        List<LinkedHashMap<String, String>> export = handler.exportRows(company.getId(), Map.of());
        assertThat(export).hasSize(1);
        assertThat(export.get(0)).containsEntry("Product Code", productCode)
                .containsEntry("Base Unit", "PCS")
                .containsEntry("Pack Unit Code", "CRATE")
                .containsEntry("Base Units per Pack", "12");
    }

    @Test
    void duplicateInFileUnknownUnitAndZeroFactorAreRefused() {
        ImportContext ctx = new ImportContext();
        handler.process(company.getId(),
                row("Product Code", productCode, "Pack Unit Code", "CTN", "Base Units per Pack", "48"),
                ImportMode.COMMIT, ctx);
        assertThatThrownBy(() -> handler.process(company.getId(),
                row("Product Code", productCode, "Pack Unit Code", "CTN", "Base Units per Pack", "48"),
                ImportMode.COMMIT, ctx))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("appears twice");
        assertThatThrownBy(() -> handler.process(company.getId(),
                row("Product Code", productCode, "Pack Unit Code", "BOX", "Base Units per Pack", "6"),
                ImportMode.COMMIT, new ImportContext()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unit 'BOX' was not found");
        assertThatThrownBy(() -> handler.process(company.getId(),
                row("Product Code", productCode, "Pack Unit Code", "CRATE", "Base Units per Pack", "0"),
                ImportMode.COMMIT, new ImportContext()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("more than zero");
        assertThatThrownBy(() -> handler.process(company.getId(),
                row("Product Code", "NOPE-1", "Pack Unit Code", "CRATE", "Base Units per Pack", "6"),
                ImportMode.COMMIT, new ImportContext()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("was not found");
    }

    private String packFactor(String unitCode) {
        return productService.listBulkPacks(productUid).stream()
                .filter(p -> unitCode.equals(p.unitCode()))
                .map(ProductBulkPackDto::factorToBase)
                .map(f -> f.stripTrailingZeros().toPlainString())
                .findFirst().orElseThrow();
    }

    private static ImportRow row(String... kv) {
        Map<String, String> cells = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            cells.put(kv[i], kv[i + 1]);
        }
        return new ImportRow(2, cells);
    }
}
