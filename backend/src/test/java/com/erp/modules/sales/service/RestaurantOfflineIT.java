package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.sales.domain.dto.AddRestaurantOrderLineRequest;
import com.erp.modules.sales.domain.dto.BillRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CancelRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CloseSessionRequest;
import com.erp.modules.sales.domain.dto.CreatePosTillRequest;
import com.erp.modules.sales.domain.dto.CreatePrepStationRequest;
import com.erp.modules.sales.domain.dto.CreateRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CreateRestaurantTableRequest;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest.BilledLine;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest.OfflineOrderLine;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest.OfflineRestaurant;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest.OfflineRestaurantOrder;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest.OfflineSale;
import com.erp.modules.sales.domain.dto.OfflineSyncRequest.OfflineTip;
import com.erp.modules.sales.domain.dto.OfflineSyncResultDto;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.SaveModifierGroupRequest;
import com.erp.modules.sales.domain.dto.SetSoldOutRequest;
import com.erp.modules.sales.domain.dto.UpdateRestaurantSettingsRequest;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
import com.erp.modules.sales.domain.dto.VoidRestaurantOrderLineRequest;
import com.erp.modules.sales.domain.enums.OfflineReviewStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderLineStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.modules.sales.domain.enums.RestaurantVoidOutcome;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.security.RequestContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.erp.platform.common.domain.Ulid;
import com.erp.modules.sales.domain.dto.MergeRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.SplitRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.ServiceChargeChangeRequest;
import com.erp.modules.sales.domain.dto.UpdateRestaurantOrderLineRequest;
import com.erp.modules.sales.domain.dto.UpdateRestaurantOrderRequest;
import com.erp.modules.subscription.service.SubscriptionGate;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** A restaurant that keeps selling without internet (ADR-0085 D): what the sync does with it. */
class RestaurantOfflineIT extends RestaurantItSupport {

    @Autowired PosOfflineSyncService offline;
    @Autowired RestaurantSettingsService settings;
    @Autowired SoldOutService soldOut;
    @Autowired SubscriptionGate subscriptionGate;
    @Autowired ZReadBreakdownQuery zread;
    @Autowired ObjectMapper mapper;
    @Autowired SalesInvoiceService salesInvoices;
    @Autowired com.erp.platform.security.PermissionResolver permissionResolver;

    private String tillUid;

    @BeforeEach
    void aMainTillWithServiceCharge() {
        setRootCtx();
        grantRole(cashierId, "CASHIER");
        permissionResolver.invalidateUser(cashierId);
        tillUid = jdbc.queryForObject("SELECT uid FROM pos_tills WHERE company_id = ?", String.class,
                company.getId());
        tillService.setOfflineAllowed(tillUid, true);
        tillService.setRestaurantOfflineMain(tillUid, true);
        ProductDto charge = serviceItem("Service charge");
        settings.update(null, new UpdateRestaurantSettingsRequest(new BigDecimal("10"), null, null,
                charge.uid(), null, null, null));
        stock(tacos, latte);
        setCashierCtx();
    }

    // ------------------------------------------------------------------ the samples file

    @Test
    void theSamplesGiveExactlyTheirTotals_andSendingThemTwiceRecordsThingsOnce() throws IOException {
        JsonNode file = mapper.readTree(Files.readString(
                Path.of("..", "docs", "decisions", "0085-offline-samples.json")));

        for (JsonNode sample : file.get("samples")) {
            String json = sample.get("request").toString();
            JsonNode before = sample.get("serverOrderBefore");
            if (before != null) {
                RestaurantOrderDto order = openWith(tacos);
                orders.send(order.uid());
                String lineUid = orders.get(order.uid()).lines().get(0).uid();
                json = json.replace(before.get("orderUid").asText(), order.uid())
                        .replace(before.get("lines").get(0).get("uid").asText(), lineUid);
            }
            OfflineSyncRequest request = mapper.readValue(fill(json), OfflineSyncRequest.class);
            BigDecimal cashBefore = expectedCash();

            OfflineSyncResultDto first = offline.sync(request);
            JsonNode response = sample.get("response");
            JsonNode totals = sample.get("totals");
            assertThat(first.sales()).singleElement().satisfies(r -> {
                assertThat(r.message()).isNull();
                assertThat(r.status()).isEqualTo(response.get("sales").get(0).get("status").asText());
                assertThat(r.flags()).isEmpty();
            });
            assertThat(first.restaurantOrders()).singleElement().satisfies(o -> {
                assertThat(o.status()).isEqualTo("SAVED");
                assertThat(o.followOnOrderUid()).isNull();
                assertThat(o.clientKey()).isEqualTo(
                        response.get("restaurantOrders").get(0).get("clientKey").asText());
            });
            String invoiceUid = first.sales().get(0).invoiceUid();
            var invoice = invoiceRepo.findByUid(invoiceUid).orElseThrow();
            assertThat(invoice.getNetTotalAmount()).isEqualByComparingTo(totals.get("net").asText());
            assertThat(invoice.getVatTotalAmount()).isEqualByComparingTo(totals.get("vat").asText());
            assertThat(invoice.getGrossTotalAmount())
                    .isEqualByComparingTo(totals.get("gross").asText());
            var chargeLine = jdbc.queryForMap("SELECT net_amount, vat_amount, gross_amount"
                    + " FROM sales_invoice_lines WHERE invoice_id = ? AND price_source = 'SERVICE_CHARGE'",
                    invoice.getId());
            assertThat((BigDecimal) chargeLine.get("net_amount"))
                    .isEqualByComparingTo(totals.get("serviceChargeNet").asText());
            assertThat((BigDecimal) chargeLine.get("vat_amount"))
                    .isEqualByComparingTo(totals.get("serviceChargeVat").asText());
            assertThat(expectedCash().subtract(cashBefore))
                    .isEqualByComparingTo(totals.get("cashIntoDrawer").asText());

            RestaurantOrderDto paid = orders.get(first.restaurantOrders().get(0).orderUid());
            assertThat(paid.status()).isEqualTo(RestaurantOrderStatus.PAID);
            assertThat(paid.salesInvoiceUid()).isEqualTo(invoiceUid);
            assertThat(paid.serviceChargeAmount())
                    .isEqualByComparingTo(totals.get("serviceChargeAmount").asText());

            long ordersNow = count("restaurant_orders");
            long linesNow = count("restaurant_order_lines");
            long tipsNow = count("restaurant_tips");
            long journalsNow = count("journal_entries");
            OfflineSyncResultDto again = offline.sync(request);
            assertThat(again.sales()).singleElement()
                    .satisfies(r -> assertThat(r.status()).isEqualTo("ALREADY_POSTED"));
            assertThat(again.restaurantOrders()).singleElement()
                    .satisfies(o -> assertThat(o.status()).isEqualTo("SAVED"));
            assertThat(count("restaurant_orders")).isEqualTo(ordersNow);
            assertThat(count("restaurant_order_lines")).isEqualTo(linesNow);
            assertThat(count("restaurant_tips")).isEqualTo(tipsNow);
            assertThat(count("journal_entries")).isEqualTo(journalsNow);
        }
        assertThat(count("sales_invoices")).isEqualTo(2);
        assertThat(count("restaurant_tips")).isEqualTo(1);
    }

