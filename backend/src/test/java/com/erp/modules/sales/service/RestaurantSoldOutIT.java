package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.sales.domain.exception.PosSaleFlowException;
import com.erp.modules.sales.domain.dto.CancelRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CreateRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.SetSoldOutRequest;
import com.erp.modules.sales.domain.dto.SoldOutDto;
import com.erp.modules.sales.domain.dto.SplitRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.UpdateRestaurantOrderLineRequest;
import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Items sold out, or with only a few left, for today (ADR-0085 A-1). */
class RestaurantSoldOutIT extends RestaurantItSupport {

    @Autowired SoldOutService soldOut;

    private RequestContext.Principal waiter;
    private RequestContext.Principal cashier;

    @BeforeEach
    void staffWhoAreNotRoot() {
        stock(tacos, latte);
        grantRole(cashierId, "CASHIER");
        staff("so_waiter", "Neema Waiter", "WAITER");
        setWaiterCtx("so_waiter");
        waiter = RequestContext.get();
        setCashierCtx();
        cashier = RequestContext.get();
        RequestContext.set(waiter);
    }

    private SoldOutDto mark(ProductDto p, String limit) {
        return soldOut.set(new SetSoldOutRequest(null, p.uid(), new BigDecimal(limit)));
    }

    private BigDecimal remaining(ProductDto p) {
        return soldOut.list(null).stream().filter(s -> s.productId().equals(p.id()))
                .map(SoldOutDto::remaining).findFirst().orElseThrow();
    }

    private RestaurantOrderDto takeaway() {
        return orders.open(new CreateRestaurantOrderRequest(RestaurantOrderType.TAKEAWAY, null, null,
                null));
    }

    private void sellAtTheTill(String key, ProductDto p, String qty) {
        posSales.processTillSale(key, new PosSaleRequest(sessionUid, customerId, null, "TZS",
                List.of(new PosSaleRequest.LineItem(p.id(), pcsId, new BigDecimal(qty), null, null)),
                null, null, null, null, null));
    }

    private static void refused(String code, String says, ThrowingCallable what) {
        assertThatThrownBy(what).isInstanceOf(PosSaleFlowException.class).hasMessageContaining(says)
                .extracting(e -> ((PosSaleFlowException) e).getErrorCode()).isEqualTo(code);
    }

    private static UpdateRestaurantOrderLineRequest quantity(String qty) {
        return new UpdateRestaurantOrderLineRequest(new BigDecimal(qty), null, null, null);
    }

    // ------------------------------------------------------------------ sold out

    @Test
    void soldOut_isRefusedOnAnOrderAndAtTheTill_andNothingElseIs() {
        SoldOutDto marked = mark(tacos, "0");
        assertThat(marked.remaining()).isZero();
        assertThat(marked.markedByName()).isEqualTo("Neema Waiter");
        assertThat(marked.productUid()).isEqualTo(tacos.uid());

        RestaurantOrderDto order = takeaway();
        refused("SOLD_OUT", "Grilled Chicken Tacos is sold out",
                () -> orders.addLine(order.uid(), item(tacos)));
        orders.addLine(order.uid(), item(latte));
        RequestContext.set(cashier);
        refused("SOLD_OUT", "sold out", () -> sellAtTheTill("so-1", tacos, "1"));
        assertThat(invoiceRepo.count()).isZero();
        sellAtTheTill("so-2", latte, "1");

        RequestContext.set(waiter);
        soldOut.clear(null, tacos.uid());
        soldOut.clear(null, tacos.uid());
        assertThat(soldOut.list(null)).isEmpty();
        orders.addLine(order.uid(), item(tacos));
    }

    @Test
    void theMarkEndsByItselfTheNextDay() {
        mark(tacos, "0");
        jdbc.update("UPDATE product_sold_out SET business_date = business_date - 1");
        assertThat(soldOut.list(null)).isEmpty();
        orders.addLine(takeaway().uid(), item(tacos));

        assertThat(mark(tacos, "2").remaining()).as("counted from now, not from yesterday")
                .isEqualByComparingTo("2");
    }

