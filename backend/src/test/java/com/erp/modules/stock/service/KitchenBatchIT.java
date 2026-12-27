package com.erp.modules.stock.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.erp.api.StockWriteOffController;
import com.erp.modules.gl.domain.enums.GlConfigKey;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.sales.domain.dto.IngredientUseReportDto;
import com.erp.modules.sales.service.IngredientUseQuery;
import com.erp.modules.stock.domain.dto.BatchChoice;
import com.erp.modules.stock.domain.dto.CreateStockCountRequest;
import com.erp.modules.stock.domain.dto.EnterCountRequest;
import com.erp.modules.stock.domain.dto.KitchenBatchDto;
import com.erp.modules.stock.domain.dto.KitchenBatchPreviewDto;
import com.erp.modules.stock.domain.dto.KitchenBatchRequest;
import com.erp.modules.stock.domain.dto.StockCountDto;
import com.erp.modules.stock.domain.dto.StockWriteOffDto;
import com.erp.modules.stock.domain.dto.StockWriteOffRequest;
import com.erp.modules.stock.domain.enums.KitchenBatchStatus;
import com.erp.modules.stock.domain.enums.MovementType;
import com.erp.modules.stock.domain.enums.WriteOffReason;
import com.erp.modules.stock.domain.enums.WriteOffStatus;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import com.erp.support.KitchenTestBase;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

/** Kitchen batches, kitchen write-offs and the ingredient-use report (ADR-0085 B-1, B-4, B-5, B-6). */
class KitchenBatchIT extends KitchenTestBase {

    @Autowired private KitchenBatchService service;
    @Autowired private KitchenBatchReadQuery read;
    @Autowired private StockWriteOffService writeOffs;
    @Autowired private StockWriteOffController writeOffApi;
    @Autowired private StockCountService counts;
    @Autowired private StockPostingService posting;
    @Autowired private IngredientUseQuery ingredientUse;
    @Autowired private TransactionTemplate tx;

    private long sauce;

    /** One kg of sauce: 0.5 kg of clean tomato (80% of what is bought) and 0.1 kg of onion. */
    @BeforeEach
    void sauce() {
        sauce = seed.product(companyId, kg, "SAUCE", "Sauce", null);
        jdbc.update("UPDATE products SET made_in_batches = true WHERE id = ?", sauce);
        component(sauce, tomato, "0.5", "80");
        component(sauce, onion, "0.1", "100");
    }

    @Test
    void makingABatchMovesCostFromIngredientsToTheItem_andTheStockTotalStaysTheSame() {
        BigDecimal before = totalStockValue();

        KitchenBatchDto batch = make("4", null);

        assertThat(batch.number()).isEqualTo("KB-0001");
        assertThat(batch.status()).isEqualTo(KitchenBatchStatus.POSTED);
        assertThat(batch.lines()).extracting(KitchenBatchDto.Line::productName,
                        l -> l.plannedQuantity().stripTrailingZeros(),
                        l -> l.quantity().stripTrailingZeros(), l -> l.value().stripTrailingZeros())
                .containsExactlyInAnyOrder(
                        tuple("Tomato", bd("2.5"), bd("2.5"), bd("2.5E+2")),
                        tuple("Onion", bd("0.4"), bd("0.4"), bd("20.1333")));
        assertThat(batch.totalCost()).isEqualByComparingTo("270.1333");
        assertThat(batch.unitCost()).isEqualByComparingTo("67.5333");
        assertThat(batch.lotNumber()).isNull();
        assertThat(onHand(tomato)).isEqualByComparingTo("7.5");
        assertThat(onHand(onion)).isEqualByComparingTo("3.6");
        assertThat(onHand(sauce)).isEqualByComparingTo("4");
        assertThat(valueOf(sauce)).isEqualByComparingTo("270.1333");
        assertThat(avgOf(sauce)).isEqualByComparingTo("67.5333");
        assertThat(avgOf(tomato)).isEqualByComparingTo("100");
        assertThat(totalStockValue()).isEqualByComparingTo(before);
        assertThat(journalCount()).isZero();
        assertThat(jdbc.queryForList("SELECT movement_type FROM stock_movements "
                + "WHERE source_document_uid = ? ORDER BY id", String.class, batch.uid()))
                .containsExactly("PRODUCTION_ISSUE", "PRODUCTION_ISSUE", "PRODUCTION_RECEIPT");

        // A second batch at another cost: the average moves, the total still does not.
        jdbc.update("UPDATE stock_on_hand SET avg_cost = 130, on_hand_value = quantity * 130 "
                + "WHERE product_id = ?", tomato);
        before = totalStockValue();
        assertThat(make("3", null).number()).isEqualTo("KB-0002");
        assertThat(totalStockValue()).isEqualByComparingTo(before);
        assertThat(read.list(null, today(), today(), PageRequest.of(0, 10)).getContent())
                .extracting(KitchenBatchDto::number).containsExactly("KB-0002", "KB-0001");
        assertThat(read.list(null, today().plusDays(1), null, PageRequest.of(0, 10))).isEmpty();
    }