    @Test
    void theChargeAndVatAreThoseOfTheSameSaleMadeOnline() {
        RestaurantOrderDto online = openWith(tacos);
        orders.addLine(online.uid(), item(latte));
        var bill = orders.bill(online.uid(), new BillRestaurantOrderRequest(customerId, "TZS"));
        var paid = orders.pay(online.uid(), "online-1", payment(bill.grossTotal()));

        var t = new Till();
        var a = t.line(tacos, "1", true);
        var b = t.line(latte, "1", true);
        var result = offline.sync(t.batch(List.of(t.order(a, b)),
                List.of(t.sale("OFF-T1-1", "23364", "2124", List.of(), a, b))));

        var invoice = invoiceRepo.findByUid(result.sales().get(0).invoiceUid()).orElseThrow();
        assertThat(invoice.getNetTotalAmount()).isEqualByComparingTo(paid.invoice().netTotalAmount());
        assertThat(invoice.getVatTotalAmount()).isEqualByComparingTo(paid.invoice().vatTotalAmount());
        assertThat(invoice.getGrossTotalAmount())
                .isEqualByComparingTo(paid.invoice().grossTotalAmount());
        dispatchAll();
        assertThat(journal("SALES", invoice.getUid()))
                .isEqualTo(journal("SALES", paid.invoice().uid()));
    }

    // ------------------------------------------------------------------ D-7 failures

    @Test
    void orderSavedFirst_theSalePaysItLater_withItsBillKept() {
        var t = new Till();
        var a = t.line(tacos, "1", true);
        OfflineRestaurantOrder order = t.order(t.billed("15576"), a);

        var saved = offline.sync(t.batch(List.of(order), List.of())).restaurantOrders().get(0);
        RestaurantOrderDto open = orders.get(saved.orderUid());
        assertThat(open.status()).isEqualTo(RestaurantOrderStatus.BILLED);
        assertThat(open.openedOffline()).isTrue();
        assertThat(open.offlineNumber()).isEqualTo(t.number);
        assertThat(open.amountDue()).isEqualByComparingTo("15576");

        var result = offline.sync(t.batch(List.of(order),
                List.of(t.sale("OFF-T1-1", "15576", "1416", List.of(), a))));
        assertThat(result.sales().get(0).status()).isEqualTo("POSTED");
        assertThat(orders.get(saved.orderUid()).status()).isEqualTo(RestaurantOrderStatus.PAID);
        assertThat(count("restaurant_orders")).isEqualTo(1);
    }

    @Test
    void anOnlinePaymentThatGotNoAnswer_isNotTakenASecondTime() {
        RestaurantOrderDto order = openWith(tacos);
        String key = UUID.randomUUID().toString();
        orders.pay(order.uid(), key, payment(new BigDecimal("15576")));
        String lineUid = orders.get(order.uid()).lines().get(0).uid();

        var t = new Till();
        var sale = t.sale(key, "OFF-T1-1", order.uid(), "15576", "1416", List.of(),
                List.of(new BilledLine(lineUid, BigDecimal.ONE)), tacos);
        var result = offline.sync(t.batch(List.of(), List.of(sale)));

        assertThat(result.sales().get(0).status()).isEqualTo("ALREADY_POSTED");
        assertThat(count("sales_invoices")).isEqualTo(1);
    }

