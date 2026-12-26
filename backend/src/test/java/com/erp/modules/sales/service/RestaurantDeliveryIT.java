package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.sales.domain.dto.AddPaymentRequest;
import com.erp.modules.sales.domain.dto.BillRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CancelRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CreateRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CreateSalesInvoiceRequest;
import com.erp.modules.sales.domain.dto.MergeRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.PayRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.RestaurantDeliveryRequest;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantRiderDto;
import com.erp.modules.sales.domain.dto.RestaurantRiderRequest;
import com.erp.modules.sales.domain.dto.RiderOwingDto;
import com.erp.modules.sales.domain.dto.SettleRiderRequest;
import com.erp.modules.sales.domain.dto.UpdateRestaurantOrderRequest;
import com.erp.modules.sales.domain.enums.RestaurantDeliveryStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.modules.sales.domain.enums.TenderType;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.domain.MasterStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

/** Riders, delivery orders and rider money (ADR-0085 C-3, C-4) against a real Postgres. */
class RestaurantDeliveryIT extends RestaurantServiceITBase {

    @Autowired private RestaurantRiderService riders;
    @Autowired private RestaurantDeliveryService deliveries;
    @Autowired private RestaurantBookingReportQuery bookingReports;
    @Autowired private SalesInvoiceService invoiceService;

    private RestaurantRiderDto juma;
    private RestaurantRiderDto asha;

    @BeforeEach
    void riders() {
        as(manager);
        juma = riders.create(new RestaurantRiderRequest(null, "Juma", "0711", null));
        asha = riders.create(new RestaurantRiderRequest(null, "Asha", null, null));
        as(waiter);
    }

    private RestaurantOrderDto delivery(RestaurantRiderDto rider, ProductDto... items) {
        RestaurantOrderDto o = orders.open(new CreateRestaurantOrderRequest(RestaurantOrderType.DELIVERY,
                null, null, null, null, "Mama Salma", new RestaurantDeliveryRequest("0755 111",
                        "House 5, Mbezi", null, rider == null ? null : rider.uid())));
        for (ProductDto p : items) {
            o = orders.addLine(o.uid(), item(p));
        }
        return o;
    }

    private SettleRiderRequest settle(String key, String... orderUids) {
        return new SettleRiderRequest(sessionUid, List.of(orderUids), TenderType.CASH, null, null,
                customerId, "TZS", null, key);
    }

    @Test
    void deliveryOrder_needsWhoAndWhere_andGoesOutDeliveredOrReturned() {
        assertThatThrownBy(() -> orders.open(new CreateRestaurantOrderRequest(RestaurantOrderType.DELIVERY,
                null, null, null))).hasMessageContaining("customer's name");
        assertThatThrownBy(() -> orders.open(new CreateRestaurantOrderRequest(RestaurantOrderType.DELIVERY,
                null, null, null, null, "Salma", new RestaurantDeliveryRequest("07", " ", null, null))))
                .hasMessageContaining("delivery address");
        assertThatThrownBy(() -> orders.open(new CreateRestaurantOrderRequest(RestaurantOrderType.TAKEAWAY,
                null, null, null, null, "Salma", new RestaurantDeliveryRequest("07", "x", null, null))))
                .hasMessageContaining("Only a delivery order");

        RestaurantOrderDto o = delivery(null);
        assertThat(o.tableUid()).isNull();
        assertThat(o.delivery().status()).isEqualTo(RestaurantDeliveryStatus.PREPARING);
        assertThat(o.delivery().riderUid()).isNull();
        assertThatThrownBy(() -> deliveries.sendOut(o.uid(), juma.uid())).hasMessageContaining("at least one item");
        orders.addLine(o.uid(), item(tacos));
        assertThatThrownBy(() -> deliveries.sendOut(o.uid(), null)).hasMessageContaining("Choose a rider");
        assertThatThrownBy(() -> deliveries.delivered(o.uid())).hasMessageContaining("Send the order out");
        assertThatThrownBy(() -> deliveries.returned(o.uid(), "x")).hasMessageContaining("not been sent out");

        deliveries.change(o.uid(), new RestaurantDeliveryRequest(null, "House 9", null, asha.uid()));
        assertThat(orders.get(o.uid()).delivery()).satisfies(d -> {
            assertThat(d.phone()).isEqualTo("0755 111");
            assertThat(d.address()).isEqualTo("House 9");
            assertThat(d.riderName()).isEqualTo("Asha");
        });
        assertThat(deliveries.sendOut(o.uid(), juma.uid()).delivery()).satisfies(d -> {
            assertThat(d.riderName()).isEqualTo("Juma");
            assertThat(d.status()).isEqualTo(RestaurantDeliveryStatus.OUT);
            assertThat(d.sentOutAt()).isNotNull();
        });
        assertThatThrownBy(() -> deliveries.sendOut(o.uid(), null)).hasMessageContaining("already been sent out");
        assertThatThrownBy(() -> deliveries.change(o.uid(), new RestaurantDeliveryRequest(null, null, null, "")))
                .hasMessageContaining("Choose the rider");
        assertThat(deliveries.delivered(o.uid()).delivery().deliveredAt()).isNotNull();
        assertThat(deliveries.returned(o.uid(), "Nobody home").delivery().returnReason()).isEqualTo("Nobody home");
        assertThat(orders.cancel(o.uid(), new CancelRestaurantOrderRequest("Came back", null)).order().status())
                .isEqualTo(RestaurantOrderStatus.CANCELLED);
        assertThatThrownBy(() -> deliveries.sendOut(o.uid(), null)).hasMessageContaining("cancelled");
    }

