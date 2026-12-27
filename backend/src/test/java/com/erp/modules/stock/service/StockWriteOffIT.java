package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.gl.repository.GlConfigRepository;
import com.erp.modules.gl.repository.JournalLineRepository;
import com.erp.modules.gl.service.ChartOfAccountService;
import com.erp.modules.gl.service.FiscalCalendarService;
import com.erp.modules.gl.service.GlConfigService;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.notifications.service.NotificationScanner;
import com.erp.modules.notifications.service.NotificationTypeSeeder;
import com.erp.modules.stock.domain.dto.BatchChoice;
import com.erp.modules.stock.domain.dto.BatchReportRowDto;
import com.erp.modules.stock.domain.dto.LotTraceDto;
import com.erp.modules.stock.domain.dto.StockWriteOffDto;
import com.erp.modules.stock.domain.dto.StockWriteOffRequest;
import com.erp.modules.stock.domain.dto.WriteOffClaimRequest;
import com.erp.modules.stock.domain.enums.ClaimStatus;
import com.erp.modules.stock.domain.enums.MovementType;
import com.erp.modules.stock.domain.enums.WriteOffReason;
import com.erp.modules.stock.domain.enums.WriteOffStatus;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import com.erp.support.ReportQueryTestBase;
import com.erp.support.ReportSeed;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionTemplate;

/** Write-offs, the batch report, lot trace and the near-expiry alert (ADR-0083, #492). */
class StockWriteOffIT extends ReportQueryTestBase {

    @Autowired private StockPostingService posting;
    @Autowired private StockWriteOffService service;
    @Autowired private StockWriteOffReadQuery read;
    @Autowired private BatchReportQuery report;
    @Autowired private NotificationScanner scanner;
    @Autowired private NotificationTypeSeeder typeSeeder;
    @Autowired private ChartOfAccountService chartOfAccountService;
    @Autowired private FiscalCalendarService fiscalCalendarService;
    @Autowired private GlConfigService glConfigService;
    @Autowired private GlConfigRepository glConfigRepo;
    @Autowired private JournalLineRepository journalLines;
    @Autowired private InventoryGlSeeder inventoryGlSeeder;
    @Autowired private TransactionTemplate tx;

    private long companyId;
    private long product;
    private long shop;
    private AppUser approver;

    @BeforeEach
    void stockInTwoBatchesAndSomeWithNone() {
        companyId = company.getId();
        product = seed.product(companyId, seed.unit(companyId, "PCS"), "MILK", "Milk", null);
        shop = seed.location(companyId, ownBranch.getId(), "SHOP");

        AppUser a = new AppUser("wro_approver", passwordEncoder.encode("WroAppr@1!Xx"), "Approver");
        a.setRoot(true);
        a.setOrganisationId(org.getId());
        approver = users.save(a);

        asRoot();
        chartOfAccountService.seedDefaults(companyId);
        fiscalCalendarService.seedCurrentYear(companyId);
        glConfigService.seedDefaults(companyId);
        inventoryGlSeeder.seedDefaults(companyId);

        move("5", MovementType.GOODS_RECEIPT, "GOODS_RECEIPT", "GRN1",
                new BatchChoice("OLD", null, today().minusDays(2)));
        move("5", MovementType.GOODS_RECEIPT, "GOODS_RECEIPT", "GRN2",
                new BatchChoice("SOON", null, today().plusDays(10)));
        move("3", MovementType.ADJUSTMENT, null, null, null);
        jdbc.update("UPDATE stock_on_hand SET avg_cost = 100, on_hand_value = quantity * 100");
    }

    @Test
    void approvingTakesTheNamedBatchAndTheStockWithNone_andBooksABalancedJournal() {
        StockWriteOffDto doc = submitted(line("OLD", "4"), line(null, "2"));
        assertThat(doc.number()).startsWith("WRO-");
        assertThat(doc.totalValue()).isEqualByComparingTo("600");
        assertThat(doc.submittedByMe()).isTrue();

        asApprover();
        // Before posting: an estimate at today's average cost.
        assertThat(read.getByUid(doc.uid()).totalValue()).isEqualByComparingTo("600");
        assertThat(read.getByUid(doc.uid()).submittedByMe()).isFalse();
        StockWriteOffDto posted = service.approve(doc.uid(), "seen");

        assertThat(posted.status()).isEqualTo(WriteOffStatus.POSTED);
        assertThat(posted.totalValue()).isEqualByComparingTo("600");
        assertThat(posted.decidedByName()).isEqualTo("Approver");
        assertThat(posted.lines()).extracting(l -> l.lotNumber()).containsExactly("OLD", null);
        assertThat(lots()).containsExactly("OLD=1", "SOON=5");
        assertThat(onHand()).isEqualByComparingTo("7");
        assertThat(balance(GlConfigKey.STOCK_ADJUSTMENT)).isEqualByComparingTo("600");
        assertThat(balance(GlConfigKey.INVENTORY)).isEqualByComparingTo("-600");
        assertThat(jdbc.queryForObject("SELECT sum(debit_amount) - sum(credit_amount) "
                + "FROM journal_lines", BigDecimal.class)).isEqualByComparingTo("0");
        assertThat(read.summary(today(), today())).singleElement().satisfies(r -> {
            assertThat(r.documents()).isEqualTo(1);
            assertThat(r.quantity()).isEqualByComparingTo("6");
            assertThat(r.value()).isEqualByComparingTo("600");
        });

        assertThatThrownBy(() -> service.approve(doc.uid(), null))
                .isInstanceOf(IllegalStateException.class);
        assertThat(onHand()).isEqualByComparingTo("7");
    }