    @Test
    void shiftClosedBeforeTheSync_theOrderWaits_andPostSaleBooksTheTips() {
        var t = new Till();
        var a = t.line(tacos, "1", true);
        var sale = t.sale("OFF-T1-1", "15576", "1416",
                List.of(new OfflineTip(TenderType.CASH, new BigDecimal("1000"), null)), a);
        // The cashier counted the drawer with the sale's money and the tip in it.
        sessionService.closeSession(sessionUid, new CloseSessionRequest(new BigDecimal("16576"), null));

        var result = offline.sync(t.batch(List.of(t.order(a)), List.of(sale)));

        assertThat(result.sales().get(0).status()).isEqualTo("HELD");
        String orderUid = result.restaurantOrders().get(0).orderUid();
        assertThat(orders.get(orderUid).offlinePaymentHeld()).isTrue();
        assertThat(count("restaurant_tips")).isZero();
        assertThatThrownBy(() -> orders.pay(orderUid, "k2", payment(null)))
                .isInstanceOf(PosSaleFlowException.class)
                .hasMessageContaining("waiting for a manager");
        setRootCtx();
        assertThatThrownBy(() -> orders.cancel(orderUid,
                new CancelRestaurantOrderRequest("Left", null, null)))
                .isInstanceOf(PosSaleFlowException.class);

        String lineUid = orders.get(orderUid).lines().get(0).uid();
        String other = openWith(tacos).uid();
        List<ThrowingCallable> changes = List.of(
                () -> orders.addLine(orderUid, item(tacos)),
                () -> orders.updateLine(orderUid, lineUid,
                        new UpdateRestaurantOrderLineRequest(new BigDecimal("2"), null, null, null)),
                () -> orders.deleteLine(orderUid, lineUid),
                () -> orders.voidLine(orderUid, lineUid,
                        new VoidRestaurantOrderLineRequest("Changed", null, null, null)),
                () -> orders.merge(orderUid, new MergeRestaurantOrderRequest(other)),
                () -> orders.merge(other, new MergeRestaurantOrderRequest(orderUid)),
                () -> orders.split(orderUid, new SplitRestaurantOrderRequest(
                        List.of(new SplitRestaurantOrderRequest.Item(lineUid, null)))),
                () -> orders.removeServiceCharge(orderUid, new ServiceChargeChangeRequest(null, null)),
                () -> orders.restoreServiceCharge(orderUid,
                        new ServiceChargeChangeRequest(null, null)));
        changes.forEach(change -> assertThatThrownBy(change)
                .isInstanceOf(PosSaleFlowException.class)
                .hasMessage("Payment for this order is waiting for a manager."));
        // Moving the guests changes nothing they owe.
        orders.update(orderUid, new UpdateRestaurantOrderRequest(null, (short) 3, null, null));

        var review = offline.listReviews(OfflineReviewStatus.OPEN, 0, 20).getContent().get(0);
        assertThat(review.heldCashAmount()).isEqualByComparingTo("16576");
        var posted = offline.postHeldSale(review.uid());

        assertThat(posted.cashReclassAmount()).isEqualByComparingTo("16576");
        assertThat(orders.get(orderUid).status()).isEqualTo(RestaurantOrderStatus.PAID);
        assertThat(orders.get(orderUid).offlinePaymentHeld()).isFalse();
        assertThat(count("restaurant_tips")).isEqualTo(1);
        dispatchAll();
        // Sale and tip both come out of the over the close leaves; none of it is a shortage.
        assertThat(movedOutOfOver()).isEqualByComparingTo("16576");

        // Voiding the sale puts the sale's cash back, not the tip's: the tip stays.
        salesInvoices.voidInvoice(posted.invoiceUid(), new VoidInvoiceRequest("Rung twice", null));
        dispatchAll();
        assertThat(movedOutOfOver()).isEqualByComparingTo("1000");
    }

    @Test
    void aChangedPriceAndCharge_areFlagged_andTheSaleStands() {
        var t = new Till();
        var a = t.line(tacos, "1", true);
        var sale = t.sale(UUID.randomUUID().toString(), "OFF-T1-1", null, "14160", "0", List.of(),
                List.of(new BilledLine(a.uid(), BigDecimal.ONE)), tacos);

        var result = offline.sync(t.batch(List.of(t.order(a)), List.of(sale)));

        assertThat(result.sales().get(0).status()).isEqualTo("POSTED");
        assertThat(result.sales().get(0).flags()).containsExactly("PRICE_DIFFERENCE");
        assertThat(jdbc.queryForObject("SELECT detail FROM pos_offline_reviews", String.class))
                .contains("Service charge: the till used 0%");
    }

    @Test
    void aChargeAboveThirtyPercent_isHeld() {
        var t = new Till();
        var a = t.line(tacos, "1", true);

        var result = offline.sync(t.batch(List.of(t.order(a)),
                List.of(t.sale("OFF-T1-1", "19160", "5000", List.of(), a))));

        assertThat(result.sales().get(0).status()).isEqualTo("HELD");
        assertThat(result.sales().get(0).message()).contains("30%");
        assertThat(count("sales_invoices")).isZero();
    }