    @Test
    void aDelivery_isNotMovedSplitOrMerged_andOtherOrdersCarryNoDelivery() {
        RestaurantOrderDto o = delivery(juma, tacos, latte);
        RestaurantOrderDto table = orders.open(new CreateRestaurantOrderRequest(null, table1.uid(), null, null));
        assertThat(table.delivery()).isNull();
        assertThatThrownBy(() -> orders.merge(table.uid(), new MergeRestaurantOrderRequest(o.uid())))
                .hasMessageContaining("cannot be merged");
        assertThatThrownBy(() -> orders.update(o.uid(), new UpdateRestaurantOrderRequest(table1.uid(), null, null)))
                .hasMessageContaining("not at a table");
        assertThatThrownBy(() -> deliveries.sendOut(table.uid(), juma.uid())).hasMessageContaining("not a delivery");
        assertThatThrownBy(() -> orders.split(o.uid(),
                new com.erp.modules.sales.domain.dto.SplitRestaurantOrderRequest(List.of(
                        new com.erp.modules.sales.domain.dto.SplitRestaurantOrderRequest.Item(
                                o.lines().get(0).uid(), null))))).hasMessageContaining("cannot be split");
    }

    @Test
    void riderOwesUnpaidOrders_andSettlesThemAllOrNone_oncePerKey() {
        RestaurantOrderDto a = delivery(juma, tacos);            // 14,160 with VAT
        RestaurantOrderDto b = delivery(juma, latte);            //  7,080
        RestaurantOrderDto c = delivery(asha, cake);             //  8,260
        assertThat(riders.owing(null)).as("nothing is out yet").isEmpty();
        deliveries.sendOut(a.uid(), null);
        deliveries.sendOut(b.uid(), null);
        deliveries.delivered(b.uid());
        deliveries.sendOut(c.uid(), null);
        orders.bill(a.uid(), new BillRestaurantOrderRequest(customerId, "TZS"));
        assertThat(riders.owing(null)).extracting(RiderOwingDto::riderName).containsExactly("Asha", "Juma");
        assertThat(riders.owing(null).get(1)).satisfies(o -> {
            assertThat(o.orders()).isEqualTo(2);
            assertThat(o.amount()).isEqualByComparingTo("21240");
        });

        stock(tacos, latte, cake);
        setCashierCtx();
        assertThatThrownBy(() -> riders.settle(juma.uid(), settle("k0", a.uid(), c.uid())))
                .hasMessageContaining("is not with Juma");
        // The second order cannot be paid (its item ran out of price), so the first is not paid either.
        jdbc.update("UPDATE product_prices SET amount = amount * 2 WHERE product_id = ?", tacos.id());
        assertThatThrownBy(() -> riders.settle(juma.uid(), settle("k1", b.uid(), a.uid())))
                .isInstanceOf(PosSaleFlowException.class).hasMessageContaining("Prices have changed");
        assertThat(invoiceRepo.findAll()).isEmpty();
        assertThat(orders.get(b.uid()).status()).isEqualTo(RestaurantOrderStatus.OPEN);
        jdbc.update("UPDATE product_prices SET amount = amount / 2 WHERE product_id = ?", tacos.id());

        var paid = riders.settle(juma.uid(), settle("k1", b.uid(), a.uid()));
        assertThat(paid.total()).isEqualByComparingTo("21240");
        assertThat(paid.payments()).extracting(p -> p.order().uid()).containsExactly(b.uid(), a.uid());
        assertThat(paid.payments()).allSatisfy(p ->
                assertThat(p.order().status()).isEqualTo(RestaurantOrderStatus.PAID));
        var again = riders.settle(juma.uid(), settle("k1", b.uid(), a.uid()));
        assertThat(again.total()).isEqualByComparingTo("21240");
        assertThat(invoiceRepo.findAll()).as("a repeat rings nothing new").hasSize(2);
        assertThatThrownBy(() -> riders.settle(juma.uid(), settle("k2", a.uid())))
                .hasMessageContaining("already been paid");
        assertThat(riders.owing(null)).extracting(RiderOwingDto::riderName).containsExactly("Asha");
        setRootCtx();
        assertThat(sessionService.xRead(sessionUid).expectedCashAmount())
                .as("the drawer expects exactly what the rider handed in").isEqualByComparingTo("21240");
    }

