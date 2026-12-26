package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.stock.domain.dto.BatchChoice;
import com.erp.modules.stock.domain.enums.MovementType;
import com.erp.platform.common.api.ConflictException;
import com.erp.support.ReportQueryTestBase;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Batches follow every stock movement (ADR-0083, #492). March expires before June; both start at 5.
 * After each test the batches still add up to their own history and never exceed the stock on hand.
 */
class StockBatchLedgerIT extends ReportQueryTestBase {

    @Autowired private StockPostingService posting;
    @Autowired private TransactionTemplate tx;

    private long companyId;
    private long product;
    private long shop;
    private long transit;
    private long store;

    @BeforeEach
    void twoBatches() {
        companyId = company.getId();
        product = seed.product(companyId, seed.unit(companyId, "PCS"), "MILK", "Milk", null);
        shop = seed.location(companyId, ownBranch.getId(), "SHOP");
        transit = seed.location(companyId, ownBranch.getId(), "TRANSIT");
        store = seed.location(companyId, ownBranch.getId(), "STORE");
        asRoot();
        receive("MARCH", today().plusDays(10), "5");
        receive("JUNE", today().plusDays(100), "5");
    }

    @AfterEach
    void batchesMatchTheirHistoryAndTheStock() {
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM stock_batches b WHERE b.qty_on_hand <>
                  (SELECT COALESCE(sum(e.quantity), 0) FROM stock_batch_entries e WHERE e.stock_batch_id = b.id)
                """, Long.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM stock_on_hand h WHERE h.quantity >= 0 AND h.quantity <
                  (SELECT COALESCE(sum(b.qty_on_hand), 0) FROM stock_batches b
                    WHERE b.location_id = h.location_id AND b.product_id = h.product_id)
                """, Long.class)).isZero();
    }

    @Test
    void aSaleUsesTheBatchThatExpiresFirst_andItsVoidPutsTheSameBatchesBack() {
        move(shop, "-5", MovementType.SALE_ISSUE, "SALES_INVOICE", "INV1");
        assertThat(lots(shop)).containsExactly("JUNE=5", "MARCH=0");
        move(shop, "-2", MovementType.SALE_ISSUE, "SALES_INVOICE", "INV2");
        assertThat(lots(shop)).containsExactly("JUNE=3", "MARCH=0");

        move(shop, "5", MovementType.SALE_REVERSAL, "SALES_INVOICE", "INV1");
        assertThat(lots(shop)).containsExactly("JUNE=3", "MARCH=5");
        move(shop, "2", MovementType.SALE_REVERSAL, "SALES_INVOICE", "INV2");
        assertThat(lots(shop)).containsExactly("JUNE=5", "MARCH=5");
    }

    @Test
    void aTransferCarriesItsBatches_evenWhenAnotherTransferIsOnTheRoad() {
        transferLeg("TRF1", shop, transit, "6");           // March 5, June 1
        transferLeg("TRF2", shop, transit, "2");           // June 2
        assertThat(lots(shop)).containsExactly("JUNE=2", "MARCH=0");
        assertThat(lots(transit)).containsExactly("JUNE=3", "MARCH=5");

        transferLeg("TRF2", transit, store, "2");          // its own June, not the other one's March
        assertThat(lots(store)).containsExactly("JUNE=2");
        transferLeg("TRF1", transit, store, "6");
        assertThat(lots(store)).containsExactly("JUNE=3", "MARCH=5");
        assertThat(lots(transit)).containsExactly("JUNE=0", "MARCH=0");
    }

    @Test
    void aNamedBatchIsUsed_orRefusedWhenItHasTooLittle() {
        adjust("-2", BatchChoice.of("JUNE"));
        assertThat(lots(shop)).containsExactly("JUNE=3", "MARCH=5");
        assertThatThrownBy(() -> adjust("-4", BatchChoice.of("JUNE")))
                .isInstanceOf(ConflictException.class).hasMessageContaining("only 3 in stock");
        assertThatThrownBy(() -> adjust("-1", BatchChoice.of("NOPE")))
                .isInstanceOf(ConflictException.class).hasMessageContaining("only 0 in stock");

        adjust("4", new BatchChoice("NEW", null, today().plusDays(1)));
        adjust("-4", null);
        assertThat(lots(shop)).containsExactly("JUNE=3", "MARCH=5", "NEW=0");
    }

    @Test
    void stockWithNoBatchIsUsedAfterInDateBatches_andBeforeExpiredOnes() {
        receive("OLD", today().minusDays(1), "4");
        adjust("3", null);                                   // no batch
        adjust("-13", null);                                 // 5 + 5 + the 3 with no batch
        assertThat(lots(shop)).containsExactly("JUNE=0", "MARCH=0", "OLD=4");
        adjust("-6", null);                                  // oversold: the batch stops at zero
        assertThat(lots(shop)).containsExactly("JUNE=0", "MARCH=0", "OLD=0");
        assertThat(jdbc.queryForObject("SELECT quantity FROM stock_on_hand WHERE location_id = ?",
                BigDecimal.class, shop)).isEqualByComparingTo("-2");
    }

    @Test
    void aProductionIssueReversalPutsBackWhatTheWorkOrderUsed() {
        move(shop, "-7", MovementType.PRODUCTION_ISSUE, "WORK_ORDER", "WO1");
        move(shop, "3", MovementType.PRODUCTION_ISSUE_REVERSAL, "WORK_ORDER", "WO1");
        assertThat(lots(shop)).containsExactly("JUNE=3", "MARCH=3");
    }

    /** V59 had left this movement type out of the database's list, so every such issue failed. */
    @Test
    void stockCanBeIssuedToAProjectAgain() {
        move(shop, "-1", MovementType.ISSUE_TO_PROJECT, "PROJECT", "PRJ1");
        assertThat(lots(shop)).containsExactly("JUNE=5", "MARCH=4");
    }

    private void receive(String lot, LocalDate expiry, String qty) {
        tx.executeWithoutResult(s -> post(shop, qty, MovementType.GOODS_RECEIPT, "GOODS_RECEIPT",
                "GRN" + lot, null, new BatchChoice(lot, null, expiry)));
    }

    private void transferLeg(String transfer, long from, long to, String qty) {
        tx.executeWithoutResult(s -> {
            post(from, "-" + qty, MovementType.TRANSFER_OUT, "STOCK_TRANSFER", transfer, null, null);
            post(to, qty, MovementType.TRANSFER_IN, "STOCK_TRANSFER", transfer, null, null);
        });
    }

    private void adjust(String qty, BatchChoice batch) {
        tx.executeWithoutResult(s ->
                post(shop, qty, MovementType.ADJUSTMENT, null, null, "OTHER", batch));
    }

    private void move(long location, String qty, MovementType type, String docType, String docUid) {
        tx.executeWithoutResult(s -> post(location, qty, type, docType, docUid, null, null));
    }

    private void post(long location, String qty, MovementType type, String docType, String docUid,
                      String reason, BatchChoice batch) {
        posting.post(companyId, ownBranch.getId(), location, product, new BigDecimal(qty), type, null,
                docType, docUid, reason, null, Instant.now(), root.getId(), null, null, null, null,
                null, null, batch);
    }

    private List<String> lots(long location) {
        return jdbc.queryForList("""
                SELECT lot_number || '=' || trim_scale(qty_on_hand) FROM stock_batches
                 WHERE location_id = ? ORDER BY lot_number
                """, String.class, location);
    }
}