    @Test
    void anOrderCancelledOnTheServer_thenPaidOffline_isPostedOnANewOrder() {
        RestaurantOrderDto order = openWith(tacos);
        String lineUid = orders.get(order.uid()).lines().get(0).uid();
        setRootCtx();
        orders.cancel(order.uid(), new CancelRestaurantOrderRequest("Mistake", null, null));
        setCashierCtx();

        var t = new Till();
        var sale = t.sale(UUID.randomUUID().toString(), "OFF-T1-1", order.uid(), "15576", "1416",
                List.of(), List.of(new BilledLine(lineUid, BigDecimal.ONE)), tacos);
        var result = offline.sync(t.batch(List.of(), List.of(sale)));

        assertThat(result.sales().get(0).status()).isEqualTo("POSTED");
        assertThat(result.sales().get(0).flags()).containsExactly("PRICE_DIFFERENCE");
        assertThat(count("restaurant_orders")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT status FROM restaurant_orders WHERE offline_client_key = ?",
                String.class, t.key + "~2")).isEqualTo("PAID");
    }

    @Test
    void itemsAddedOfflineToAClosedOrder_goToANewOpenOrderOnTheTable() {
        RestaurantOrderDto order = openWith(tacos);
        orders.pay(order.uid(), "online-1", payment(new BigDecimal("15576")));
        var t = new Till();
        var b = t.line(latte, "1", true);

        var saved = offline.sync(t.batch(List.of(t.order(order.uid(), null, b)), List.of()))
                .restaurantOrders().get(0);

        assertThat(saved.status()).isEqualTo("SAVED");
        assertThat(saved.orderUid()).isEqualTo(order.uid());
        RestaurantOrderDto followOn = orders.get(saved.followOnOrderUid());
        assertThat(followOn.status()).isEqualTo(RestaurantOrderStatus.OPEN);
        assertThat(followOn.tableUid()).isEqualTo(table1.uid());
        assertThat(followOn.lines()).singleElement()
                .satisfies(l -> assertThat(l.uid()).isEqualTo(b.uid()));

        // Sent again: nothing is added twice.
        offline.sync(t.batch(List.of(t.order(order.uid(), null, b)), List.of()));
        assertThat(count("restaurant_orders")).isEqualTo(2);
        assertThat(count("restaurant_order_lines")).isEqualTo(2);
    }

    @Test
    void anOrderAlreadyPaidElsewhere_isHeld_neverASecondSale() {
        RestaurantOrderDto order = openWith(tacos);
        String lineUid = orders.get(order.uid()).lines().get(0).uid();
        orders.pay(order.uid(), "online-1", payment(new BigDecimal("15576")));

        var t = new Till();
        var sale = t.sale(UUID.randomUUID().toString(), "OFF-T1-1", order.uid(), "15576", "1416",
                List.of(), List.of(new BilledLine(lineUid, BigDecimal.ONE)), tacos);
        var result = offline.sync(t.batch(List.of(), List.of(sale)));

        assertThat(result.sales().get(0).status()).isEqualTo("HELD");
        assertThat(result.sales().get(0).message()).contains("paid twice");
        assertThat(count("sales_invoices")).isEqualTo(1);
    }

    @Test
    void anOrderThatCannotBeSaved_isRefused_andItsSaleHeld() {
        var t = new Till();
        var a = t.line(tacos, "1", true);
        var unknown = new OfflineOrderLine(a.uid(), null, 999999L, pcsId, BigDecimal.ONE, null,
                (short) 1, false, a.addedAt(), a.sentAt(), (short) 1, null);

        var result = offline.sync(t.batch(List.of(t.order(unknown)),
                List.of(t.sale("OFF-T1-1", "15576", "1416", List.of(), a))));

        assertThat(result.restaurantOrders().get(0).status()).isEqualTo("REFUSED");
        assertThat(result.restaurantOrders().get(0).message()).contains("no longer exists");
        assertThat(result.sales().get(0).status()).isEqualTo("HELD");
        assertThat(count("restaurant_orders")).isZero();
        assertThat(count("sales_invoices")).isZero();
    }

    // ------------------------------------------------------------------ D-4: the till only adds

    @Test
    void whatPhonesAddedAndTheGuestWasNotBilledFor_movesToANewOrder() {
        RestaurantOrderDto order = openWith(tacos);
        orders.send(order.uid());
        String tacoLine = orders.get(order.uid()).lines().get(0).uid();
        orders.addLine(order.uid(), new AddRestaurantOrderLineRequest(latte.id(), pcsId,
                new BigDecimal("2"), null));

        var t = new Till();
        var sale = t.sale(UUID.randomUUID().toString(), "OFF-T1-1", order.uid(), "15576", "1416",
                List.of(), List.of(new BilledLine(tacoLine, BigDecimal.ONE)), tacos);
        var result = offline.sync(t.batch(List.of(), List.of(sale)));

        assertThat(result.sales().get(0).status()).isEqualTo("POSTED");
        String followOnUid = result.restaurantOrders().get(0).followOnOrderUid();
        assertThat(orders.get(followOnUid).status()).isEqualTo(RestaurantOrderStatus.OPEN);
        assertThat(orders.get(followOnUid).lines()).singleElement()
                .satisfies(l -> assertThat(l.quantity()).isEqualByComparingTo("2"));
        assertThat(orders.get(order.uid()).lines()).hasSize(1);
    }

    @Test
    void aBilledItemVoidedMeanwhileAsMade_postsAsChargedAndSaysSo() {
        RestaurantOrderDto order = openWith(tacos);
        orders.send(order.uid());
        String tacoLine = orders.get(order.uid()).lines().get(0).uid();
        setRootCtx();
        orders.voidLine(order.uid(), tacoLine, new VoidRestaurantOrderLineRequest("Wrong", null, null,
                RestaurantVoidOutcome.MADE));
        setCashierCtx();

        var t = new Till();
        var sale = t.sale(UUID.randomUUID().toString(), "OFF-T1-1", order.uid(), "15576", "1416",
                List.of(), List.of(new BilledLine(tacoLine, BigDecimal.ONE)), tacos);
        var result = offline.sync(t.batch(List.of(), List.of(sale)));

        assertThat(result.sales().get(0).status()).isEqualTo("POSTED");
        assertThat(jdbc.queryForObject("SELECT detail FROM pos_offline_reviews", String.class))
                .contains("stock left twice");
    }

    // ------------------------------------------------------------------ kitchen, stations, sold out

    @Test
    void slipsTheTillPrinted_doNotPrintAgain_butStationsAndTheirVoidsStay() {
        Instant since = Instant.now().minus(Duration.ofMinutes(10));
        var t = new Till();
        var a = t.line(tacos, "1", true);
        var b = t.line(latte, "1", true);
        var held = t.line(cake, "1", false);
        var saved = offline.sync(t.batch(List.of(t.order(a, b, held)), List.of()))
                .restaurantOrders().get(0);

        assertThat(orders.stationSlips(kitchen.uid(), since).slips()).isEmpty();
        assertThat(orders.stationSlips(bar.uid(), since).slips()).isEmpty();
        assertThat(kitchenDisplay.tickets(kitchen.uid())).isEmpty();
        assertThat(orders.get(saved.orderUid()).lines())
                .filteredOn(l -> l.uid().equals(held.uid())).singleElement()
                .satisfies(l -> assertThat(l.status().name()).isEqualTo("PENDING"));

        // Sent online afterwards: it prints as usual.
        orders.fire(saved.orderUid(), null);
        assertThat(orders.stationSlips(kitchen.uid(), since).slips()).singleElement()
                .satisfies(s -> assertThat(s.lines()).extracting("productName")
                        .containsExactly("Brownie Cake"));

        setRootCtx();
        orders.voidLine(saved.orderUid(), a.uid(),
                new VoidRestaurantOrderLineRequest("Guest changed", null, null, null));
        assertThat(orders.stationSlips(kitchen.uid(), since).slips())
                .flatExtracting(s -> s.lines()).extracting("productName")
                .containsExactlyInAnyOrder("Brownie Cake", "Grilled Chicken Tacos");
    }

    @Test
    void theZReadStillSplitsOfflineSalesByStation_andSoldOutCountsThem() {
        setRootCtx();
        soldOut.set(new SetSoldOutRequest(null, tacos.uid(), new BigDecimal("5")));
        setCashierCtx();
        var t = new Till();
        Instant now = Instant.now();
        var a = new OfflineOrderLine(Till.uid(), null, tacos.id(), pcsId, new BigDecimal("7"), null,
                (short) 1, false, now, now, (short) 1, null);
        var b = t.line(latte, "1", true);
        var sale = t.sale("OFF-T1-1", "116000", "0", List.of(), a, b);

        // Seven of the five left: the food was served, so it is never refused.
        var result = offline.sync(t.batch(List.of(t.order(a, b)), List.of(sale)));

        assertThat(result.sales().get(0).status()).isEqualTo("POSTED");
        setRootCtx();
        assertThat(soldOut.list(null)).singleElement()
                .satisfies(s -> assertThat(s.remaining()).isEqualByComparingTo("0"));
        Long sessionId = jdbc.queryForObject("SELECT id FROM pos_sessions WHERE uid = ?", Long.class,
                sessionUid);
        assertThat(zread.forSession(company.getId(), sessionId).departments())
                .extracting(l -> l.name()).containsExactlyInAnyOrder("Kitchen", "Bar");
    }

    // ------------------------------------------------------------------ who and where

    @Test
    void oneMainTillPerBranch_andOnlyForAnOfflineTillOfTheCallersCompany() {
        setRootCtx();
        String second = tillService.createTill(new CreatePosTillRequest(company.getUid(),
                branch.getId(), "Till 2", null)).uid();
        assertThatThrownBy(() -> tillService.setRestaurantOfflineMain(second, true))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("without internet");
        tillService.setOfflineAllowed(second, true);

        assertThat(tillService.setRestaurantOfflineMain(second, true).restaurantOfflineMain()).isTrue();
        assertThat(jdbc.queryForList("SELECT uid FROM pos_tills WHERE restaurant_offline_main",
                String.class)).containsExactly(second);
        tillService.setOfflineAllowed(second, false);
        assertThat(count("pos_tills WHERE restaurant_offline_main")).isZero();

        Company other = companies.save(new Company(company.getOrganisation(), "OTHER", "Other Co"));
        Branch otherBranch = branches.save(new Branch(other, "OT1", "Other Branch"));
        RequestContext.set(new RequestContext.Principal(cashierId, "resto_cashier", false,
                other.getId(), otherBranch.getId(), null, orgId));
        assertThatThrownBy(() -> tillService.setRestaurantOfflineMain(tillUid, false))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> offline.sync(new Till().batch(List.of(), List.of())))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void anOrderOrTableOfAnotherBranch_isRefused() {
        setRootCtx();
        Branch other = branches.save(new Branch(company, "RS2", "Second Branch"));
        RequestContext.set(new RequestContext.Principal(rootId, "resto_root", true, company.getId(),
                other.getId(), null, orgId));
        String table = setup.createTable(new CreateRestaurantTableRequest(null, "X1", (short) 2,
                "Inside", 1)).uid();
        String foreign = orders.open(new CreateRestaurantOrderRequest(null, table, null, null)).uid();
        setCashierCtx();
        var t = new Till();
        var a = t.line(tacos, "1", true);
        var u = new Till();
        var b = u.line(tacos, "1", true);

        var result = offline.sync(t.batch(List.of(t.order(foreign, null, a),
                u.order(null, table, b)), List.of()));

        assertThat(result.restaurantOrders()).extracting(o -> o.status())
                .containsExactly("REFUSED", "REFUSED");
        assertThat(count("restaurant_order_lines")).isZero();
    }

    @Test
    void someoneWhoMayNotTakeOrders_keepsThemOnTheTill() {
        jdbc.update("DELETE FROM user_role WHERE user_id = ?", cashierId);
        permissionResolver.invalidateUser(cashierId);
        var t = new Till();
        var a = t.line(tacos, "1", true);

        var result = offline.sync(t.batch(List.of(t.order(a)),
                List.of(t.sale("OFF-T1-1", "15576", "1416", List.of(), a))));

        assertThat(result.restaurantOrders().get(0).status()).isEqualTo("DEFERRED");
        assertThat(result.sales().get(0).status()).isEqualTo("DEFERRED");
        assertThat(count("restaurant_orders")).isZero();
    }

    @Test
    void aLineTheServerHoldsUnsent_isRecordedAsSent_onceAndWithoutANewSlip() {
        RestaurantOrderDto order = openWith(tacos);
        var known = orders.get(order.uid()).lines().get(0);
        Instant since = Instant.now().minusSeconds(600);
        setRootCtx();
        soldOut.set(new SetSoldOutRequest(null, tacos.uid(), BigDecimal.ZERO));
        setCashierCtx();
        var t = new Till();
        var sentAt = Instant.now().minusSeconds(5).truncatedTo(ChronoUnit.MILLIS);
        var resent = new OfflineOrderLine(known.uid(), null, tacos.id(), pcsId, new BigDecimal("3"),
                "extra", (short) 1, false, sentAt, sentAt, (short) 1, null);
        var batch = t.batch(List.of(t.order(order.uid(), null, resent)), List.of());

        var first = offline.sync(batch).restaurantOrders().get(0);

        assertThat(first.status()).isEqualTo("SAVED");
        assertThat(first.message()).contains("the till had 3", "the server has 1");
        var line = orders.get(order.uid()).lines().get(0);
        assertThat(line.status()).isEqualTo(RestaurantOrderLineStatus.SENT);
        assertThat(line.quantity()).isEqualByComparingTo("1");
        assertThat(line.note()).isNull();
        assertThat(count("restaurant_order_lines")).isEqualTo(1);
        assertThat(count("restaurant_order_lines WHERE sent_at = created_at"
                + " AND prep_station_id IS NOT NULL")).isEqualTo(1);
        setRootCtx();
        assertThat(orders.stationSlips(kitchen.uid(), since).slips()).isEmpty();
        assertThat(kitchenDisplay.tickets(kitchen.uid())).isEmpty();
        setCashierCtx();

        var again = offline.sync(batch).restaurantOrders().get(0);
        assertThat(again.status()).isEqualTo("SAVED");
        assertThat(again.message()).isNull();
        assertThat(count("restaurant_order_lines WHERE sent_at = created_at")).isEqualTo(1);
    }

    @Test
    void aLineAnotherDeviceSentMeanwhile_keepsItsOwnSend() {
        RestaurantOrderDto order = openWith(tacos);
        orders.send(order.uid());
        var known = orders.get(order.uid()).lines().get(0);
        var t = new Till();
        var sentAt = Instant.now().minusSeconds(5).truncatedTo(ChronoUnit.MILLIS);
        var resent = new OfflineOrderLine(known.uid(), null, tacos.id(), pcsId, new BigDecimal("2"),
                null, (short) 1, false, sentAt, sentAt, (short) 1, null);

        var result = offline.sync(t.batch(List.of(t.order(order.uid(), null, resent)), List.of()))
                .restaurantOrders().get(0);

        assertThat(result.status()).isEqualTo("SAVED");
        assertThat(result.message()).isNull();
        assertThat(count("restaurant_order_lines WHERE sent_at = created_at")).isZero();
        assertThat(count("restaurant_order_lines")).isEqualTo(1);
    }

    @Test
    void aHeldLineSentOffline_isNoLongerHeld() {
        RestaurantOrderDto order = orders.open(
                new CreateRestaurantOrderRequest(null, table1.uid(), null, null));
        var known = orders.addLine(order.uid(), new AddRestaurantOrderLineRequest(
                tacos.id(), pcsId, BigDecimal.ONE, null, null, null, true)).lines().get(0);
        var t = new Till();
        var sentAt = Instant.now().minusSeconds(5).truncatedTo(ChronoUnit.MILLIS);
        var resent = new OfflineOrderLine(known.uid(), null, tacos.id(), pcsId, BigDecimal.ONE,
                null, (short) 1, false, sentAt, sentAt, (short) 1, null);

        offline.sync(t.batch(List.of(t.order(order.uid(), null, resent)), List.of()));

        var line = orders.get(order.uid()).lines().get(0);
        assertThat(line.status()).isEqualTo(RestaurantOrderLineStatus.SENT);
        assertThat(line.held()).isFalse();
    }

    @Test
    void theSameAddSentTwice_addsOneLine_andNeverMerges() {
        RestaurantOrderDto order = openWith(tacos);
        String uid = Ulid.next();

        orders.addLine(order.uid(), withUid(tacos, uid));
        var again = orders.addLine(order.uid(), withUid(tacos, uid));

        assertThat(again.lines()).hasSize(2)
                .allSatisfy(l -> assertThat(l.quantity()).isEqualByComparingTo("1"));
        assertThat(again.lines()).extracting(l -> l.uid()).contains(uid);
        orders.send(order.uid());
        assertThat(orders.addLine(order.uid(), withUid(tacos, uid)).lines()).hasSize(2);
        String other = orders.open(new CreateRestaurantOrderRequest(
                RestaurantOrderType.TAKEAWAY, null, null, null)).uid();
        assertThatThrownBy(() -> orders.addLine(other, withUid(tacos, uid)))
                .hasMessage("This item is already on another order.");
        assertThatThrownBy(() -> orders.addLine(other, withUid(tacos, "not-a-ulid")))
                .hasMessage("The item reference sent by the till is not valid.");
    }

    @Test
    void anOldAddRequest_readsAndMergesAsBefore() throws IOException {
        var old = mapper.readValue("{\"productId\":\"" + tacos.id() + "\",\"unitId\":\"" + pcsId
                + "\"}", AddRestaurantOrderLineRequest.class);
        assertThat(old.uid()).isNull();
        assertThat(old.addOnUids()).isNull();
        RestaurantOrderDto order = openWith(tacos);

        var lines = orders.addLine(order.uid(), old).lines();

        assertThat(lines).singleElement()
                .satisfies(l -> assertThat(l.quantity()).isEqualByComparingTo("2"));
    }

    @Test
    void twoLinesOfOne_billAndCountAsOneLineOfTwo() {
        setRootCtx();
        soldOut.set(new SetSoldOutRequest(null, tacos.uid(), new BigDecimal("4")));
        setCashierCtx();
        String merged = orders.open(new CreateRestaurantOrderRequest(
                RestaurantOrderType.TAKEAWAY, null, null, null)).uid();
        orders.addLine(merged, item(tacos));
        orders.addLine(merged, item(tacos));
        String split = orders.open(new CreateRestaurantOrderRequest(
                RestaurantOrderType.TAKEAWAY, null, null, null)).uid();
        orders.addLine(split, withUid(tacos, Ulid.next()));
        orders.addLine(split, withUid(tacos, Ulid.next()));

        assertThat(soldOut.list(null)).singleElement()
                .satisfies(s -> assertThat(s.remaining()).isEqualByComparingTo("0"));
        var one = orders.bill(merged, new BillRestaurantOrderRequest(customerId, "TZS"));
        var two = orders.bill(split, new BillRestaurantOrderRequest(customerId, "TZS"));
        assertThat(one.lines().get(0).quantity()).isEqualByComparingTo("2");
        assertThat(two.lines()).singleElement()
                .satisfies(l -> assertThat(l.quantity()).isEqualByComparingTo("2"));
        assertThat(two.vatTotal()).isEqualByComparingTo("4320");
        assertThat(two.grossTotal()).isEqualByComparingTo(one.grossTotal());
    }

    @Test
    void anAddWhoseAnswerWasLost_thenSyncedOffline_staysOneLineWithItsAddOn() {
        setRootCtx();
        ProductDto syrup = menuItem("Syrup extra", "1000", "Drinks");
        menu.createGroup(new SaveModifierGroupRequest("Extras", (short) 0, null, 2, null,
                List.of(new SaveModifierGroupRequest.Option(null, "Syrup", syrup.uid(), null)),
                List.of(latte.uid())));
        String option = menu.listGroups().get(0).options().get(0).uid();
        setCashierCtx();
        String orderUid = orders.open(
                new CreateRestaurantOrderRequest(null, table1.uid(), null, null)).uid();
        String uid = Ulid.next();
        String addOnUid = Ulid.next();
        var add = new AddRestaurantOrderLineRequest(latte.id(), pcsId, BigDecimal.ONE, null,
                List.of(option), null, null, uid, Map.of(option, addOnUid, "unknown", "ignored"));
        orders.addLine(orderUid, add);
        assertThat(orders.addLine(orderUid, add).lines()).extracting(l -> l.uid())
                .containsExactlyInAnyOrder(uid, addOnUid);
        var t = new Till();
        var sentAt = Instant.now().minusSeconds(5).truncatedTo(ChronoUnit.MILLIS);
        var parent = new OfflineOrderLine(uid, null, latte.id(), pcsId, BigDecimal.ONE, null,
                (short) 1, false, sentAt, sentAt, (short) 1, null);
        var child = new OfflineOrderLine(addOnUid, uid, syrup.id(), pcsId, BigDecimal.ONE, null,
                (short) 1, false, sentAt, sentAt, (short) 1, null);

        var result = offline.sync(t.batch(List.of(t.order(orderUid, null, parent, child)),
                List.of())).restaurantOrders().get(0);

        assertThat(result.status()).isEqualTo("SAVED");
        assertThat(result.message()).isNull();
        assertThat(orders.get(orderUid).lines()).hasSize(2)
                .allSatisfy(l -> assertThat(l.status()).isEqualTo(RestaurantOrderLineStatus.SENT));
        assertThat(orders.addLine(orderUid, add).lines()).hasSize(2);
    }

    private AddRestaurantOrderLineRequest withUid(ProductDto p, String uid) {
        return new AddRestaurantOrderLineRequest(p.id(), pcsId, BigDecimal.ONE, null, null, null,
                null, uid, null);
    }

    @Test
    void cashHandedOverWithChange_givesTheSameDrawerAsCashKept() {
        var t = new Till();
        var a = t.line(tacos, "1", true);
        var sale = t.sale("OFF-T1-1", "15576", "1416", List.of(), a);
        var handed = new OfflineSale(sale.idempotencyKey(), sale.offlineNumber(), sale.soldAt(),
                sale.sessionUid(), null, sale.customerId(), sale.currency(), sale.lines(),
                List.of(new OfflineSyncRequest.Tender(TenderType.CASH, new BigDecimal("20000"), null)),
                sale.grossTotal(), null, null, null, sale.restaurant());
        BigDecimal before = expectedCash();

        var result = offline.sync(t.batch(List.of(t.order(a)), List.of(handed)));

        assertThat(result.sales().get(0).status()).isEqualTo("POSTED");
        assertThat(expectedCash().subtract(before)).isEqualByComparingTo("15576");
    }

    @Test
    void aPlanWithoutRestaurant_saysSoWhenOrdersWait() {
        jdbc.update("INSERT INTO organisation_subscriptions (uid, organisation_id, plan_code,"
                + " paid_until) VALUES (?, ?, 'BASIC', CURRENT_DATE + 30)", Ulid.next(), orgId);
        subscriptionGate.evict(orgId);
        try {
            var t = new Till();
            var result = offline.sync(t.batch(List.of(t.order(t.line(tacos, "1", true))), List.of()));

            assertThat(result.restaurantOrders().get(0).status()).isEqualTo("DEFERRED");
            assertThat(result.restaurantOrders().get(0).message()).contains("subscription plan");
        } finally {
            jdbc.update("DELETE FROM organisation_subscriptions WHERE organisation_id = ?", orgId);
            subscriptionGate.evict(orgId);
        }
    }

    @Test
    void aLineUidUsedElsewhere_isRefused_notRetried() {
        RestaurantOrderDto other = openWith(tacos);
        String used = other.lines().get(0).uid();
        var t = new Till();
        var line = new OfflineOrderLine(used, null, latte.id(), pcsId, BigDecimal.ONE, null,
                (short) 1, false, t.openedAt, null, null, null);

        var onAnotherOrder = offline.sync(t.batch(List.of(t.order(line)), List.of()));

        assertThat(onAnotherOrder.restaurantOrders().get(0).status()).isEqualTo("REFUSED");
        assertThat(onAnotherOrder.restaurantOrders().get(0).message())
                .contains("already on another order");

        // As if it belonged to another company: unknown here, but the uid is taken.
        setRootCtx();
        Company elsewhere = companies.save(new Company(company.getOrganisation(), "ELSE", "Else Co"));
        setCashierCtx();
        jdbc.update("UPDATE restaurant_order_lines SET company_id = ? WHERE uid = ?",
                elsewhere.getId(), used);
        var onAnotherCompany = offline.sync(t.batch(List.of(t.order(line)), List.of()));

        assertThat(onAnotherCompany.restaurantOrders().get(0).status()).isEqualTo("REFUSED");
        assertThat(onAnotherCompany.restaurantOrders().get(0).message())
                .contains("already on another order");
    }

    @Test
    void anOldTillsRequest_readsAsBefore() throws IOException {
        var request = mapper.readValue("""
                {"tillUid":"T","sessions":[],"periods":[],"sales":[{"idempotencyKey":"k",
                 "offlineNumber":"OFF-1","soldAt":"2026-01-01T10:00:00Z","sessionUid":"S",
                 "customerId":"1","currency":"TZS","grossTotal":100,
                 "lines":[{"productId":"1","unitId":"1","quantity":1,"unitPrice":100,"priceInclusive":true}],
                 "tenders":[{"tenderType":"CASH","amount":100}]}]}""", OfflineSyncRequest.class);

        assertThat(request.restaurantOrders()).isNull();
        assertThat(request.sales().get(0).restaurant()).isNull();
        assertThat(mapper.writeValueAsString(request.sales().get(0))).doesNotContain("restaurant");
    }

    // ------------------------------------------------------------------ helpers

    /** One till's side of one order: its own key and number, and what it sends. */
    private final class Till {

        private final String number = "R-T1-000012";
        private final String key = number + "|" + UUID.randomUUID();
        private final Instant openedAt = Instant.now().minusSeconds(900).truncatedTo(ChronoUnit.MILLIS);
        private Instant billedAt;
        private BigDecimal billedTotal;

        static String uid() {
            return UUID.randomUUID().toString().replace("-", "").substring(0, 26);
        }

        OfflineOrderLine line(ProductDto p, String qty, boolean sent) {
            return new OfflineOrderLine(uid(), null, p.id(), pcsId, new BigDecimal(qty), null,
                    (short) 1, !sent, openedAt.plusSeconds(10),
                    sent ? openedAt.plusSeconds(20) : null, sent ? (short) 1 : null, null);
        }

        Till billed(String total) {
            billedAt = Instant.now().minusSeconds(60);
            billedTotal = new BigDecimal(total);
            return this;
        }

        OfflineRestaurantOrder order(Till billed, OfflineOrderLine... lines) {
            return order(lines);
        }

        OfflineRestaurantOrder order(OfflineOrderLine... lines) {
            return order(null, table1.uid(), lines);
        }

        OfflineRestaurantOrder order(String orderUid, String tableUid, OfflineOrderLine... lines) {
            return new OfflineRestaurantOrder(key, orderUid, number, RestaurantOrderType.DINE_IN,
                    tableUid == null && orderUid == null ? table1.uid() : tableUid, (short) 2, null,
                    null, openedAt, userUid(cashierId), true, billedAt, billedTotal, List.of(lines));
        }

        OfflineSale sale(String offlineNumber, String gross, String charge, List<OfflineTip> tips,
                         OfflineOrderLine... lines) {
            List<BilledLine> billed = new ArrayList<>();
            List<ProductDto> sold = new ArrayList<>();
            List<BigDecimal> quantities = new ArrayList<>();
            for (var l : lines) {
                billed.add(new BilledLine(l.uid(), l.quantity()));
                sold.add(l.productId().equals(tacos.id()) ? tacos : latte);
                quantities.add(l.quantity());
            }
            return sale(UUID.randomUUID().toString(), offlineNumber, null, gross, charge, tips,
                    billed, sold, quantities);
        }

        OfflineSale sale(String idem, String offlineNumber, String orderUid, String gross,
                         String charge, List<OfflineTip> tips, List<BilledLine> billed,
                         ProductDto product) {
            return sale(idem, offlineNumber, orderUid, gross, charge, tips, billed,
                    List.of(product), List.of(BigDecimal.ONE));
        }

        private OfflineSale sale(String idem, String offlineNumber, String orderUid, String gross,
                                 String charge, List<OfflineTip> tips, List<BilledLine> billed,
                                 List<ProductDto> sold, List<BigDecimal> quantities) {
            List<OfflineSyncRequest.Line> food = new ArrayList<>();
            for (int i = 0; i < sold.size(); i++) {
                food.add(new OfflineSyncRequest.Line(sold.get(i).id(), pcsId, quantities.get(i),
                        new BigDecimal(sold.get(i) == tacos ? "12000" : "6000"), false));
            }
            BigDecimal percent = new BigDecimal(new BigDecimal(charge).signum() == 0 ? "0" : "10");
            return new OfflineSale(idem, offlineNumber, Instant.now().minusSeconds(30)
                    .truncatedTo(ChronoUnit.MILLIS), sessionUid, null, customerId, "TZS", food,
                    List.of(new OfflineSyncRequest.Tender(TenderType.CASH, new BigDecimal(gross), null)),
                    new BigDecimal(gross), null, null, null,
                    new OfflineRestaurant(key, orderUid, billed, percent, new BigDecimal(charge), tips));
        }

        OfflineSyncRequest batch(List<OfflineRestaurantOrder> restaurantOrders,
                                 List<OfflineSale> sales) {
            return new OfflineSyncRequest(tillUid, List.of(), sales, List.of(), restaurantOrders);
        }
    }

    /** The sample file's placeholders, with this restaurant's ids and recent times. */
    private String fill(String json) {
        String out = json
                .replace("01J0TILL000000000000000001", tillUid)
                .replace("01J0SESS000000000000000001", sessionUid)
                .replace("01J0TABLE00000000000000001", table1.uid())
                .replace("01J0USER000000000000000001", userUid(cashierId))
                .replace("\"101\"", "\"" + tacos.id() + "\"")
                .replace("\"102\"", "\"" + latte.id() + "\"")
                .replace("\"11\"", "\"" + pcsId + "\"")
                .replace("\"201\"", "\"" + customerId + "\"");
        // The same spacing between the times, ending a few minutes ago.
        var times = Pattern.compile("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\dZ").matcher(out);
        Duration shift = Duration.between(Instant.parse("2026-12-26T10:45:00Z"), Instant.now())
                .truncatedTo(ChronoUnit.SECONDS);
        return times.replaceAll(m -> Instant.parse(m.group()).plus(shift).toString());
    }

    private BigDecimal expectedCash() {
        RequestContext.Principal me = RequestContext.get();
        setRootCtx();
        try {
            return sessionService.xRead(sessionUid).expectedCashAmount();
        } finally {
            RequestContext.set(me);
        }
    }

    private BigDecimal movedOutOfOver() {
        return jdbc.queryForObject("SELECT COALESCE(SUM(l.debit_amount - l.credit_amount), 0)"
                + " FROM journal_lines l JOIN journal_entries e ON e.id = l.entry_id"
                + " JOIN chart_of_accounts c ON c.id = l.account_id"
                + " WHERE e.company_id = ? AND c.account_code = ?", BigDecimal.class,
                company.getId(), account("POS_CASH_OVER"));
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }
}
