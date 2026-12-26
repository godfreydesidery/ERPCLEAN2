package com.erp.modules.pharmacy.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.api.ControlledRegisterController;
import com.erp.api.PatientController;
import com.erp.api.ProductController;
import com.erp.modules.products.domain.dto.CreateProductAttributeRequest;
import com.erp.modules.products.domain.dto.CreateVariantGroupRequest;
import com.erp.modules.products.domain.dto.GenerateVariantsRequest;
import com.erp.modules.products.domain.dto.SetProductCategoryRequest;
import com.erp.modules.products.domain.dto.SetProductWeighingRequest;
import com.erp.modules.products.domain.dto.UpdateProductRequest;
import com.erp.modules.products.service.PosLookupService;
import com.erp.modules.products.service.ProductAttributeService;
import com.erp.modules.products.service.ProductVariantService;
import com.erp.api.StockLocationController;
import com.erp.modules.cashbank.domain.dto.CreateCashBankAccountRequest;
import com.erp.modules.cashbank.domain.enums.CashBankAccountType;
import com.erp.modules.cashbank.service.CashBankAccountService;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GLConfigResolver;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.domain.entity.UserBranch;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.iam.repository.UserBranchRepository;
import com.erp.modules.parties.domain.dto.CreateAgentRequest;
import com.erp.modules.parties.domain.dto.CreateCustomerRequest;
import com.erp.modules.parties.domain.dto.CreateSupplierRequest;
import com.erp.modules.parties.domain.enums.AgentKind;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.parties.domain.enums.SupplierKind;
import com.erp.modules.parties.service.AgentService;
import com.erp.modules.parties.service.CustomerService;
import com.erp.modules.parties.service.SupplierService;
import com.erp.modules.pharmacy.domain.dto.ControlledRegisterDto;
import com.erp.modules.pharmacy.domain.dto.PatientDto;
import com.erp.modules.pharmacy.domain.dto.PrescriptionDto;
import com.erp.modules.pharmacy.domain.dto.PrescriptionLineRequestDto;
import com.erp.modules.pharmacy.domain.dto.SaveControlledCheckRequestDto;
import com.erp.modules.pharmacy.domain.dto.SaveMedicineRequestDto;
import com.erp.modules.pharmacy.domain.dto.SavePatientRequestDto;
import com.erp.modules.pharmacy.domain.dto.SavePrescriptionRequestDto;
import com.erp.modules.pharmacy.domain.enums.MedicineClass;
import com.erp.modules.products.domain.dto.CreatePriceListRequest;
import com.erp.modules.products.domain.dto.CreateProductRequest;
import com.erp.modules.products.domain.dto.CreateUnitOfMeasureRequest;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.products.domain.dto.SetProductPriceRequest;
import com.erp.modules.products.domain.enums.ProductType;
import com.erp.modules.products.domain.enums.VatStatus;
import com.erp.modules.products.service.PriceListService;
import com.erp.modules.products.service.ProductService;
import com.erp.modules.products.service.UnitOfMeasureService;
import com.erp.modules.purchases.domain.dto.DirectGoodsReceiptLineRequest;
import com.erp.modules.purchases.domain.dto.DirectGoodsReceiptRequest;
import com.erp.modules.purchases.service.DirectGoodsReceiptService;
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.OfflinePrescriptionDto;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest;
import com.erp.modules.sales.domain.dto.OpenSessionRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosSaleReturnRequest;
import com.erp.modules.sales.domain.dto.PosTillDto;
import com.erp.modules.sales.domain.dto.SaleDispensingDto;
import com.erp.modules.sales.domain.dto.SalesInvoiceDto;
import com.erp.modules.sales.domain.dto.UpdateSalesSettingsRequest;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
import com.erp.modules.sales.domain.enums.OfflineReviewKind;
import com.erp.modules.sales.domain.enums.OfflineReviewStatus;
import com.erp.modules.sales.domain.enums.PrescriptionAction;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.domain.exception.DispensingException;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.sales.service.PosOfflineSyncService;
import com.erp.modules.sales.service.PosSaleReturnService;
import com.erp.modules.sales.service.PosSaleService;
import com.erp.modules.sales.service.PosSessionService;
import com.erp.modules.sales.service.PosTillService;
import com.erp.modules.sales.service.SalesInvoiceService;
import com.erp.modules.sales.service.SalesSettingsService;
import com.erp.modules.sales.service.TaxRateSeeder;
import com.erp.modules.stock.domain.dto.CreateStockTransferRequest;
import com.erp.modules.stock.domain.dto.StockWriteOffRequest;
import com.erp.modules.stock.domain.entity.StockLocation;
import com.erp.modules.stock.domain.enums.WriteOffReason;
import com.erp.modules.stock.repository.StockLocationRepository;
import com.erp.modules.stock.service.InventoryGlSeeder;
import com.erp.modules.stock.service.StockLocationSeeder;
import com.erp.modules.stock.service.StockTransferService;
import com.erp.modules.stock.service.StockWriteOffService;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.events.DomainEvent;
import com.erp.platform.events.DomainEventDispatcher;
import com.erp.platform.events.DomainEventRepository;
import com.erp.platform.events.DomainEventStatus;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.support.IamTestData;
import com.erp.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** ADR-0087 against a real Postgres with V147, as the shipped roles rather than root. */
class PharmacyIT extends PostgresIntegrationTest {