    @Test
    void anOrderThatCannotBePriced_isCountedAndLeavesTheRestOfTheListsAlone() {
        RestaurantOrderDto priced = delivery(juma, tacos);
        RestaurantOrderDto unpriced = delivery(juma, latte);
        RestaurantOrderDto alone = delivery(asha, latte);
        for (RestaurantOrderDto o : List.of(priced, unpriced, alone)) {
            deliveries.sendOut(o.uid(), null);
        }
        jdbc.update("DELETE FROM product_prices WHERE product_id = ?", latte.id());

        assertThat(riders.owing(null)).satisfiesExactly(
                a -> {
                    assertThat(a.riderName()).isEqualTo("Asha");
                    assertThat(a.orders()).isEqualTo(1);
                    assertThat(a.unpriced()).isEqualTo(1);
                    assertThat(a.amount()).as("unknown, not zero").isNull();
                },
                j -> {
                    assertThat(j.orders()).isEqualTo(2);
                    assertThat(j.unpriced()).isEqualTo(1);
                    assertThat(j.amount()).isEqualByComparingTo("14160");
                });
        assertThat(deliveries.list(null, null, null, null, null)).extracting(RestaurantOrderDto::uid)
                .containsExactlyInAnyOrder(priced.uid(), unpriced.uid(), alone.uid());
        stock(tacos, latte);
        setCashierCtx();
        assertThatThrownBy(() -> riders.settle(juma.uid(), settle("u1", priced.uid(), unpriced.uid())))
                .hasMessageContaining("price");
        assertThat(invoiceRepo.findAll()).isEmpty();
    }

    @Test
    void returnedOrder_owesNothing_andCannotBeSettled() {
        RestaurantOrderDto a = delivery(juma, tacos);
        deliveries.sendOut(a.uid(), null);
        deliveries.returned(a.uid(), "Wrong address");
        assertThat(riders.owing(null)).isEmpty();
        setCashierCtx();
        assertThatThrownBy(() -> riders.settle(juma.uid(), settle("k", a.uid()))).hasMessageContaining("came back");
    }

