package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.products.domain.dto.ProductBulkPackDto;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.stock.domain.dto.CreateStockTransferRequest;
import com.erp.modules.stock.domain.dto.StockTransferDto;
import com.erp.modules.stock.domain.entity.StockOnHand;
import com.erp.modules.stock.domain.entity.StockTransferLine;
import com.erp.modules.stock.domain.entity.StockLocation;
import com.erp.modules.stock.domain.entity.StockTransfer;
import com.erp.modules.stock.domain.enums.LocationType;
import com.erp.modules.stock.domain.enums.StockTransferStatus;
import com.erp.modules.stock.repository.StockLocationRepository;
import com.erp.modules.stock.repository.StockOnHandRepository;
import com.erp.modules.stock.repository.StockTransferLineRepository;
import com.erp.modules.stock.repository.StockTransferRepository;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link StockTransferServiceImpl} branch/location name enrichment.
 *
 * <p>A branch manager could not see WHICH branch/location a stock transfer moved stock between —
 * only the internal numeric ids travelled in the DTO. Fixed by resolving
 * sourceBranchName/sourceBranchCode/destBranchName/destBranchCode/sourceLocationName/
 * destLocationName at read time via {@link BranchRepository}/{@link StockLocationRepository},
 * mirroring {@code SalesOrderServiceImpl.buildDto}.
 *
 * <p>Only the enrichment path (getByUid) is exercised here; the rest of
 * {@link StockTransferServiceImpl} is covered by its dedicated *IT suites.
 */
@ExtendWith(MockitoExtension.class)
class StockTransferServiceImplTest {

    @Mock StockTransferRepository transfers;
    @Mock StockTransferLineRepository transferLines;
    @Mock StockOnHandRepository onHands;
    @Mock StockPostingService posting;
    @Mock InventoryValuationService valuation;
    @Mock com.erp.modules.products.service.ProductService productService;
    @Mock LocationResolver locationResolver;
    @Mock WarehouseNumberGenerator numberGenerator;
    @Mock com.erp.platform.events.OutboxPublisher outbox;
    @Mock ScopeGuard scopeGuard;
    @Mock com.erp.platform.audit.AuditService audit;
    @Mock BranchRepository branches;
    @Mock StockLocationRepository locations;
    @Mock com.erp.modules.stock.repository.StockTransferLineSerialRepository lineSerials;
    @Mock StockSerialService serialService;

    @InjectMocks StockTransferServiceImpl service;

    private static final Long COMPANY_ID    = 1L;
    private static final Long SRC_BRANCH_ID = 10L;
    private static final Long DST_BRANCH_ID = 20L;
    private static final Long SRC_LOC_ID    = 100L;
    private static final Long DST_LOC_ID    = 200L;