    private static final String PATIENT = "Zuhura Testpatient";

    @Autowired private OrganisationRepository organisations;
    @Autowired private CompanyRepository companies;
    @Autowired private BranchRepository branches;
    @Autowired private AppUserRepository users;
    @Autowired private UserBranchRepository userBranches;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private IamTestData testData;
    @Autowired private PermissionResolver permissionResolver;
    @Autowired private PlatformTransactionManager txManager;
    @Autowired private StockLocationSeeder locationSeeder;
    @Autowired private InventoryGlSeeder inventoryGlSeeder;
    @Autowired private ChartOfAccountService chartOfAccountService;
    @Autowired private FiscalCalendarService fiscalCalendarService;
    @Autowired private GlConfigService glConfigService;
    @Autowired private GLConfigResolver glConfigResolver;
    @Autowired private TaxRateSeeder taxRateSeeder;
    @Autowired private CashBankAccountService cashBankAccountService;
    @Autowired private UnitOfMeasureService unitService;
    @Autowired private PriceListService priceListService;
    @Autowired private ProductService productService;
    @Autowired private SupplierService supplierService;
    @Autowired private AgentService agentService;
    @Autowired private CustomerService customerService;
    @Autowired private DirectGoodsReceiptService directReceipts;
    @Autowired private SalesSettingsService salesSettingsService;
    @Autowired private PosTillService tillService;
    @Autowired private PosSessionService sessionService;
    @Autowired private PosSaleService saleService;
    @Autowired private PosSaleReturnService returnService;
    @Autowired private PosOfflineSyncService offlineService;
    @Autowired private SalesInvoiceService invoiceService;
    @Autowired private StockLocationRepository locations;
    @Autowired private StockTransferService transferService;
    @Autowired private StockWriteOffService writeOffService;
    @Autowired private MedicineService medicineService;
    @Autowired private PatientService patientService;
    @Autowired private PrescriptionService prescriptionService;
    @Autowired private ControlledRegisterService registerService;
    @Autowired private PatientController patientController;
    @Autowired private ProductController productController;
    @Autowired private PosLookupService posLookupService;
    @Autowired private ProductAttributeService attributeService;
    @Autowired private ProductVariantService variantService;
    @Autowired private StockLocationController locationController;
    @Autowired private ControlledRegisterController registerController;
    @Autowired private DomainEventRepository domainEventRepo;
    @Autowired private DomainEventDispatcher dispatcher;
    @Autowired private JdbcTemplate jdbc;

    private Organisation org;
    private Company company;
    private Branch branch;
    private Branch other;
    private AppUser root;
    private AppUser dispenser;
    private AppUser dispenser2;
    private AppUser pharmacist;
    private AppUser cashier;
    private AppUser manager;
    private AppUser accountant;
    private Long customerId;
    private String supplierUid;
    private String pcsUid;
    private Long pcsId;
    private String priceListUid;
    private String sessionUid;
    private String sessionUid2;
    private PosTillDto till;