    @Test
    void anotherCompanysItem_isNotFound() {
        assertThatThrownBy(() -> soldOut.set(new SetSoldOutRequest(null, "NOSUCHITEM", BigDecimal.ZERO)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void anOpenTableIsStillPaid_andARepeatedSaleStillAnswered() {
        RestaurantOrderDto order = openWith(tacos);
        RequestContext.set(cashier);
        sellAtTheTill("so-again", tacos, "1");
        mark(tacos, "0");
        assertThat(orders.pay(order.uid(), "so-pay", payment(new BigDecimal("14160"))).order().status())
                .isEqualTo(RestaurantOrderStatus.PAID);
        sellAtTheTill("so-again", tacos, "1");
        assertThat(invoiceRepo.count()).isEqualTo(2);
    }

    // ------------------------------------------------------------------ only N left

    @Test
    void onlyNLeft_countsOrdersAndTillSalesSinceTheMark_onceEach() {
        RestaurantOrderDto before = openWith(tacos);
        mark(tacos, "5");
        assertThat(remaining(tacos)).as("ordered before the count").isEqualByComparingTo("5");

        RestaurantOrderDto order = takeaway();
        orders.addLine(order.uid(), item(tacos));
        orders.addLine(order.uid(), item(tacos));
        assertThat(remaining(tacos)).isEqualByComparingTo("3");
        RequestContext.set(cashier);
        sellAtTheTill("n-1", tacos, "1");
        assertThat(remaining(tacos)).isEqualByComparingTo("2");
        orders.pay(order.uid(), "n-pay", payment(new BigDecimal("28320")));
        orders.pay(before.uid(), "n-pay-2", payment(new BigDecimal("14160")));
        assertThat(remaining(tacos)).as("paying an order uses up nothing more")
                .isEqualByComparingTo("2");

        refused("ONLY_N_LEFT", "Only 2 left of Grilled Chicken Tacos",
                () -> sellAtTheTill("n-2", tacos, "3"));
        sellAtTheTill("n-3", tacos, "2");
        refused("SOLD_OUT", "sold out", () -> sellAtTheTill("n-4", tacos, "1"));
        assertThat(mark(tacos, "4").remaining()).as("marked again").isEqualByComparingTo("4");
    }

    @Test
    void raisingAQuantity_isChecked_alsoOnALineOlderThanTheMark() {
        RestaurantOrderDto old = takeaway();
        old = orders.addLine(old.uid(), item(tacos));
        String oldUid = old.uid();
        String oldLine = old.lines().get(0).uid();
        mark(tacos, "3");

        refused("ONLY_N_LEFT", "Only 3 left",
                () -> orders.updateLine(oldUid, oldLine, quantity("5")));
        orders.updateLine(oldUid, oldLine, quantity("2"));
        assertThat(remaining(tacos)).as("one more on the old line").isEqualByComparingTo("2");
        orders.addLine(oldUid, item(tacos));
        assertThat(remaining(tacos)).as("tapped again, it joins the old line").isEqualByComparingTo("1");

        RestaurantOrderDto fresh = takeaway();
        fresh = orders.addLine(fresh.uid(), item(tacos));
        String freshUid = fresh.uid();
        String freshLine = fresh.lines().get(0).uid();
        refused("SOLD_OUT", "sold out", () -> orders.updateLine(freshUid, freshLine, quantity("2")));
        orders.deleteLine(freshUid, freshLine);
        assertThat(remaining(tacos)).as("taken off again").isEqualByComparingTo("1");
    }

    @Test
    void aSplitMovesFood_andACancelledOrderGivesItBack() {
        RestaurantOrderDto order = takeaway();
        order = orders.addLine(order.uid(), item(tacos));
        order = orders.addLine(order.uid(), item(tacos));
        order = orders.addLine(order.uid(), item(tacos));
        mark(tacos, "4");
        String line = order.lines().get(0).uid();
        orders.split(order.uid(), new SplitRestaurantOrderRequest(
                List.of(new SplitRestaurantOrderRequest.Item(line, BigDecimal.ONE))));
        assertThat(remaining(tacos)).as("moved, not ordered again").isEqualByComparingTo("4");

        RestaurantOrderDto other = takeaway();
        orders.addLine(other.uid(), item(tacos));
        assertThat(remaining(tacos)).isEqualByComparingTo("3");
        orders.cancel(other.uid(), new CancelRestaurantOrderRequest("left", null));
        assertThat(remaining(tacos)).isEqualByComparingTo("4");
    }

    // ------------------------------------------------------------------ the last one

    @Test
    void severalStaffGoForTheLastOne_andOneGetsIt() throws Exception {
        List<String> open = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            open.add(takeaway().uid());
        }
        mark(tacos, "1");
        CyclicBarrier start = new CyclicBarrier(4);
        var pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<Boolean>> tries = new ArrayList<>();
            for (String uid : open) {
                tries.add(pool.submit(attempt(start, waiter, () -> orders.addLine(uid, item(tacos)))));
            }
            tries.add(pool.submit(attempt(start, cashier, () -> sellAtTheTill("last", tacos, "1"))));
            int got = 0;
            for (Future<Boolean> t : tries) {
                got += t.get() ? 1 : 0;
            }
            assertThat(got).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(remaining(tacos)).isZero();
    }

    private static Callable<Boolean> attempt(CyclicBarrier start, RequestContext.Principal who,
                                             Runnable take) {
        return () -> {
            RequestContext.set(who);
            try {
                start.await();
                take.run();
                return true;
            } catch (PosSaleFlowException refused) {
                assertThat(refused.getErrorCode()).isEqualTo("SOLD_OUT");
                return false;
            } finally {
                RequestContext.clear();
            }
        };
    }
}