    @Test
    void theSameKeyMakesOneBatch_evenWhenSentTwiceAtOnce() {
        List<CompletableFuture<KitchenBatchDto>> both = List.of(makeOnAnotherThread(),
                makeOnAnotherThread());

        assertThat(both.stream().map(f -> f.join().uid()).distinct()).hasSize(1);
        assertThat(make("2", "key-1").uid()).isEqualTo(both.get(0).join().uid());
        assertThat(onHand(sauce)).isEqualByComparingTo("2");
        assertThat(onHand(tomato)).isEqualByComparingTo("8.75");
        assertThatThrownBy(() -> make("3", "key-1")).isInstanceOf(ConflictException.class);
    }

    @Test
    void reversingPutsBackExactlyWhatWasTaken_once_andNotAfterSomeWasUsed() {
        BigDecimal tomatoes = valueOf(tomato);
        BigDecimal onions = valueOf(onion);
        KitchenBatchDto batch = make("4", null);

        KitchenBatchDto reversed = service.reverse(batch.uid(), "Wrong item");

        assertThat(reversed.status()).isEqualTo(KitchenBatchStatus.REVERSED);
        assertThat(reversed.reverseReason()).isEqualTo("Wrong item");
        assertThat(onHand(tomato)).isEqualByComparingTo("10");
        assertThat(valueOf(tomato)).isEqualByComparingTo(tomatoes);
        assertThat(onHand(onion)).isEqualByComparingTo("4");
        assertThat(valueOf(onion)).isEqualByComparingTo(onions);
        assertThat(onHand(sauce)).isEqualByComparingTo("0");
        assertThat(valueOf(sauce)).isEqualByComparingTo("0");
        assertThat(journalCount()).isZero();
        assertThatThrownBy(() -> service.reverse(batch.uid(), "Again"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("already been reversed");

        KitchenBatchDto used = make("4", null);
        move(sauce, "-1", MovementType.SALE_ISSUE, null, null);
        move(sauce, "5", MovementType.GOODS_RECEIPT, null, null);   // other stock is not this batch
        assertThatThrownBy(() -> service.reverse(used.uid(), "Late"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already been used");
        assertThat(onHand(tomato)).isEqualByComparingTo("7.5");
    }

    @Test
    void shortStockIsRefusedByName_andChangesNothing() {
        KitchenBatchPreviewDto preview = service.preview(uid(sauce), bd("20"), null, storeUid());
        assertThat(preview.lines()).extracting(KitchenBatchPreviewDto.Line::productName,
                        l -> l.quantity().stripTrailingZeros(), l -> l.shortBy().stripTrailingZeros())
                .containsExactlyInAnyOrder(tuple("Tomato", bd("12.5"), bd("2.5")),
                        tuple("Onion", bd("2"), BigDecimal.ZERO));

        assertThatThrownBy(() -> make("20", null)).isInstanceOf(ConflictException.class)
                .hasMessageContaining("Tomato (needs 12.5, has 10)");
        assertThat(onHand(tomato)).isEqualByComparingTo("10");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM kitchen_batches", Long.class)).isZero();
    }

    @Test
    void whatWasReallyUsedReplacesTheRecipe_andBadLinesAreRefused() {
        long salt = ingredient("SALT", "Salt", "1", null);   // no cost yet
        BigDecimal before = totalStockValue();

        KitchenBatchDto batch = service.create(request("4", null, List.of(line(tomato, "3"),
                line(onion, "0"), line(salt, "0.05"))));

        assertThat(batch.lines()).extracting(KitchenBatchDto.Line::productName,
                        l -> l.plannedQuantity().stripTrailingZeros(), KitchenBatchDto.Line::value)
                .containsExactly(tuple("Tomato", bd("2.5"), bd("300.0000")),
                        tuple("Salt", BigDecimal.ZERO, null));
        assertThat(batch.totalCost()).isEqualByComparingTo("300");
        assertThat(onHand(salt)).isEqualByComparingTo("0.95");
        assertThat(onHand(onion)).isEqualByComparingTo("4");
        assertThat(totalStockValue()).isEqualByComparingTo(before);

        refused("listed twice", line(tomato, "1"), line(tomato, "1"));
        refused("ingredient of itself", line(sauce, "1"));
        refused("at least one ingredient", line(tomato, "0"));
        jdbc.update("UPDATE products SET serial_tracked = true WHERE id = ?", salt);
        refused("serial number", line(salt, "1"));
        assertThatThrownBy(() -> service.create(new KitchenBatchRequest(null, storeUid(), uid(tomato),
                bd("1"), null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not made in batches");
    }

    @Test
    void batchTrackedIngredientsAreUsedOldestFirst_andComeBackToTheirOwnBatches() {
        jdbc.update("UPDATE products SET lot_tracked = true, expiry_tracked = true WHERE id IN (?, ?)",
                tomato, sauce);
        jdbc.update("UPDATE stock_on_hand SET quantity = 0, on_hand_value = 0 WHERE product_id = ?",
                tomato);
        move(tomato, "2", MovementType.GOODS_RECEIPT, null,
                new BatchChoice("LATE", null, today().plusDays(20)));
        move(tomato, "2", MovementType.GOODS_RECEIPT, null,
                new BatchChoice("EARLY", null, today().plusDays(3)));
        jdbc.update("UPDATE stock_on_hand SET on_hand_value = quantity * 100 WHERE product_id = ?",
                tomato);

        assertThatThrownBy(() -> make("4", null)).hasMessageContaining("expiry date");
        KitchenBatchDto batch = service.create(new KitchenBatchRequest(null, storeUid(), uid(sauce),
                bd("4"), null, null, today().plusDays(2), "Morning", null));

        assertThat(lots(tomato)).containsExactly("EARLY=0", "LATE=1.5");
        assertThat(batch.lotNumber()).isEqualTo("KB-0001");
        assertThat(batch.expiryDate()).isEqualTo(today().plusDays(2));
        assertThat(lots(sauce)).containsExactly("KB-0001=4");
        assertThatThrownBy(() -> service.create(new KitchenBatchRequest(null, storeUid(), uid(sauce),
                bd("1"), null, "KB-0001", today().plusDays(9), null, null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("another expiry date");

        service.reverse(batch.uid(), "Spilt");
        assertThat(lots(tomato)).containsExactly("EARLY=2", "LATE=2");
        assertThat(lots(sauce)).containsExactly("KB-0001=0");
    }

    @Test
    void aCookMakesABatchWithoutSeeingCost_andOnlyTheManagerReversesIt() {
        as(cook);
        KitchenBatchDto batch = make("1", null);
        assertThat(batch.createdByName()).isEqualTo("Cook");
        assertThat(batch.totalCost()).isNull();
        assertThat(batch.lines()).allSatisfy(l -> assertThat(l.value()).isNull());
        assertThatThrownBy(() -> service.reverse(batch.uid(), "x"))
                .isInstanceOf(ForbiddenException.class);

        as(manager);
        assertThat(read.getByUid(batch.uid()).totalCost()).isEqualByComparingTo("67.5333");
        assertThat(service.reverse(batch.uid(), "x").reversedByName()).isEqualTo("Manager");

        asClerk();
        assertThatThrownBy(() -> make("1", null)).isInstanceOf(ForbiddenException.class);

        as(cook);
        String elsewhere = seed.uidOf("stock_locations",
                seed.location(companyId, otherBranch.getId(), "ELSE"));
        assertThatThrownBy(() -> service.create(new KitchenBatchRequest(null, elsewhere, uid(sauce),
                bd("1"), null, null, null, null, null)))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aWastedDishIsWrittenOffAsItsIngredients_afterASecondPersonApproves() {
        long salad = seed.product(companyId, kg, "SALAD", "Salad", null);
        component(salad, tomato, "0.4", "80");
        component(salad, sauce, "0.1", "100");   // itself a recipe: taken as itself
        make("2", null);
        BigDecimal tomatoes = onHand(tomato);

        as(cook);
        StockWriteOffDto doc = writeOffs.create(new StockWriteOffRequest(storeUid(),
                WriteOffReason.WASTE, "Dropped", List.of(
                        new StockWriteOffRequest.Line(uid(salad), null, bd("2")),
                        new StockWriteOffRequest.Line(uid(tomato), null, bd("1")))));
        writeOffs.submit(doc.uid());
        assertThatThrownBy(() -> writeOffs.approve(doc.uid(), null))
                .isInstanceOf(ForbiddenException.class);
        assertThat(onHand(tomato)).isEqualByComparingTo(tomatoes);

        as(manager);
        StockWriteOffDto posted = writeOffs.approve(doc.uid(), "Seen");

        assertThat(posted.note()).contains("Dropped").contains("2 x Salad");
        assertThat(onHand(tomato)).isEqualByComparingTo(tomatoes.subtract(bd("2")));
        assertThat(onHand(sauce)).isEqualByComparingTo("1.8");
        BigDecimal cost = bd("200").add(bd("0.2").multiply(avgOf(sauce)))
                .setScale(4, java.math.RoundingMode.HALF_UP);
        assertThat(balance(GlConfigKey.FOOD_WASTE)).isEqualByComparingTo(cost);
        assertThat(balance(GlConfigKey.INVENTORY)).isEqualByComparingTo(cost.negate());
        assertThat(balance(GlConfigKey.STOCK_ADJUSTMENT)).isEqualByComparingTo("0");
        assertThat(jdbc.queryForList("SELECT DISTINCT reason_code FROM stock_movements "
                + "WHERE source_document_uid = ?", String.class, doc.uid())).containsExactly("WASTE");

        // A batch item is written off as itself, and staff meals have their own account.
        asRoot();
        StockWriteOffDto meal = writeOffs.create(new StockWriteOffRequest(storeUid(),
                WriteOffReason.STAFF_MEAL, null,
                List.of(new StockWriteOffRequest.Line(uid(sauce), null, bd("1")))));
        writeOffs.submit(meal.uid());
        as(manager);
        assertThat(writeOffs.approve(meal.uid(), null).lines()).singleElement()
                .satisfies(l -> assertThat(l.productName()).isEqualTo("Sauce"));
        assertThat(balance(GlConfigKey.STAFF_MEALS)).isEqualByComparingTo(avgOf(sauce));
        assertThat(balance(GlConfigKey.FOOD_WASTE)).isEqualByComparingTo(cost);
    }

    /** Through the controller, so that the permission on each address is checked too. */
    @Test
    void aCookRecordsWasteWithNoLocationAndSeesOnlyTheirOwn_andTheManagerApproves() {
        jdbc.update("UPDATE products SET lot_tracked = true, expiry_tracked = true WHERE id = ?",
                tomato);
        jdbc.update("UPDATE stock_on_hand SET quantity = 0, on_hand_value = 0 WHERE product_id = ?",
                tomato);
        move(tomato, "2", MovementType.GOODS_RECEIPT, null,
                new BatchChoice("LATE", null, today().plusDays(20)));
        move(tomato, "2", MovementType.GOODS_RECEIPT, null,
                new BatchChoice("EARLY", null, today().plusDays(3)));
        jdbc.update("UPDATE stock_on_hand SET on_hand_value = quantity * 100, avg_cost = 100 "
                + "WHERE product_id = ?", tomato);
        AppUser otherCook = member("k_cook2", "Other cook", "KITCHEN");

        signIn(otherCook);
        String others = writeOffApi.create(waste(null, "0.5")).uid();
        String cellar = seed.uidOf("stock_locations",
                seed.location(companyId, ownBranch.getId(), "CELLAR"));
        assertThat(writeOffApi.update(others, waste(cellar, "0.5")).locationUid()).isEqualTo(cellar);
        assertThat(writeOffApi.update(others, waste(null, "0.4")).locationUid())
                .as("a draft keeps its own location").isEqualTo(cellar);

        signIn(cook);
        StockWriteOffDto doc = writeOffApi.create(waste(null, "1"));
        assertThat(doc.locationUid()).isEqualTo(storeUid());
        doc = writeOffApi.update(doc.uid(), waste(" ", "3"));
        assertThat(doc.locationUid()).isEqualTo(storeUid());
        String uid = doc.uid();
        assertThat(writeOffApi.submit(uid).status()).isEqualTo(WriteOffStatus.SUBMITTED);
        assertThat(listed(false)).containsExactly(uid);
        assertThat(listed(true)).containsExactly(uid);
        assertThat(writeOffApi.get(uid).lines()).singleElement()
                .satisfies(l -> assertThat(l.value()).isNull());
        assertThat(writeOffApi.get(uid).totalValue()).isNull();
        assertThatThrownBy(() -> writeOffApi.get(others)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> writeOffApi.approve(uid, null))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> writeOffApi.summary(null, null))
                .isInstanceOf(AccessDeniedException.class);
        String elsewhere = seed.uidOf("stock_locations",
                seed.location(companyId, otherBranch.getId(), "ELSE"));
        assertThatThrownBy(() -> writeOffApi.create(waste(elsewhere, "1")))
                .isInstanceOf(ForbiddenException.class);
        assertThat(onHand(tomato)).isEqualByComparingTo("4");

        signIn(manager);
        assertThat(listed(false)).containsExactlyInAnyOrder(uid, others);
        assertThat(listed(true)).isEmpty();
        String own = writeOffApi.create(waste(null, "0.1")).uid();
        assertThat(listed(true)).containsExactly(own);
        assertThat(writeOffApi.approve(uid, null).status()).isEqualTo(WriteOffStatus.POSTED);

        assertThat(lots(tomato)).as("earliest expiry first").containsExactly("EARLY=0", "LATE=1");
        assertThat(onHand(tomato)).isEqualByComparingTo("1");
        assertThat(balance(GlConfigKey.FOOD_WASTE)).isEqualByComparingTo("300");
        assertThat(balance(GlConfigKey.INVENTORY)).isEqualByComparingTo("-300");
    }

    private StockWriteOffRequest waste(String locationUid, String quantity) {
        return new StockWriteOffRequest(locationUid, WriteOffReason.WASTE, null,
                List.of(new StockWriteOffRequest.Line(uid(tomato), null, bd(quantity))));
    }

    private List<String> listed(boolean mine) {
        return writeOffApi.list(null, null, null, null, mine, PageRequest.of(0, 20)).data().stream()
                .map(StockWriteOffDto::uid).toList();
    }

    private void signIn(AppUser user) {
        as(user);
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(user.getUsername(), null, List.of()));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void otherWriteOffReasonsStillTakeTheItemItself() {
        long salad = ingredient("SALAD", "Salad", "3", "10");
        component(salad, tomato, "0.4", "80");
        StockWriteOffDto doc = writeOffs.create(new StockWriteOffRequest(storeUid(),
                WriteOffReason.EXPIRY, null,
                List.of(new StockWriteOffRequest.Line(uid(salad), null, bd("2")))));
        assertThat(doc.lines()).singleElement()
                .satisfies(l -> assertThat(l.productName()).isEqualTo("Salad"));
    }

    @Test
    void ingredientUseTiesOutToMovementsAndToACount() {
        move(tomato, "5", MovementType.GOODS_RECEIPT, null, null);
        move(tomato, "-2", MovementType.SALE_ISSUE, null, null);
        move(tomato, "0.5", MovementType.SALE_REVERSAL, null, null);
        service.create(request("4", null, List.of(line(tomato, "3"))));   // the recipe says 2.5
        KitchenBatchDto undone = make("1", null);
        service.reverse(undone.uid(), "Not made");
        StockWriteOffDto waste = writeOffs.create(new StockWriteOffRequest(storeUid(),
                WriteOffReason.WASTE, null,
                List.of(new StockWriteOffRequest.Line(uid(tomato), null, bd("0.25")))));
        writeOffs.submit(waste.uid());
        as(manager);
        writeOffs.approve(waste.uid(), null);

        // On hand 10 + 5 - 2 + 0.5 - 3 - 0.25 = 10.25; an opened crate is counted as 9.4 (B-6).
        asRoot();
        StockCountDto count = counts.create(new CreateStockCountRequest(storeUid(), LocalDate.now(),
                "CYCLE", List.of(uid(tomato)), null));
        counts.enterCount(count.uid(), new EnterCountRequest(List.of(new EnterCountRequest.LineEntry(
                count.lines().get(0).id(), bd("9.4"), null))));
        counts.post(count.uid(), LocalDate.now());
        assertThat(onHand(tomato)).isEqualByComparingTo("9.4");

        IngredientUseReportDto report =
                ingredientUse.ingredientUse(companyId, today(), today(), ownBranch.getUid(), null);
        IngredientUseReportDto.Row t = row(report, "Tomato");
        assertThat(t.opening()).isEqualByComparingTo("10");
        assertThat(t.received()).isEqualByComparingTo("5");
        assertThat(t.transfers()).isEqualByComparingTo("0");
        assertThat(t.closing()).isEqualByComparingTo("9.4");
        assertThat(t.actualUse()).isEqualByComparingTo("5.6");
        assertThat(t.expectedUse()).isEqualByComparingTo("4");      // sold 1.5, batch 2.5
        assertThat(t.waste()).isEqualByComparingTo("0.25");
        assertThat(t.staffMeals()).isEqualByComparingTo("0");
        assertThat(t.difference()).isEqualByComparingTo("1.35");    // 0.5 over the recipe, 0.85 lost
        assertThat(t.differenceValue()).isEqualByComparingTo(
                bd("1.35").multiply(avgOf(tomato)).setScale(4, java.math.RoundingMode.HALF_UP));
        assertThat(t.counted()).isTrue();
        assertThat(row(report, "Sauce").received()).isEqualByComparingTo("4");
        assertThat(row(report, "Sauce").counted()).isFalse();
        assertThat(report.totals().differenceValue()).isEqualByComparingTo(report.rows().stream()
                .map(IngredientUseReportDto.Row::differenceValue)
                .filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add));

        // Yesterday closed with what today opened with; by category it is the bar report.
        jdbc.update("UPDATE stock_movements SET occurred_at = occurred_at - interval '1 day' "
                + "WHERE product_id = ? AND movement_type = 'GOODS_RECEIPT'", tomato);
        jdbc.update("UPDATE products SET category = 'Bar ' WHERE id = ?", tomato);
        IngredientUseReportDto bar = ingredientUse.ingredientUse(companyId, today().minusDays(1),
                today().minusDays(1), null, "bar");
        assertThat(bar.rows()).singleElement().satisfies(r -> {
            assertThat(r.opening()).isEqualByComparingTo("10");
            assertThat(r.closing()).isEqualByComparingTo("15");
            assertThat(r.actualUse()).isEqualByComparingTo("0");
        });
        assertThat(ingredientUse.ingredientUse(companyId, today(), today(), null, "food").rows())
                .isEmpty();
        asClerk();
        assertThatThrownBy(() -> ingredientUse.ingredientUse(companyId, today(), today(),
                otherBranch.getUid(), null)).isInstanceOf(ForbiddenException.class);
    }

    private static IngredientUseReportDto.Row row(IngredientUseReportDto report, String name) {
        return report.rows().stream().filter(r -> r.productName().equals(name)).findFirst()
                .orElseThrow();
    }

    private void refused(String message, KitchenBatchRequest.Line... lines) {
        assertThatThrownBy(() -> service.create(request("1", null, List.of(lines))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(message);
    }

    private KitchenBatchDto make(String quantity, String key) {
        return service.create(request(quantity, key, null));
    }

    private KitchenBatchRequest request(String quantity, String key,
                                        List<KitchenBatchRequest.Line> lines) {
        return new KitchenBatchRequest(null, storeUid(), uid(sauce), bd(quantity), lines, null, null,
                null, key);
    }

    private KitchenBatchRequest.Line line(long product, String quantity) {
        return new KitchenBatchRequest.Line(uid(product), bd(quantity));
    }

    private CompletableFuture<KitchenBatchDto> makeOnAnotherThread() {
        return CompletableFuture.supplyAsync(() -> {
            asRoot();
            try {
                return make("2", "key-1");
            } finally {
                RequestContext.clear();
            }
        });
    }

    private void move(long product, String quantity, MovementType type, String docUid,
                      BatchChoice batch) {
        tx.executeWithoutResult(s -> posting.post(companyId, ownBranch.getId(), store, product,
                bd(quantity), type, null, null, docUid, null, null, Instant.now(), root.getId(),
                null, null, null, null, null, null, batch));
    }
}