    @BeforeEach
    void setUp() {
        testData.clearAll();
        permissionResolver.invalidate();
        org = organisations.save(new Organisation("Pharmacy IT Org"));
        company = companies.save(new Company(org, "PHIT", "Pharmacy IT Co"));
        Branch b = new Branch(company, "PH1", "Main shop");
        b.setDefault(true);
        branch = branches.save(b);
        other = branches.save(new Branch(company, "PH2", "Second shop"));
        root = new AppUser("ph_root", passwordEncoder.encode("R00t!Pass1"), "Pharmacy Root");
        root.setRoot(true);
        root.setOrganisationId(org.getId());
        root = users.save(root);
        userBranches.save(new UserBranch(root.getId(), branch, root.getId()));
        userBranches.save(new UserBranch(root.getId(), other, root.getId()));
        asRoot();

        locationSeeder.seedDefaults(company.getId(), branch.getId(), branch.getCode());
        locationSeeder.seedDefaults(company.getId(), other.getId(), other.getCode());
        chartOfAccountService.seedDefaults(company.getId());
        fiscalCalendarService.seedCurrentYear(company.getId());
        glConfigService.seedDefaults(company.getId());
        inventoryGlSeeder.seedDefaults(company.getId());
        taxRateSeeder.seedDefaults(company.getId());
        Long cashAcct = new TransactionTemplate(txManager).execute(
                tx -> glConfigResolver.resolve(company.getId(), GlConfigKey.CASH).getId());
        cashBankAccountService.create(new CreateCashBankAccountRequest(
                company.getUid(), null, "POS Cash", CashBankAccountType.CASH, null, null, null,
                jdbc.queryForObject("SELECT uid FROM chart_of_accounts WHERE id = ?", String.class,
                        cashAcct), true));
        var pcs = unitService.create(new CreateUnitOfMeasureRequest(company.getUid(), "PCS", "Pieces"));
        pcsUid = pcs.uid();
        pcsId = pcs.id();
        priceListUid = priceListService.create(
                new CreatePriceListRequest(company.getUid(), "RETAIL", "Retail")).uid();
        supplierUid = supplierService.create(new CreateSupplierRequest(
                company.getId(), PartyType.INDIVIDUAL, "Medicine Supplier",
                null, null, null, null, null, null, null, null, null, null, null, null,
                SupplierKind.GOODS, null, null)).uid();
        customerId = customerService.create(new CreateCustomerRequest(
                company.getId(), PartyType.INDIVIDUAL, "Walk-In",
                null, null, null, null, null, null, null, null, null, null, null, null,
                CustomerKind.CASH_WALK_IN, null, null, null)).id();
        settings(null, null);

        dispenser = member("ph_dispenser", "DISPENSER");
        dispenser2 = member("ph_dispenser2", "DISPENSER");
        pharmacist = member("ph_pharmacist", "PHARMACIST");
        cashier = member("ph_cashier", "CASHIER");
        manager = member("ph_manager", "BRANCH_MANAGER");
        accountant = member("ph_accountant", "ACCOUNTANT");

        asRoot();
        till = offlineTill("Till 1");
        PosTillDto till2 = offlineTill("Till 2");
        as(dispenser);
        sessionUid = sessionService.openSession(new OpenSessionRequest(till.uid(), BigDecimal.ZERO)).uid();
        as(dispenser2);
        sessionUid2 = sessionService.openSession(new OpenSessionRequest(till2.uid(), BigDecimal.ZERO)).uid();
        asRoot();
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
        SecurityContextHolder.clearContext();
    }

    // ------------------------------------------------------------------ old behaviour

    @Test
    void withTheRuleOff_anOldTillSellsAsBefore_andGenericNamesOnlyMatchWhenAsked() {
        ProductDto amox = medicine("Brandox", "amoxicillin", MedicineClass.PRESCRIPTION);
        receive(amox, "A1", "20");

        SalesInvoiceDto sale = sell(dispenser, sessionUid, amox, "2", null, null);

        assertThat(sale.invoiceNumber()).isNotBlank();
        assertThat(rows("medicine_dispenses")).isZero();
        as(dispenser);
        var page = PageRequest.of(0, 20);
        assertThat(productService.list(company.getId(), "amoxi", null, page).getContent()).isEmpty();
        assertThat(productService.listAlso(company.getId(), "amoxi", null, false,
                        medicineService.productIdsByGeneric(company.getId(), "amoxi"), page).getContent())
                .extracting(ProductDto::name).containsExactly("Brandox");
    }

    // ------------------------------------------------------------------ prescriptions

    @Test
    void underRequire_aSaleNeedsAPrescription_orSomeoneWhoMayAllowIt() {
        ProductDto amox = medicine("Brandox", "amoxicillin", MedicineClass.PRESCRIPTION);
        receive(amox, "A1", "20");
        settings(PrescriptionAction.REQUIRE, false);

        assertRefused(() -> sell(dispenser, sessionUid, amox, "1", null, null),
                DispensingException.PRESCRIPTION_REQUIRED);
        SaleDispensingDto withReason = new SaleDispensingDto(
                List.of(new SaleDispensingDto.Line(amox.id(), null, "Regular supply")),
                null, null, null, null);
        assertRefused(() -> sell(dispenser, sessionUid, amox, "1", withReason, null),
                DispensingException.OVERRIDE_NOT_ACCEPTED);
        assertThat(rows("sales_invoices")).isZero();

        sell(dispenser, sessionUid, amox, "1", new SaleDispensingDto(withReason.lines(),
                pharmacist.getUid(), null, null, null), null);

        assertThat(jdbc.queryForObject("SELECT authorised_by FROM medicine_dispenses", Long.class))
                .isEqualTo(pharmacist.getId());
    }

    @Test
    void aControlledMedicineHasNoOverride_andNeedsASecondPersonWhenTheShopSaysSo() {
        ProductDto morph = medicine("Morphix", "morphine", MedicineClass.CONTROLLED);
        receive(morph, "M1", "20");
        settings(PrescriptionAction.REQUIRE, true);
        SaleDispensingDto reason = new SaleDispensingDto(
                List.of(new SaleDispensingDto.Line(morph.id(), null, "Please")),
                pharmacist.getUid(), pharmacist.getUid(), null, null);
        assertRefused(() -> sell(dispenser, sessionUid, morph, "1", reason, null),
                DispensingException.CONTROLLED_PRESCRIPTION_REQUIRED);

        PrescriptionDto rx = prescription(patient(), morph, "5", 0);
        assertRefused(() -> sell(dispenser, sessionUid, morph, "1",
                against(rx, morph, null), null), DispensingException.WITNESS_REQUIRED);
        assertRefused(() -> sell(dispenser, sessionUid, morph, "1",
                against(rx, morph, cashier.getUid()), null), DispensingException.WITNESS_REQUIRED);
        assertRefused(() -> sell(dispenser, sessionUid, morph, "1",
                against(rx, morph, dispenser.getUid()), null), DispensingException.WITNESS_REQUIRED);

        sell(dispenser, sessionUid, morph, "1", against(rx, morph, pharmacist.getUid()), null);
        assertThat(rows("medicine_dispenses")).isEqualTo(1);
    }