    @Test
    void list_showsWhatIsUnpaid_andFilters() {
        RestaurantOrderDto a = delivery(juma, tacos);
        RestaurantOrderDto b = delivery(null, latte);
        jdbc.update("UPDATE restaurant_orders SET opened_at = now() - interval '3 days' WHERE uid = ?", a.uid());
        deliveries.sendOut(a.uid(), null);
        assertThat(deliveries.list(null, null, null, null, null)).extracting(RestaurantOrderDto::uid)
                .as("an unpaid one from days ago is still listed").containsExactly(a.uid(), b.uid());
        assertThat(deliveries.list(null, List.of(RestaurantDeliveryStatus.OUT), null, null, null)).hasSize(1);
        assertThat(deliveries.list(null, null, juma.uid(), null, null)).hasSize(1);
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Dar_es_Salaam"));
        assertThat(deliveries.list(null, null, null, today, today)).extracting(RestaurantOrderDto::uid)
                .containsExactly(b.uid());
        assertThatThrownBy(() -> deliveries.list(otherBranch.getUid(), null, null, null, null))
                .isInstanceOf(ForbiddenException.class);

        deliveries.delivered(a.uid());
        setRootCtx();
        jdbc.update("UPDATE restaurant_deliveries SET sent_out_at = delivered_at - interval '30 minutes', "
                + "fee_amount = 2000 WHERE status = 'DELIVERED'");
        var report = bookingReports.deliveries(company.getId(), today.minusDays(1), today, null);
        assertThat(report.rows()).singleElement().satisfies(r -> {
            assertThat(r.riderName()).isEqualTo("Juma");
            assertThat(r.orders()).isEqualTo(1);
            assertThat(r.delivered()).isEqualTo(1);
            assertThat(r.fees()).isEqualByComparingTo("2000");
            assertThat(r.averageMinutes()).isEqualByComparingTo("30");
        });
        assertThat(report.totals().averageMinutes()).isEqualByComparingTo("30");
    }