    @BeforeEach
    void setUp() {
        RequestContext.set(new RequestContext.Principal(
                1L, "tester", false, COMPANY_ID, SRC_BRANCH_ID, "127.0.0.1"));
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void getByUid_resolvesSourceAndDestBranchAndLocationNames() {
        StockTransfer transfer = transferWithId(700L, "STUID00000000000000000001");
        when(transfers.findByUid("STUID00000000000000000001")).thenReturn(Optional.of(transfer));
        when(transferLines.findByStockTransferIdOrderByLineNoAsc(700L)).thenReturn(List.of());
        when(branches.findById(SRC_BRANCH_ID)).thenReturn(Optional.of(branch("SRC-01", "Source Branch")));
        when(branches.findById(DST_BRANCH_ID)).thenReturn(Optional.of(branch("DST-01", "Dest Branch")));
        when(locations.findById(SRC_LOC_ID)).thenReturn(Optional.of(location("Source Store")));
        when(locations.findById(DST_LOC_ID)).thenReturn(Optional.of(location("Dest Store")));

        StockTransferDto dto = service.getByUid("STUID00000000000000000001");

        assertThat(dto.sourceBranchId()).isEqualTo(SRC_BRANCH_ID);
        assertThat(dto.sourceBranchName()).isEqualTo("Source Branch");
        assertThat(dto.sourceBranchCode()).isEqualTo("SRC-01");
        assertThat(dto.sourceLocationName()).isEqualTo("Source Store");
        assertThat(dto.destBranchId()).isEqualTo(DST_BRANCH_ID);
        assertThat(dto.destBranchName()).isEqualTo("Dest Branch");
        assertThat(dto.destBranchCode()).isEqualTo("DST-01");
        assertThat(dto.destLocationName()).isEqualTo("Dest Store");
    }

    @Test
    void getByUid_namesNull_whenBranchAndLocationRowsMissing() {
        StockTransfer transfer = transferWithId(701L, "STUID00000000000000000002");
        when(transfers.findByUid("STUID00000000000000000002")).thenReturn(Optional.of(transfer));
        when(transferLines.findByStockTransferIdOrderByLineNoAsc(701L)).thenReturn(List.of());
        when(branches.findById(SRC_BRANCH_ID)).thenReturn(Optional.empty());
        when(branches.findById(DST_BRANCH_ID)).thenReturn(Optional.empty());
        when(locations.findById(SRC_LOC_ID)).thenReturn(Optional.empty());
        when(locations.findById(DST_LOC_ID)).thenReturn(Optional.empty());

        StockTransferDto dto = service.getByUid("STUID00000000000000000002");

        assertThat(dto.sourceBranchName()).isNull();
        assertThat(dto.sourceBranchCode()).isNull();
        assertThat(dto.sourceLocationName()).isNull();
        assertThat(dto.destBranchName()).isNull();
        assertThat(dto.destBranchCode()).isNull();
        assertThat(dto.destLocationName()).isNull();
        // never throws — missing rows degrade to null names, they never fail the read.
    }

    // -------------------------------------------------------------------------
    // create(): the unit and the value the line carries (Kilimanjaro 2026-09-12 #5)
    // -------------------------------------------------------------------------

    /**
     * Both fields were passed as null at create and nothing has ever written them since — the
     * columns are {@code updatable = false}. The storekeeper saw the result: a permanently blank
     * Unit column, and a Value column that rendered 0.00 because the screen coerced null to zero.
     */
    @Test
    void create_snapshotsTheBaseUnitAndThelineValue() {
        List<StockTransferLine> saved = stubCreate(new BigDecimal("1500.00"));

        service.create(new CreateStockTransferRequest(
                "SRCLOCUID0000000000000001", "DSTLOCUID0000000000000001",
                LocalDate.now(), "INSTANT", null,
                List.of(new CreateStockTransferRequest.LineRequest(
                        "PRODUID00000000000000001", new BigDecimal("4"), null, null))));

        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getUnitName()).isEqualTo("Bottle");
        assertThat(saved.get(0).getValueAmount()).isEqualByComparingTo("6000.00");
    }