    @Test
    void aDraftIsReplaced_listed_rejected_andAPostedOneClaimed() {
        asRoot();
        String location = uid("stock_locations", shop);
        StockWriteOffDto draft = service.create(new StockWriteOffRequest(location,
                WriteOffReason.SHRINKAGE, "wet", List.of(line("OLD", "1"))));
        StockWriteOffDto changed = service.update(draft.uid(), new StockWriteOffRequest(location,
                WriteOffReason.RECALL, null, List.of(line("SOON", "2"), line(null, "1"))));
        assertThat(changed.lines()).extracting(l -> l.lotNumber()).containsExactly("SOON", null);
        service.submit(draft.uid());
        asApprover();
        assertThat(service.reject(draft.uid(), "count again").status())
                .isEqualTo(WriteOffStatus.REJECTED);
        assertThat(onHand()).isEqualByComparingTo("13");

        StockWriteOffDto other = submitted(line("OLD", "1"));
        asApprover();
        service.approve(other.uid(), null);
        asRoot();
        long supplier = seed.supplier(companyId, "S1", "Dairy Ltd");
        StockWriteOffDto claimed = service.claim(other.uid(), new WriteOffClaimRequest(
                uid("suppliers", supplier), ClaimStatus.OPEN, "CL-1"));
        assertThat(claimed.claimSupplierName()).isEqualTo("Dairy Ltd");

        assertThat(read.list(null, null, today(), today(), false, PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(2);
        assertThat(read.list(WriteOffStatus.POSTED, WriteOffReason.EXPIRY, null, null, false,
                PageRequest.of(0, 10)).getContent()).extracting(StockWriteOffDto::uid)
                .containsExactly(other.uid());
        assertThat(read.getByUid(draft.uid()).decisionNote()).isEqualTo("count again");

        // Without the right to see them all, only one's own (KitchenBatchIT has the rest).
        asClerk();
        assertThatThrownBy(() -> read.getByUid(other.uid())).isInstanceOf(NotFoundException.class);
        assertThat(read.list(null, null, null, null, false, PageRequest.of(0, 10))).isEmpty();
    }

    @Test
    void theSubmitterMayNotApprove_rootIncluded() {
        StockWriteOffDto doc = submitted(line("OLD", "1"));

        assertThatThrownBy(() -> service.approve(doc.uid(), null))
                .isInstanceOf(ForbiddenException.class);
        assertThat(onHand()).isEqualByComparingTo("13");
    }

    @Test
    void twoApprovalsAtOnce_postOnce() {
        StockWriteOffDto doc = submitted(line("OLD", "1"));
        List<CompletableFuture<Boolean>> both = List.of(approveOnAnotherThread(doc.uid()),
                approveOnAnotherThread(doc.uid()));

        assertThat(both.stream().map(CompletableFuture::join)).containsExactlyInAnyOrder(true, false);
        assertThat(onHand()).isEqualByComparingTo("12");
    }

    @Test
    void aLineWithoutABatchIsRefusedWhenOnlyBatchedStockIsLeft() {
        StockWriteOffDto doc = submitted(line(null, "4"));
        asApprover();

        assertThatThrownBy(() -> service.approve(doc.uid(), null))
                .isInstanceOf(ConflictException.class).hasMessageContaining("without a batch");
        assertThatThrownBy(() -> move("-4", MovementType.ADJUSTMENT, null, null, BatchChoice.NO_BATCH))
                .isInstanceOf(ConflictException.class).hasMessageContaining("has no batch");
        assertThat(lots()).containsExactly("OLD=5", "SOON=5");
        assertThat(onHand()).isEqualByComparingTo("13");
    }

    @Test
    void theReportShowsWhatHasExpiredAndWhatIsNear_withoutCostForThoseWhoMayNotSeeIt() {
        assertThat(report.report(null, null, "ALL", PageRequest.of(0, 10)).getContent())
                .extracting(BatchReportRowDto::lotNumber, BatchReportRowDto::status,
                        BatchReportRowDto::daysLeft)
                .containsExactly(tuple("OLD", "EXPIRED", -2),
                        tuple("SOON", "NEAR", 10));
        assertThat(report.report(ownBranch.getUid(), null, "NEAR", PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(1);
        assertThat(report.summary(null, null).expiredValue()).isEqualByComparingTo("500");

        jdbc.update("UPDATE products SET near_expiry_days = 5 WHERE id = ?", product);
        assertThat(report.summary(null, null).nearQtyCount()).isZero();

        asClerk();
        assertThat(report.report(null, null, "ALL", PageRequest.of(0, 10)).getContent())
                .allSatisfy(r -> assertThat(r.value()).isNull());
    }

    @Test
    void theTraceNamesTheCustomerWhoBoughtTheLot() {
        long customer = seed.customer(companyId, "C1", "Asha");
        jdbc.update("UPDATE customers SET phone = '0700000001' WHERE id = ?", customer);
        ReportSeed.Invoice sale = seed.invoice(companyId, ownBranch.getId(), customer,
                seed.agent(companyId, "A1", "Till"), null, root.getId(), "FINALISED", at(0, 9));
        move("-2", MovementType.SALE_ISSUE, "SALES_INVOICE", sale.uid(), BatchChoice.of("SOON"));

        LotTraceDto trace = report.trace(uid("products", product), "SOON");

        assertThat(trace.product().name()).isEqualTo("Milk");
        assertThat(trace.onHand()).isEqualByComparingTo("3");
        assertThat(trace.received()).isEqualByComparingTo("5");
        assertThat(trace.sold()).isEqualByComparingTo("2");
        assertThat(trace.movements()).last().satisfies(m -> {
            assertThat(m.partyName()).isEqualTo("Asha");
            assertThat(m.partyPhone()).isEqualTo("0700000001");
            assertThat(m.documentNumber()).startsWith("INV-");
            assertThat(m.quantity()).isEqualByComparingTo("-2");
        });
    }

    @Test
    void eachBatchIsAnnouncedOncePerState() {
        typeSeeder.seedDefaults(companyId);
        RequestContext.clear();

        scanner.scan();
        scanner.scan();

        assertThat(jdbc.queryForList("SELECT condition_key FROM notification_scan_markers "
                + "WHERE type_key = 'NEAR_EXPIRY' ORDER BY 1", String.class))
                .hasSize(2)
                .anyMatch(k -> k.endsWith(":EXPIRED"))
                .anyMatch(k -> k.endsWith(":NEAR"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification_deliveries "
                + "WHERE type_key = 'NEAR_EXPIRY'", Long.class)).isEqualTo(2);
    }

    private StockWriteOffDto submitted(StockWriteOffRequest.Line... lines) {
        asRoot();
        StockWriteOffDto doc = service.create(new StockWriteOffRequest(
                uid("stock_locations", shop), WriteOffReason.EXPIRY, null, Arrays.asList(lines)));
        return service.submit(doc.uid());
    }

    private StockWriteOffRequest.Line line(String lot, String qty) {
        String batch = lot == null ? null : jdbc.queryForObject(
                "SELECT uid FROM stock_batches WHERE lot_number = ?", String.class, lot);
        return new StockWriteOffRequest.Line(uid("products", product), batch, new BigDecimal(qty));
    }

    private CompletableFuture<Boolean> approveOnAnotherThread(String uid) {
        return CompletableFuture.supplyAsync(() -> {
            asApprover();
            try {
                service.approve(uid, null);
                return true;
            } catch (RuntimeException refused) {
                return false;
            } finally {
                RequestContext.clear();
            }
        });
    }

    private void asApprover() {
        RequestContext.set(new RequestContext.Principal(approver.getId(), "wro_approver", true,
                companyId, ownBranch.getId(), null, org.getId()));
    }

    private String uid(String table, long id) {
        return seed.uidOf(table, id);
    }

    private void move(String qty, MovementType type, String docType, String docUid,
                      BatchChoice batch) {
        tx.executeWithoutResult(s -> posting.post(companyId, ownBranch.getId(), shop, product,
                new BigDecimal(qty), type, null, docType, docUid,
                type == MovementType.ADJUSTMENT ? "OTHER" : null, null, Instant.now(), root.getId(),
                null, null, null, null, null, null, batch));
    }

    private BigDecimal onHand() {
        return jdbc.queryForObject("SELECT quantity FROM stock_on_hand WHERE location_id = ?",
                BigDecimal.class, shop);
    }

    private BigDecimal balance(GlConfigKey key) {
        BigDecimal b = journalLines.accountBalance(companyId, glConfigRepo
                .findByCompanyIdAndConfigKey(companyId, key).orElseThrow().getAccountId());
        return b == null ? BigDecimal.ZERO : b;
    }

    private List<String> lots() {
        return jdbc.queryForList("SELECT lot_number || '=' || trim_scale(qty_on_hand) "
                + "FROM stock_batches ORDER BY lot_number", String.class);
    }
}