    @Test
    void riders_areNamedOncePerBranch_andAnInactiveOneCarriesNothing() {
        as(manager);
        assertThatThrownBy(() -> riders.create(new RestaurantRiderRequest(null, " juma ", null, null)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("already has a rider");
        riders.update(juma.uid(), new RestaurantRiderRequest(null, "Juma", "0712", MasterStatus.INACTIVE));
        assertThatThrownBy(() -> delivery(juma, tacos)).hasMessageContaining("no longer an active rider");
        setRootCtx();
        RestaurantRiderDto there = riders.create(new RestaurantRiderRequest(otherBranch.getUid(), "Far", null, null));
        as(waiter);
        assertThatThrownBy(() -> delivery(there, tacos)).hasMessageContaining("another branch");
        assertThatThrownBy(() -> riders.list(otherBranch.getUid())).isInstanceOf(ForbiddenException.class);
        as(manager);
        assertThatThrownBy(() -> riders.update(there.uid(), new RestaurantRiderRequest(null, "Far", null, null)))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void kitchenSlips_sayWhereADeliveryGoes_andNothingNewOnOtherOrders() {
        orders.stationSlips(kitchen.uid(), null);
        java.time.Instant before = java.time.Instant.now().minusSeconds(1);
        RestaurantOrderDto out = delivery(juma, tacos);
        var sent = orders.send(out.uid());
        assertThat(sent.slips()).singleElement().satisfies(s -> {
            assertThat(s.customerName()).isEqualTo("Mama Salma");
            assertThat(s.delivery().phone()).isEqualTo("0755 111");
            assertThat(s.delivery().address()).isEqualTo("House 5, Mbezi");
        });
        RestaurantOrderDto eatIn = orders.open(new CreateRestaurantOrderRequest(null, table1.uid(), null, null));
        orders.addLine(eatIn.uid(), item(tacos));
        orders.send(eatIn.uid());
        assertThat(orders.slips(out.uid(), null, null)).singleElement()
                .satisfies(s -> assertThat(s.delivery().address()).isEqualTo("House 5, Mbezi"));
        assertThat(orders.stationSlips(kitchen.uid(), before).slips()).hasSize(2).allSatisfy(s -> {
            boolean goesOut = s.orderType() == RestaurantOrderType.DELIVERY;
            assertThat(s.customerName()).isEqualTo(goesOut ? "Mama Salma" : null);
            assertThat(s.delivery() != null).isEqualTo(goesOut);
        });
    }

    @Test
    void aDepositTender_isRefusedOnEverySalePath() {
        stock(tacos);
        setCashierCtx();
        var deposit = List.of(new PosSaleRequest.PosTender(TenderType.DEPOSIT, new BigDecimal("14160"),
                null, null, null, null, null));
        assertThatThrownBy(() -> posSales.processTillSale("dep-1", new PosSaleRequest(sessionUid, customerId,
                null, "TZS", List.of(new PosSaleRequest.LineItem(tacos.id(), pcsId, BigDecimal.ONE, null, null)),
                deposit, null, null))).isInstanceOf(PosSaleFlowException.class)
                .hasMessageContaining("only be used on the bill of its own booking");
        RestaurantOrderDto o = delivery(juma, tacos);
        assertThatThrownBy(() -> orders.pay(o.uid(), "dep-2", new PayRestaurantOrderRequest(sessionUid,
                customerId, "TZS", deposit, null, null, null, null))).isInstanceOf(PosSaleFlowException.class)
                .hasMessageContaining("only be used on the bill of its own booking");
        setRootCtx();
        String customerUid = jdbc.queryForObject("SELECT uid FROM customers WHERE id = ?", String.class, customerId);
        String agentUid = jdbc.queryForObject("SELECT uid FROM agents LIMIT 1", String.class);
        var draft = invoiceService.create(new CreateSalesInvoiceRequest(company.getUid(), customerUid, agentUid,
                "TZS", null, null));
        assertThatThrownBy(() -> invoiceService.addPayment(draft.uid(), new AddPaymentRequest(
                TenderType.DEPOSIT, BigDecimal.TEN, "TZS", null)))
                .hasMessageContaining("only be used on the bill of its own booking");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_invoice_payments", Long.class)).isZero();
    }

    @Test
    void overHttp_eachRoleDoesItsPart() throws Exception {
        stock(tacos);
        String base = "/api/v1/restaurant/";
        assertThat(http(waiter, HttpMethod.POST, base + "riders", Map.of("name", "New")).status()).isEqualTo(403);
        assertThat(http(cashier(), HttpMethod.GET, base + "riders", null).data()).hasSize(2);
        assertThat(http(manager, HttpMethod.POST, base + "riders", Map.of("name", "New")).status()).isEqualTo(201);

        var opened = http(waiter, HttpMethod.POST, base + "orders", Map.of("orderType", "DELIVERY",
                "customerName", "Salma", "delivery", Map.of("phone", "0755", "address", "Mbezi",
                        "riderUid", juma.uid())));
        assertThat(opened.status()).as(opened.raw()).isEqualTo(201);
        String uid = opened.data().path("uid").asText();
        http(waiter, HttpMethod.POST, base + "orders/uid/" + uid + "/lines",
                Map.of("productId", tacos.id(), "unitId", pcsId));
        var out = http(waiter, HttpMethod.POST, base + "orders/uid/" + uid + "/delivery/out", null);
        assertThat(out.data().path("delivery").path("status").asText()).as(out.raw()).isEqualTo("OUT");
        assertThat(http(cashier(), HttpMethod.GET, base + "riders/owing", null).data().get(0)
                .path("amount").decimalValue()).isEqualByComparingTo("14160");

        Map<String, Object> settle = Map.of("sessionUid", sessionUid, "orderUids", List.of(uid),
                "tenderType", "CASH", "customerId", customerId, "currency", "TZS", "idempotencyKey", "h1");
        String url = base + "riders/uid/" + juma.uid() + "/settle";
        assertThat(http(waiter, HttpMethod.POST, url, settle).status()).as("a waiter takes no money").isEqualTo(403);
        var paid = http(cashier(), HttpMethod.POST, url, settle);
        assertThat(paid.status()).as(paid.raw()).isEqualTo(200);
        assertThat(paid.data().path("total").isNumber()).isTrue();
        assertThat(paid.data().path("payments").get(0).path("order").path("status").asText()).isEqualTo("PAID");
        var csv = http(manager, HttpMethod.GET, "/api/v1/reports/restaurant/deliveries/export?format=CSV&from="
                + LocalDate.now() + "&to=" + LocalDate.now(), null);
        assertThat(csv.raw()).contains("Delivery fees");
    }
}