    /**
     * An uncosted product has an UNKNOWN value, not a zero one. Storing zero would put a confident
     * 0.00 on a transfer document for goods that are worth something — the same rule the sales
     * margin fix settled: what the system cannot know, it says it cannot know.
     */
    @Test
    void create_leavesTheValueNullWhenTheProductHasNeverBeenCosted() {
        List<StockTransferLine> saved = stubCreate(null);

        service.create(new CreateStockTransferRequest(
                "SRCLOCUID0000000000000001", "DSTLOCUID0000000000000001",
                LocalDate.now(), "INSTANT", null,
                List.of(new CreateStockTransferRequest.LineRequest(
                        "PRODUID00000000000000001", new BigDecimal("4"), null, null))));

        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getUnitName()).isEqualTo("Bottle");
        assertThat(saved.get(0).getValueAmount()).isNull();
    }

    /**
     * A pack unit multiplies into base units. avg_cost is held PER BASE UNIT, so the line value must
     * be priced off the converted quantity — pricing "2 cartons" at the cost of 2 pieces understates
     * the line by the pack factor, and the transfer document then reports a fraction of what moved.
     */
    @Test
    void create_convertsAPackUnitToBaseUnitsAndPricesOffTheConvertedQuantity() {
        List<StockTransferLine> saved = stubCreate(new BigDecimal("1500.00"));
        when(productService.listBulkPacks("PRODUID00000000000000001")).thenReturn(List.of(
                new ProductBulkPackDto(9L, "PACKUID00000000000000001", 5L,
                        "UNITUID00000000000000CTN", "CTN", "Carton",
                        new BigDecimal("12"), null, false, false, List.of())));

        service.create(new CreateStockTransferRequest(
                "SRCLOCUID0000000000000001", "DSTLOCUID0000000000000001",
                LocalDate.now(), "INSTANT", null,
                List.of(new CreateStockTransferRequest.LineRequest(
                        "PRODUID00000000000000001", new BigDecimal("2"),
                        "UNITUID00000000000000CTN", null))));

        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getUnitName()).isEqualTo("Carton");
        // What the storekeeper typed stays as typed …
        assertThat(saved.get(0).getQtyTransferred()).isEqualByComparingTo("2");
        // … and what actually moves is 24 pieces.
        assertThat(saved.get(0).getQtyTransferredBase()).isEqualByComparingTo("24");
        // 24 x 1500, not 2 x 1500.
        assertThat(saved.get(0).getValueAmount()).isEqualByComparingTo("36000.00");
    }

    /** An omitted unit means the base unit — what every transfer meant before units were selectable. */
    @Test
    void create_treatsAnAbsentUnitAsTheBaseUnit() {
        List<StockTransferLine> saved = stubCreate(new BigDecimal("1500.00"));

        service.create(new CreateStockTransferRequest(
                "SRCLOCUID0000000000000001", "DSTLOCUID0000000000000001",
                LocalDate.now(), "INSTANT", null,
                List.of(new CreateStockTransferRequest.LineRequest(
                        "PRODUID00000000000000001", new BigDecimal("4"), null, null))));

        assertThat(saved.get(0).getUnitName()).isEqualTo("Bottle");
        assertThat(saved.get(0).getQtyTransferredBase()).isEqualByComparingTo("4");
    }

    // -------------------------------------------------------------------------
    // V116: the user-entered reference unit cost (owner 2026-11-21)
    // -------------------------------------------------------------------------

    /**
     * The typed cost is stored per ONE of the line's unit, rounded HALF_UP to 4 dp like every
     * other amount in the module — and it changes NOTHING about the system value, which still
     * comes off the moving average (ADR-0028 D-2/D-5).
     */
    @Test
    void create_storesTheEnteredUnitCostRoundedAndLeavesTheSystemValueAlone() {
        List<StockTransferLine> saved = stubCreate(new BigDecimal("1500.00"));
        when(productService.listBulkPacks("PRODUID00000000000000001")).thenReturn(List.of(
                new ProductBulkPackDto(9L, "PACKUID00000000000000001", 5L,
                        "UNITUID00000000000000CTN", "CTN", "Carton",
                        new BigDecimal("12"), null, false, false, List.of())));

        StockTransferDto dto = service.create(new CreateStockTransferRequest(
                "SRCLOCUID0000000000000001", "DSTLOCUID0000000000000001",
                LocalDate.now(), "INSTANT", null,
                List.of(new CreateStockTransferRequest.LineRequest(
                        "PRODUID00000000000000001", new BigDecimal("2"),
                        "UNITUID00000000000000CTN", new BigDecimal("20000.123456")))));

        assertThat(saved.get(0).getEnteredUnitCost()).isEqualByComparingTo("20000.1235");
        assertThat(saved.get(0).getEnteredUnitCost().scale()).isEqualTo(4);
        // The system figure is exactly what it is without an entered cost: 24 pieces x 1500.
        assertThat(saved.get(0).getValueAmount()).isEqualByComparingTo("36000.00");
        assertThat(dto.lines().get(0).unitCost()).isEqualByComparingTo("18000");
        // Entered value = entered cost x qty in the line's own unit (2 cartons).
        assertThat(dto.lines().get(0).enteredUnitCost()).isEqualByComparingTo("20000.1235");
        assertThat(dto.lines().get(0).enteredValue()).isEqualByComparingTo("40000.2470");
    }

    /** Not entered is not free: both entered fields stay null, never 0.00. */
    @Test
    void create_leavesTheEnteredCostNullWhenNoneWasTyped() {
        List<StockTransferLine> saved = stubCreate(new BigDecimal("1500.00"));

        StockTransferDto dto = service.create(new CreateStockTransferRequest(
                "SRCLOCUID0000000000000001", "DSTLOCUID0000000000000001",
                LocalDate.now(), "INSTANT", null,
                List.of(new CreateStockTransferRequest.LineRequest(
                        "PRODUID00000000000000001", new BigDecimal("4"), null, null))));

        assertThat(saved.get(0).getEnteredUnitCost()).isNull();
        assertThat(dto.lines().get(0).enteredUnitCost()).isNull();
        assertThat(dto.lines().get(0).enteredValue()).isNull();
    }

    /** A zero cost is a real answer (e.g. free samples) and round-trips as zero. */
    @Test
    void create_acceptsAZeroEnteredCost() {
        List<StockTransferLine> saved = stubCreate(new BigDecimal("1500.00"));

        StockTransferDto dto = service.create(new CreateStockTransferRequest(
                "SRCLOCUID0000000000000001", "DSTLOCUID0000000000000001",
                LocalDate.now(), "INSTANT", null,
                List.of(new CreateStockTransferRequest.LineRequest(
                        "PRODUID00000000000000001", new BigDecimal("4"), null, BigDecimal.ZERO))));

        assertThat(saved.get(0).getEnteredUnitCost()).isEqualByComparingTo("0");
        assertThat(dto.lines().get(0).enteredValue()).isEqualByComparingTo("0");
    }

    /**
     * An unrecognised unit is REFUSED, never quietly treated as the base unit. Defaulting would
     * accept "2 cartons" and move 2 bottles, and nobody would find out until a stock count came up
     * short weeks later.
     */
    @Test
    void create_refusesAUnitThatIsNotTheBaseUnitOrAConfiguredPack() {
        stubUpToProductLookup();
        when(productService.listBulkPacks("PRODUID00000000000000001")).thenReturn(List.of());

        assertThatThrownBy(() -> service.create(new CreateStockTransferRequest(
                "SRCLOCUID0000000000000001", "DSTLOCUID0000000000000001",
                LocalDate.now(), "INSTANT", null,
                List.of(new CreateStockTransferRequest.LineRequest(
                        "PRODUID00000000000000001", new BigDecimal("2"),
                        "UNITUID0000000000000BOGUS", null)))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Choose the item's own unit or one of its pack sizes");
    }

    // -------------------------------------------------------------------------
    // Unit cost on the read model (Kilimanjaro 2026-09-13: "bado haionyeshi unit price")
    // -------------------------------------------------------------------------

    /**
     * The printed note showed a total but no price per item. The price has to be per whatever the
     * line is COUNTED in — a carton line priced per bottle beside a carton quantity is a document
     * that does not add up.
     */
    @Test
    void toDto_pricesOneOfWhateverTheLineIsCountedIn() {
        StockTransfer t = transferWithId(700L, "STUID00000000000000000001");
        when(transfers.findByUid("STUID00000000000000000001")).thenReturn(Optional.of(t));
        when(transferLines.findByStockTransferIdOrderByLineNoAsc(700L)).thenReturn(List.of(
                // 2 cartons, 36,000 in total -> 18,000 a carton (not 1,500 a bottle).
                lineOf(new BigDecimal("2"), new BigDecimal("24"), new BigDecimal("36000.0000"))));

        StockTransferDto dto = service.getByUid("STUID00000000000000000001");

        assertThat(dto.lines().get(0).unitCost()).isEqualByComparingTo("18000");
        assertThat(dto.lines().get(0).valueAmount()).isEqualByComparingTo("36000.0000");
    }

    /** An uncosted line has no price either — null, never 0.00, which would read as "free". */
    @Test
    void toDto_leavesThePriceUnknownWhenTheLineWasNeverCosted() {
        StockTransfer t = transferWithId(700L, "STUID00000000000000000001");
        when(transfers.findByUid("STUID00000000000000000001")).thenReturn(Optional.of(t));
        when(transferLines.findByStockTransferIdOrderByLineNoAsc(700L)).thenReturn(List.of(
                lineOf(new BigDecimal("2"), new BigDecimal("24"), null)));

        StockTransferDto dto = service.getByUid("STUID00000000000000000001");

        assertThat(dto.lines().get(0).unitCost()).isNull();
    }

    private static StockTransferLine lineOf(BigDecimal qty, BigDecimal qtyBase, BigDecimal value) {
        StockTransferLine l = new StockTransferLine(
                700L, COMPANY_ID, (short) 1, 5L, "P001", "Konyagi 500ml",
                null, "Carton", qty, qtyBase, value, "TZS", 1L);
        ReflectionTestUtils.setField(l, "id", 1L);
        ReflectionTestUtils.setField(l, "uid", "STLUID0000000000000000001");
        return l;
    }

    /**
     * Stubs everything create() touches and captures the lines it saves.
     *
     * @param avgCost the running average the source stock carries, or null for never costed
     */
    // -------------------------------------------------------------------------
    // STK-26: no service items, no duplicate lines — refused before anything is saved
    // -------------------------------------------------------------------------

    private void stubLocationsOnly() {
        StockLocation src = location("Main Store");
        ReflectionTestUtils.setField(src, "id", SRC_LOC_ID);
        StockLocation dst = location("Bar Counter");
        ReflectionTestUtils.setField(dst, "id", DST_LOC_ID);
        when(locationResolver.resolveLocation("SRCLOCUID0000000000000001", COMPANY_ID)).thenReturn(src);
        when(locationResolver.resolveLocation("DSTLOCUID0000000000000001", COMPANY_ID)).thenReturn(dst);
    }

    @Test
    void create_sameProductOnTwoLines_refused_stk26() {
        stubLocationsOnly();
        when(productService.getByUid("PRODUID00000000000000001")).thenReturn(product());

        assertThatThrownBy(() -> service.create(new CreateStockTransferRequest(
                "SRCLOCUID0000000000000001", "DSTLOCUID0000000000000001",
                LocalDate.now(), "INSTANT", null,
                List.of(new CreateStockTransferRequest.LineRequest(
                                "PRODUID00000000000000001", new BigDecimal("4"), null, null),
                        new CreateStockTransferRequest.LineRequest(
                                "PRODUID00000000000000001", new BigDecimal("2"), null, null)))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("more than one line");
        verify(transfers, never()).save(any());
    }

    @Test
    void create_serviceItem_refused_stk26() {
        stubLocationsOnly();
        ProductDto service0 = org.mockito.Mockito.mock(ProductDto.class);
        when(service0.stockable()).thenReturn(false);
        when(service0.name()).thenReturn("Delivery fee");
        when(productService.getByUid("PRODUID00000000000000002")).thenReturn(service0);

        assertThatThrownBy(() -> service.create(new CreateStockTransferRequest(
                "SRCLOCUID0000000000000001", "DSTLOCUID0000000000000001",
                LocalDate.now(), "INSTANT", null,
                List.of(new CreateStockTransferRequest.LineRequest(
                        "PRODUID00000000000000002", new BigDecimal("1"), null, null)))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Delivery fee is not a stock item");
        verify(transfers, never()).save(any());
    }

    private List<StockTransferLine> stubCreate(BigDecimal avgCost) {
        stubUpToProductLookup();

        StockOnHand soh = new StockOnHand(COMPANY_ID, SRC_BRANCH_ID, SRC_LOC_ID, 5L);
        ReflectionTestUtils.setField(soh, "avgCost", avgCost);
        when(onHands.findByCompanyIdAndProductId(COMPANY_ID, 5L)).thenReturn(List.of(soh));

        List<StockTransferLine> saved = new ArrayList<>();
        when(transferLines.save(any(StockTransferLine.class))).thenAnswer(inv -> {
            StockTransferLine l = inv.getArgument(0);
            saved.add(l);
            return l;
        });
        when(transferLines.findByStockTransferIdOrderByLineNoAsc(700L)).thenReturn(saved);
        return saved;
    }

    /**
     * Only what create() touches BEFORE the unit is resolved. Split out because the refusal path
     * throws there, and stubbing the save calls it never reaches trips Mockito's strict stubbing.
     */
    private void stubUpToProductLookup() {
        StockLocation src = location("Main Store");
        ReflectionTestUtils.setField(src, "id", SRC_LOC_ID);
        StockLocation dst = location("Bar Counter");
        ReflectionTestUtils.setField(dst, "id", DST_LOC_ID);
        ReflectionTestUtils.setField(dst, "branchId", DST_BRANCH_ID);

        when(locationResolver.resolveLocation("SRCLOCUID0000000000000001", COMPANY_ID))
                .thenReturn(src);
        when(locationResolver.resolveLocation("DSTLOCUID0000000000000001", COMPANY_ID))
                .thenReturn(dst);
        when(numberGenerator.nextTransfer(COMPANY_ID)).thenReturn("TRF-0001");
        when(transfers.save(any(StockTransfer.class))).thenAnswer(inv -> {
            StockTransfer t = inv.getArgument(0);
            ReflectionTestUtils.setField(t, "id", 700L);
            ReflectionTestUtils.setField(t, "uid", "STUID00000000000000000001");
            return t;
        });
        when(productService.getByUid("PRODUID00000000000000001")).thenReturn(product());
    }

    /** Base unit "Bottle" is the field under test; everything else is irrelevant padding. */
    private static ProductDto product() {
        return new ProductDto(5L, "PRODUID00000000000000001", COMPANY_ID,
                "P001", "Konyagi 500ml", null, null,
                true, true, false, false, false, null, null, "Bottle",
                null, null, null,
                null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, false, null, null,
                false, null, null, null);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    // -------------------------------------------------------------------------
    // STK-05 (owner ruling 2026-10-10): dispatch from the source branch, receive at the destination
    // -------------------------------------------------------------------------

    private static StockTransfer inTransitTransfer(Long id, String uid, boolean dispatched) {
        StockTransfer t = new StockTransfer(COMPANY_ID, "TRF-0002", "IN_TRANSIT",
                SRC_BRANCH_ID, SRC_LOC_ID, DST_BRANCH_ID, DST_LOC_ID,
                LocalDate.now(), null, 1L);
        ReflectionTestUtils.setField(t, "id", id);
        ReflectionTestUtils.setField(t, "uid", uid);
        if (dispatched) {
            t.dispatch(1L);
        }
        return t;
    }

    private static void actAs(boolean root, Long branchId) {
        RequestContext.set(new RequestContext.Principal(
                1L, "tester", root, COMPANY_ID, branchId, "127.0.0.1"));
    }

    @Test
    void receive_fromSourceBranch_refusedWithSwitchBranchMessage_stk05() {
        StockTransfer t = inTransitTransfer(800L, "STUID00000000000000000800", true);
        when(transfers.findByUid(t.getUid())).thenReturn(Optional.of(t));
        when(branches.findByIdAndCompany_Id(DST_BRANCH_ID, COMPANY_ID)).thenReturn(Optional.of(branch("DST-01", "Arusha")));
        actAs(false, SRC_BRANCH_ID);

        assertThatThrownBy(() -> service.receive(t.getUid()))
                .isInstanceOf(com.erp.platform.common.api.ForbiddenException.class)
                .hasMessage("Switch to Arusha to receive this transfer.");
        verify(outbox, never()).publish(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void receive_fromDestinationBranch_allowed_stk05() {
        StockTransfer t = inTransitTransfer(801L, "STUID00000000000000000801", true);
        when(transfers.findByUid(t.getUid())).thenReturn(Optional.of(t));
        actAs(false, DST_BRANCH_ID);

        StockTransferDto dto = service.receive(t.getUid());

        assertThat(dto.status()).isEqualTo(StockTransferStatus.RECEIVED);
    }

    @Test
    void receive_byRootFromAnyBranch_allowed_stk05() {
        StockTransfer t = inTransitTransfer(802L, "STUID00000000000000000802", true);
        when(transfers.findByUid(t.getUid())).thenReturn(Optional.of(t));
        actAs(true, SRC_BRANCH_ID);

        assertThat(service.receive(t.getUid()).status()).isEqualTo(StockTransferStatus.RECEIVED);
    }

    @Test
    void dispatch_fromDestinationBranch_refused_stk05() {
        StockTransfer t = inTransitTransfer(803L, "STUID00000000000000000803", false);
        when(transfers.findByUid(t.getUid())).thenReturn(Optional.of(t));
        when(branches.findByIdAndCompany_Id(SRC_BRANCH_ID, COMPANY_ID)).thenReturn(Optional.of(branch("SRC-01", "Dar es Salaam")));
        actAs(false, DST_BRANCH_ID);

        assertThatThrownBy(() -> service.dispatch(t.getUid()))
                .isInstanceOf(com.erp.platform.common.api.ForbiddenException.class)
                .hasMessage("Switch to Dar es Salaam to dispatch this transfer.");
        assertThat(t.getStatus()).isEqualTo(StockTransferStatus.DRAFT);
    }

    @Test
    void completeInstant_fromDestinationBranch_refused_stk05() {
        StockTransfer t = transferWithId(804L, "STUID00000000000000000804"); // INSTANT
        when(transfers.findByUid(t.getUid())).thenReturn(Optional.of(t));
        when(branches.findByIdAndCompany_Id(SRC_BRANCH_ID, COMPANY_ID)).thenReturn(Optional.of(branch("SRC-01", "Dar es Salaam")));
        actAs(false, DST_BRANCH_ID);

        assertThatThrownBy(() -> service.completeInstant(t.getUid()))
                .isInstanceOf(com.erp.platform.common.api.ForbiddenException.class)
                .hasMessageContaining("Switch to Dar es Salaam");
    }

    private static StockTransfer transferWithId(Long id, String uid) {
        StockTransfer t = new StockTransfer(COMPANY_ID, "TRF-0001", "INSTANT",
                SRC_BRANCH_ID, SRC_LOC_ID, DST_BRANCH_ID, DST_LOC_ID,
                LocalDate.now(), null, 1L);
        ReflectionTestUtils.setField(t, "id", id);
        ReflectionTestUtils.setField(t, "uid", uid);
        return t;
    }

    /** Company param intentionally null — only name/code are read by the enrichment path. */
    private static Branch branch(String code, String name) {
        return new Branch(null, code, name);
    }

    private static StockLocation location(String name) {
        return new StockLocation(COMPANY_ID, SRC_BRANCH_ID, "LOC-01", name,
                LocationType.WAREHOUSE, true, 1L);
    }
}