    @Test
    void aPrescriptionIsSuppliedInParts_locksOnceUsed_andRepeatsWaitForTheirInterval() {
        ProductDto amox = medicine("Brandox", "amoxicillin", MedicineClass.PRESCRIPTION);
        receive(amox, "A1", "50");
        settings(PrescriptionAction.REQUIRE, false);
        PatientDto patient = patient();
        PrescriptionDto rx = prescription(patient, amox, "10", 1);

        sell(dispenser, sessionUid, amox, "4", against(rx, amox, null), null);
        assertThat(left(rx)).isEqualByComparingTo("16");
        as(dispenser);
        assertThatThrownBy(() -> prescriptionService.update(rx.uid(), request(patient, amox, "99", 0)))
                .hasMessageContaining("already been supplied");
        assertRefused(() -> sell(dispenser, sessionUid, amox, "7", against(rx, amox, null), null),
                DispensingException.PRESCRIPTION_QUANTITY);
        sell(dispenser, sessionUid, amox, "6", against(rx, amox, null), null);
        assertRefused(() -> sell(dispenser, sessionUid, amox, "1", against(rx, amox, null), null),
                DispensingException.REPEAT_TOO_SOON);
    }

    @Test
    void twoTillsCannotBothSupplyTheLastQuantity() throws Exception {
        ProductDto amox = medicine("Brandox", "amoxicillin", MedicineClass.PRESCRIPTION);
        receive(amox, "A1", "50");
        settings(PrescriptionAction.REQUIRE, false);
        PrescriptionDto rx = prescription(patient(), amox, "10", 0);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (var seat : List.of(List.of(dispenser, sessionUid), List.of(dispenser2, sessionUid2))) {
                results.add(pool.submit(() -> {
                    start.await();
                    try {
                        sell((AppUser) seat.get(0), (String) seat.get(1), amox, "10",
                                against(rx, amox, null), null);
                        return "SOLD";
                    } catch (PosSaleFlowException e) {
                        return e.getMessage();
                    } finally {
                        RequestContext.clear();
                    }
                }));
            }
            start.countDown();
            List<String> outcomes = new ArrayList<>();
            for (var r : results) {
                outcomes.add(r.get(60, TimeUnit.SECONDS));
            }
            assertThat(outcomes).filteredOn("SOLD"::equals).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT sum(qty_in_base) FROM medicine_dispenses",
                BigDecimal.class)).isEqualByComparingTo("10");
    }

    @Test
    void aRetry_aVoid_andAReturn_eachCountOnce() {
        ProductDto amox = medicine("Brandox", "amoxicillin", MedicineClass.PRESCRIPTION);
        receive(amox, "A1", "50");
        settings(PrescriptionAction.REQUIRE, false);
        PrescriptionDto rx = prescription(patient(), amox, "10", 0);

        String key = UUID.randomUUID().toString();
        SalesInvoiceDto first = sell(dispenser, sessionUid, amox, "4", against(rx, amox, null), key);
        SalesInvoiceDto again = sell(dispenser, sessionUid, amox, "4", against(rx, amox, null), key);
        assertThat(again.uid()).isEqualTo(first.uid());
        assertThat(left(rx)).isEqualByComparingTo("6");

        as(dispenser);
        saleService.reverseSale(first.uid(), new VoidInvoiceRequest("wrong item", manager.getUid()));
        drainOutbox();
        assertThat(left(rx)).isEqualByComparingTo("10");

        SalesInvoiceDto second = sell(dispenser, sessionUid, amox, "5", against(rx, amox, null), null);
        drainOutbox();
        asRoot();
        String lineUid = invoiceService.listLines(second.uid()).get(0).uid();
        var back = new PosSaleReturnRequest("brought back", null,
                List.of(new PosSaleReturnRequest.LineDto(lineUid, new BigDecimal("2"))));
        String returnKey = UUID.randomUUID().toString();
        as(dispenser);
        var request = new PosSaleReturnRequest(back.reason(), manager.getUid(), back.lines());
        returnService.returnItems(second.uid(), returnKey, request);
        returnService.returnItems(second.uid(), returnKey, request);

        assertThat(left(rx)).isEqualByComparingTo("7");
        assertThat(jdbc.queryForObject("SELECT sum(qty_in_base) FROM medicine_dispenses",
                BigDecimal.class)).isEqualByComparingTo("3");
    }

    // ------------------------------------------------------------------ offline

    @Test
    void anOfflineSaleWithoutAPrescriptionPostsOnce_andIsFlagged() {
        ProductDto amox = medicine("Brandox", "amoxicillin", MedicineClass.PRESCRIPTION);
        receive(amox, "A1", "20");
        settings(PrescriptionAction.REQUIRE, false);
        var sale = offline("OFF-T1-000001", amox, null);

        as(dispenser);
        var first = offlineService.sync(new OfflineSyncRequest(till.uid(), List.of(), List.of(sale),
                List.of())).sales().get(0);
        var second = offlineService.sync(new OfflineSyncRequest(till.uid(), List.of(), List.of(sale),
                List.of())).sales().get(0);

        assertThat(first.status()).isEqualTo("POSTED");
        assertThat(first.flags()).contains(OfflineReviewKind.NO_PRESCRIPTION.name());
        assertThat(second.status()).isEqualTo("ALREADY_POSTED");
        assertThat(rows("sales_invoices")).isEqualTo(1);
        assertThat(rows("medicine_dispenses")).isEqualTo(1);
    }

    @Test
    void anOfflinePrescriptionTypedAtTheTillIsRecorded_andNeverShownWithoutPermission() {
        ProductDto amox = medicine("Brandox", "amoxicillin", MedicineClass.PRESCRIPTION);
        receive(amox, "A1", "20");
        settings(PrescriptionAction.REQUIRE, false);
        var typed = new OfflinePrescriptionDto(PATIENT, "0700000000", "Dr Example", null, null,
                "P-1", LocalDate.now(), null, null);

        as(dispenser);
        var posted = offlineService.sync(new OfflineSyncRequest(till.uid(), List.of(),
                List.of(offline("OFF-T1-000002", amox, typed)), List.of())).sales().get(0);
        assertThat(posted.status()).isEqualTo("POSTED");
        assertThat(posted.flags()).doesNotContain(OfflineReviewKind.NO_PRESCRIPTION.name());
        assertThat(rows("prescriptions")).isEqualTo(1);

        asRoot();
        tillService.setOfflineAllowed(till.uid(), false);
        as(dispenser);
        var held = offlineService.sync(new OfflineSyncRequest(till.uid(), List.of(),
                List.of(offline("OFF-T1-000003", amox, typed)), List.of())).sales().get(0);
        assertThat(held.status()).isEqualTo("HELD");

        assertThat(heldRequests(dispenser)).contains(PATIENT);
        assertThat(heldRequests(manager)).contains("OFF-T1-000003").doesNotContain(PATIENT);
    }

    // ------------------------------------------------------------------ privacy and roles

    @Test
    void onlyPharmacyRolesReadPatients_andNoNameReachesAuditOrEvents() {
        ProductDto amox = medicine("Brandox", "amoxicillin", MedicineClass.PRESCRIPTION);
        receive(amox, "A1", "20");
        settings(PrescriptionAction.REQUIRE, false);
        PatientDto patient = patient();
        PrescriptionDto rx = prescription(patient, amox, "5", 0);
        SalesInvoiceDto sale = sell(dispenser, sessionUid, amox, "1", against(rx, amox, null), null);
        drainOutbox();

        for (AppUser allowed : List.of(dispenser, pharmacist)) {
            as(allowed);
            assertThat(patientController.history(patient.uid()).dispenses()).hasSize(1);
        }
        for (AppUser refused : List.of(cashier, manager, accountant)) {
            as(refused);
            assertThatThrownBy(() -> patientController.get(patient.uid()))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> patientController.history(patient.uid()))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> registerController.getClass().getMethod("products")
                    .invoke(registerController)).hasCauseInstanceOf(AccessDeniedException.class);
        }

        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action LIKE "
                + "'PHARMACY%PATIENT%' AND actor_user_id = ?", Long.class, pharmacist.getId()))
                .isPositive();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs a WHERE a::text ILIKE ?",
                Long.class, "%Testpatient%")).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM domain_events e WHERE e::text ILIKE ?",
                Long.class, "%Testpatient%")).isZero();

        jdbc.update("UPDATE sales_invoices SET notes = ? WHERE uid = ?",
                "Deliver later | Patient: " + PATIENT, sale.uid());
        as(dispenser);
        assertThat(invoiceService.getByUid(sale.uid()).notes()).contains(PATIENT);
        as(accountant);
        assertThat(invoiceService.getByUid(sale.uid()).notes()).isEqualTo("Deliver later");
    }

    @Test
    void anotherCompanyCannotReadThePatient() {
        PatientDto patient = patient();
        Organisation org2 = organisations.save(new Organisation("Other Org"));
        Company c2 = companies.save(new Company(org2, "OTHR", "Other Co"));
        Branch b2 = branches.save(new Branch(c2, "OT1", "Elsewhere"));
        AppUser stranger = new AppUser("ph_stranger", passwordEncoder.encode("S7ranger!Pass"), "S");
        stranger.setOrganisationId(org2.getId());
        stranger = users.save(stranger);
        RequestContext.set(new RequestContext.Principal(stranger.getId(), "ph_stranger", false,
                c2.getId(), b2.getId(), null, org2.getId()));

        assertThatThrownBy(() -> patientService.get(patient.uid()))
                .isInstanceOfAny(NotFoundException.class,
                        com.erp.platform.common.api.ForbiddenException.class,
                        AccessDeniedException.class);
    }

    // ------------------------------------------------------------------ product answers

    @Test
    void everyProductAnswerATillReadsCarriesTheMedicineDetails() {
        ProductDto amox = medicine("Brandox", "amoxicillin", MedicineClass.PRESCRIPTION);
        receive(amox, "A1", "5");
        asRoot();
        String barcode = productController.generateBarcode(amox.uid()).barcode();
        Long companyId = company.getId();
        var page = PageRequest.of(0, 20);
        as(dispenser);

        List<ProductDto> answers = new ArrayList<>();
        answers.add(productController.get(amox.uid()));
        answers.add(productService.getById(amox.id()));
        answers.addAll(productController.list(companyId, null, null, false, false, page).data());
        answers.addAll(productController.list(companyId, "Brand", null, true, false, page).data());
        answers.addAll(productController.list(companyId, "amoxi", null, true, true, page).data());
        answers.add(posLookupService.scan(companyId, barcode, null, "TZS").product());
        answers.add(posLookupService.scan(companyId, amox.code(), null, "TZS").product());
        answers.add(posLookupService.cataloguePage(companyId, 0, 50).getContent().get(0).product());

        asRoot();
        answers.add(productController.setCategory(amox.uid(),
                new SetProductCategoryRequest("Antibiotics")));
        answers.add(productService.setWeighing(amox.uid(),
                new SetProductWeighingRequest(false, null, null, null)));
        answers.add(productController.update(amox.uid(), new UpdateProductRequest(
                "Brandox", null, ProductType.GOODS, true, true, pcsUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null)));

        var shade = attributeService.create(new CreateProductAttributeRequest(company.getUid(),
                "Pack", List.of("Small")));
        var group = variantService.create(new CreateVariantGroupRequest(company.getUid(),
                "Amoxil", List.of(shade.uid())));
        String variantUid = variantService.generate(group.uid(), new GenerateVariantsRequest(null,
                new GenerateVariantsRequest.Settings(pcsUid, null, null, null, null, null),
                priceListUid, null, List.of(new GenerateVariantsRequest.Row(
                        List.of(shade.values().get(0).uid()), null, null,
                        new BigDecimal("500"), null)))).variants().get(0).productUid();
        medicineService.save(variantUid, new SaveMedicineRequestDto("amoxicillin", "10mg",
                "tablet", MedicineClass.PRESCRIPTION));
        as(dispenser);
        answers.addAll(variantService.sellableHere(group.uid()));

        assertThat(answers).hasSize(12).allSatisfy(p -> {
            assertThat(p.medicine()).isNotNull();
            assertThat(p.medicine().medicineClass()).isEqualTo(MedicineClass.PRESCRIPTION);
            assertThat(p.medicine().genericName()).isEqualTo("amoxicillin");
        });
    }

    // ------------------------------------------------------------------ register

    @Test
    void thePharmacistMayListPlacesForAShelfCount_atTheirOwnBranchOnly() {
        as(pharmacist);
        assertThat(locationController.activeForBranch(branch.getUid())).isNotEmpty();
        assertThatThrownBy(() -> locationController.activeForBranch(other.getUid()))
                .isInstanceOf(com.erp.platform.common.api.ForbiddenException.class);
        for (AppUser refused : List.of(cashier, dispenser)) {
            as(refused);
            assertThatThrownBy(() -> locationController.activeForBranch(branch.getUid()))
                    .isInstanceOf(AccessDeniedException.class);
        }
    }

    @Test
    void aControlledReceiptNeedsABatchNumber() {
        ProductDto morph = medicine("Morphix", "morphine", MedicineClass.CONTROLLED);

        assertThatThrownBy(() -> receive(morph, null, "5")).hasMessageContaining("batch number");
    }

    @Test
    void theRegisterBalanceFollowsBatchStockThroughEveryMovement() {
        ProductDto morph = medicine("Morphix", "morphine", MedicineClass.CONTROLLED);
        receive(morph, "M1", "50");
        settings(PrescriptionAction.RECORD, false);
        checkRegister(morph, "50");

        SalesInvoiceDto voided = sell(dispenser, sessionUid, morph, "3", null, null);
        drainOutbox();
        checkRegister(morph, "47");
        as(dispenser);
        saleService.reverseSale(voided.uid(),
                new VoidInvoiceRequest("wrong item", manager.getUid()));
        drainOutbox();
        checkRegister(morph, "50");

        asRoot();
        StockLocation here = shelf(branch);
        transferService.completeInstant(transferService.create(new CreateStockTransferRequest(
                here.getUid(), shelf(other).getUid(), LocalDate.now(), "INSTANT", null,
                List.of(new CreateStockTransferRequest.LineRequest(morph.uid(), new BigDecimal("5"),
                        null, null, "M1")))).uid());
        drainOutbox();
        checkRegister(morph, "45");

        as(manager);
        String batchUid = jdbc.queryForObject("SELECT uid FROM stock_batches WHERE location_id = ? "
                + "AND product_id = ?", String.class, here.getId(), morph.id());
        String writeOff = writeOffService.create(new StockWriteOffRequest(here.getUid(),
                WriteOffReason.DAMAGE, "dropped", List.of(new StockWriteOffRequest.Line(
                        morph.uid(), batchUid, new BigDecimal("2"))))).uid();
        writeOffService.submit(writeOff);
        asRoot();
        writeOffService.approve(writeOff, null);
        drainOutbox();
        checkRegister(morph, "43");

        as(dispenser);
        offlineService.sync(new OfflineSyncRequest(till.uid(), List.of(),
                List.of(offline("OFF-T1-000004", morph, null)), List.of()));
        drainOutbox();
        ControlledRegisterDto register = checkRegister(morph, "42");

        as(pharmacist);
        var check = registerService.check(new SaveControlledCheckRequestDto(morph.uid(),
                here.getUid(), "M1", new BigDecimal("41"), "one missing", dispenser.getUid()));
        assertThat(check.bookQty()).isEqualByComparingTo("42");
        assertThat(check.difference()).isEqualByComparingTo("-1");
        assertThat(registerService.checks(morph.uid(),
                PageRequest.of(0, 10)).getContent()).hasSize(1);
        assertThat(registerService.dispenses(company.getId(), null, null, true,
                PageRequest.of(0, 10)).getContent()).isNotEmpty();
        assertThat(register.rows()).extracting(r -> r.documentNumber()).doesNotContainNull();
    }

    // ------------------------------------------------------------------ helpers

    private ControlledRegisterDto checkRegister(ProductDto p, String expected) {
        as(pharmacist);
        ControlledRegisterDto register = registerService.register(p.uid(), null, null);
        BigDecimal book = register.balances().stream().map(x -> x.quantity())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal stock = jdbc.queryForObject("SELECT COALESCE(sum(qty_on_hand), 0) FROM "
                + "stock_batches WHERE product_id = ? AND branch_id = ?", BigDecimal.class,
                p.id(), branch.getId());
        assertThat(book).isEqualByComparingTo(expected);
        assertThat(stock).isEqualByComparingTo(expected);
        asRoot();
        return register;
    }

    private void asRoot() {
        RequestContext.set(new RequestContext.Principal(root.getId(), "ph_root", true,
                company.getId(), branch.getId(), null, org.getId()));
    }

    private void as(AppUser user) {
        RequestContext.set(new RequestContext.Principal(user.getId(), user.getUsername(), false,
                company.getId(), branch.getId(), null, org.getId()));
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(user.getUsername(), "n/a", "USER"));
    }

    /** Someone with one shipped role at the main branch, and a sales agent so they can sell. */
    private AppUser member(String username, String role) {
        asRoot();
        AppUser u = new AppUser(username, passwordEncoder.encode("Ph@rmacy!Pass1"), username);
        u.setOrganisationId(org.getId());
        u = users.save(u);
        testData.seedMembership(u.getUid(), company.getUid());
        UserBranch ub = new UserBranch(u.getId(), branch, root.getId());
        ub.markDefault();
        userBranches.save(ub);
        assertThat(jdbc.update("""
                INSERT INTO user_role (uid, user_id, role_id, company_id, branch_id, granted_at,
                                       granted_by, version)
                SELECT ?, ?, r.id, ?, ?, now(), ?, 0 FROM roles r
                WHERE r.code = ? AND r.organisation_id IS NULL""",
                "UR-" + username, u.getId(), company.getId(), branch.getId(), root.getId(), role))
                .isEqualTo(1);
        agentService.create(new CreateAgentRequest(
                company.getId(), PartyType.INDIVIDUAL, "Agent " + username,
                null, null, null, null, null, null, null, null, null, null, null, null,
                AgentKind.INTERNAL, u.getId()));
        permissionResolver.invalidate();
        return u;
    }

    private PosTillDto offlineTill(String name) {
        PosTillDto t = tillService.createTill(
                new CreatePosTillRequest(company.getUid(), branch.getId(), name, null));
        return tillService.setOfflineAllowed(t.uid(), true);
    }

    private void settings(PrescriptionAction action, Boolean secondPerson) {
        asRoot();
        salesSettingsService.update(new UpdateSalesSettingsRequest(company.getUid(), false, null,
                "TZS", false, null, null, null, null, null, null, null, null, null, null, null,
                null, action, secondPerson, null));
    }

    private ProductDto medicine(String name, String generic, MedicineClass medicineClass) {
        asRoot();
        ProductDto dto = productService.create(new CreateProductRequest(
                company.getUid(), null, name, null,
                ProductType.GOODS, true, true, pcsUid, null, VatStatus.STANDARD,
                null, null, null, null, null, null, null, null, null));
        productService.setPrice(dto.uid(), new SetProductPriceRequest(priceListUid,
                new com.erp.platform.common.money.MoneyDto("1000", "TZS")));
        medicineService.save(dto.uid(),
                new SaveMedicineRequestDto(generic, "10mg", "tablet", medicineClass));
        return productService.getByUid(dto.uid());
    }

    private void receive(ProductDto p, String lot, String qty) {
        asRoot();
        directReceipts.receiveDirect(new DirectGoodsReceiptRequest(company.getUid(), supplierUid,
                "TZS", null, List.of(new DirectGoodsReceiptLineRequest(p.uid(), pcsUid,
                        new BigDecimal(qty), new BigDecimal("100"), null, lot, null,
                        lot == null ? null : LocalDate.now().plusYears(1), null))));
        drainOutbox();
    }

    private StockLocation shelf(Branch at) {
        return locations.findById(jdbc.queryForObject("SELECT id FROM stock_locations "
                        + "WHERE branch_id = ? ORDER BY is_default DESC, id LIMIT 1", Long.class,
                at.getId())).orElseThrow();
    }

    private PatientDto patient() {
        as(dispenser);
        PatientDto p = patientService.create(new SavePatientRequestDto(company.getId(), PATIENT,
                "0700000000", null, null));
        asRoot();
        return p;
    }

    private SavePrescriptionRequestDto request(PatientDto patient, ProductDto p, String qty,
                                               int repeats) {
        return new SavePrescriptionRequestDto(company.getId(), patient.uid(), "P-1", "Dr Example",
                null, null, LocalDate.now(), null, repeats, repeats > 0 ? 30 : null,
                List.of(new PrescriptionLineRequestDto(p.uid(), "one daily", new BigDecimal(qty),
                        true)));
    }

    private PrescriptionDto prescription(PatientDto patient, ProductDto p, String qty, int repeats) {
        as(dispenser);
        PrescriptionDto rx = prescriptionService.create(request(patient, p, qty, repeats));
        asRoot();
        return rx;
    }

    private BigDecimal left(PrescriptionDto rx) {
        as(dispenser);
        BigDecimal remaining = prescriptionService.get(rx.uid()).lines().get(0).remainingQty();
        asRoot();
        return remaining;
    }

    private static SaleDispensingDto against(PrescriptionDto rx, ProductDto p, String witnessUid) {
        return new SaleDispensingDto(
                List.of(new SaleDispensingDto.Line(p.id(), rx.lines().get(0).uid(), null)),
                null, witnessUid, null, null);
    }

    private SalesInvoiceDto sell(AppUser who, String session, ProductDto p, String qty,
                                 SaleDispensingDto dispensing, String key) {
        as(who);
        var request = new PosSaleRequest(session, customerId, null, "TZS",
                List.of(new PosSaleRequest.LineItem(p.id(), pcsId, new BigDecimal(qty), null, null)),
                null, new BigDecimal("100000"), null, null, null, null, null, null, null, null,
                dispensing, null, null, null, null, null);
        return saleService.processSale(key, request);
    }

    private OfflineSyncRequest.OfflineSale offline(String number, ProductDto p,
                                                   OfflinePrescriptionDto typed) {
        return new OfflineSyncRequest.OfflineSale(UUID.randomUUID().toString(), number,
                Instant.now().minus(5, ChronoUnit.MINUTES), sessionUid, null, customerId, "TZS",
                List.of(new OfflineSyncRequest.Line(p.id(), pcsId, BigDecimal.ONE,
                        new BigDecimal("1000"), false)),
                List.of(new OfflineSyncRequest.Tender(TenderType.CASH, new BigDecimal("100000"),
                        null)),
                new BigDecimal("1000"), null, null, null, null, typed);
    }

    private String heldRequests(AppUser who) {
        as(who);
        return offlineService.listReviews(OfflineReviewStatus.OPEN, 0, 50).getContent().stream()
                .filter(r -> OfflineReviewKind.HELD.name().equals(String.valueOf(r.kind())))
                .map(String::valueOf)
                .reduce("", String::concat);
    }

    private long rows(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    private static void assertRefused(Runnable action, String code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(PosSaleFlowException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    private void drainOutbox() {
        RequestContext.Principal before = RequestContext.get();
        Set<Long> tried = new HashSet<>();
        for (int pass = 0; pass < 5; pass++) {
            List<Long> pending = domainEventRepo.findAll().stream()
                    .filter(e -> e.getStatus() == DomainEventStatus.PENDING)
                    .map(DomainEvent::getId)
                    .filter(id -> !tried.contains(id))
                    .sorted(Comparator.naturalOrder())
                    .toList();
            if (pending.isEmpty()) {
                break;
            }
            for (Long id : pending) {
                tried.add(id);
                dispatcher.dispatchOne(id);
            }
        }
        RequestContext.set(before);
    }
}
