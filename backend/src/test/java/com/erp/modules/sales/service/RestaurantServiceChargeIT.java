package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.sales.domain.dto.AddRestaurantOrderLineRequest;
import com.erp.modules.sales.domain.dto.BillRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CreateRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.PayRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.PosSaleReturnRequest;
import com.erp.modules.sales.domain.dto.QuoteRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.RestaurantBillDto;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantPaymentDto;
import com.erp.modules.sales.domain.dto.ServiceChargeChangeRequest;
import com.erp.modules.sales.domain.dto.SplitRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.UpdateRestaurantSettingsRequest;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.platform.common.api.ForbiddenException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The service charge on a restaurant bill, from the setting to the ledger (ADR-0085 A-2 to A-4). */
class RestaurantServiceChargeIT extends RestaurantItSupport {

    @Autowired RestaurantSettingsService settings;
    @Autowired ObjectMapper mapper;

    private ProductDto charge;

    private void chargeTenPercent() {
        setRootCtx();
        charge = serviceItem("Service charge");
        settings.update(null, new UpdateRestaurantSettingsRequest(new BigDecimal("10"), null, null,
                charge.uid(), null, null, null));
        setCashierCtx();
    }

    private RestaurantBillDto bill(RestaurantOrderDto order) {
        return orders.bill(order.uid(), new BillRestaurantOrderRequest(customerId, "TZS"));
    }

    // ------------------------------------------------------------------ off by default

    @Test
    void off_theBillTheSaleAndTheJournalAreWhatTheyWere() {
        stock(tacos);
        setCashierCtx();
        RestaurantOrderDto order = openWith(tacos);
        RestaurantBillDto bill = bill(order);
        assertThat(bill.netTotal()).isEqualByComparingTo("12000");
        assertThat(bill.vatTotal()).isEqualByComparingTo("2160");
        assertThat(bill.grossTotal()).isEqualByComparingTo("14160");
        assertThat(bill.serviceChargePercent()).isZero();
        assertThat(bill.serviceChargeAmount()).isZero();
        assertThat(bill.deliveryFeeAmount()).isZero();
        assertThat(bill.depositAvailable()).isZero();
        assertThat(bill.amountDue()).isEqualByComparingTo("14160");

        RestaurantPaymentDto paid = orders.pay(order.uid(), "off-1", payment(bill.grossTotal()));
        dispatchAll();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales_invoice_lines l JOIN sales_invoices i"
                + " ON i.id = l.invoice_id WHERE i.uid = ?", Long.class, paid.invoice().uid()))
                .isEqualTo(1);
        assertThat(journal("SALES", paid.invoice().uid())).containsOnly(
                entry(account("CASH"), money("14160")),
                entry(account("SALES_REVENUE"), money("-12000")),
                entry(account("VAT_PAYABLE"), money("-2160")));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM gl_configs WHERE company_id = ?"
                + " AND config_key = 'SERVICE_CHARGE_REVENUE'", Long.class, company.getId()))
                .as("no account is opened for a company that charges none").isZero();
        assertThat(jdbc.queryForObject("SELECT service_charge_amount FROM restaurant_orders"
                + " WHERE uid = ?", BigDecimal.class, order.uid())).isNull();
    }

    @Test
    void aRequestBodyCannotAddAChargeLine() throws Exception {
        PosSaleRequest read = mapper.readValue("""
                {"sessionUid":"S","customerId":"1","currency":"TZS",
                 "lines":[{"productId":"1","unitId":"1","quantity":1}],
                 "billExtras":[{"kind":"SERVICE_CHARGE","productId":"1","grossAmount":5}]}""",
                PosSaleRequest.class);
        assertThat(read.billExtras()).isNull();
        assertThat(read.lines()).hasSize(1);
    }

    // ------------------------------------------------------------------ the charge

    @Test
    void vatExclusivePrices_theChargeIsOnTheBillTheSaleAndItsOwnAccount_andAVoidTakesItBack() {
        chargeTenPercent();
        stock(tacos);
        setCashierCtx();
        RestaurantOrderDto order = openWith(tacos);
        assertThat(order.serviceChargePercent()).isEqualByComparingTo("10");
        assertThat(order.serviceChargeAmount()).as("known once billed").isNull();

        RestaurantBillDto bill = bill(order);
        assertThat(bill.lines()).as("the charge is not one of the items").hasSize(1);
        assertThat(bill.serviceChargeAmount()).isEqualByComparingTo("1416");
        assertThat(bill.netTotal()).isEqualByComparingTo("13200");
        assertThat(bill.vatTotal()).isEqualByComparingTo("2376");
        assertThat(bill.grossTotal()).isEqualByComparingTo("15576");
        assertThat(bill.amountDue()).isEqualByComparingTo("15576");
        assertThat(orders.get(order.uid()).amountDue()).isEqualByComparingTo("15576");

        RestaurantPaymentDto paid = orders.pay(order.uid(), "sc-1", payment(bill.grossTotal()));
        assertThat(paid.invoice().grossTotalAmount()).isEqualByComparingTo("15576");
        assertThat(paid.order().serviceChargeAmount()).isEqualByComparingTo("1416");
        assertThat(paid.order().amountDue()).isZero();
        dispatchAll();
        assertThat(account("SERVICE_CHARGE_REVENUE")).isEqualTo("4110");
        assertThat(journal("SALES", paid.invoice().uid())).containsOnly(
                entry(account("CASH"), money("15576")),
                entry(account("SALES_REVENUE"), money("-12000")),
                entry("4110", money("-1200")),
                entry(account("VAT_PAYABLE"), money("-2376")));

        setRootCtx();
        posSales.reverseSale(paid.invoice().uid(), new VoidInvoiceRequest("Wrong table"));
        dispatchAll();
        assertThat(journal("SALES_REVERSAL", paid.invoice().uid())).containsOnly(
                entry(account("CASH"), money("-15576")),
                entry(account("SALES_REVENUE"), money("12000")),
                entry("4110", money("1200")),
                entry(account("VAT_PAYABLE"), money("2376")));
    }

    @Test
    void vatInclusivePrices_theLedgerStillBalancesToTheBill() {
        chargeTenPercent();
        jdbc.update("UPDATE price_lists SET price_includes_vat = true WHERE uid = ?", priceListUid);
        stock(tacos);
        setCashierCtx();
        RestaurantOrderDto order = openWith(tacos);
        RestaurantBillDto bill = bill(order);
        assertThat(bill.serviceChargeAmount()).isEqualByComparingTo("1200");
        assertThat(bill.grossTotal()).isEqualByComparingTo("13200");

        RestaurantPaymentDto paid = orders.pay(order.uid(), "sc-incl", payment(bill.grossTotal()));
        dispatchAll();
        var j = journal("SALES", paid.invoice().uid());
        assertThat(j.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)).isZero();
        assertThat(j.get(account("CASH"))).isEqualByComparingTo("13200");
        BigDecimal chargeNet = jdbc.queryForObject("SELECT l.net_amount FROM sales_invoice_lines l"
                + " JOIN sales_invoices i ON i.id = l.invoice_id"
                + " WHERE i.uid = ? AND l.price_source = 'SERVICE_CHARGE'", BigDecimal.class,
                paid.invoice().uid());
        assertThat(j.get("4110").negate()).isEqualByComparingTo(chargeNet);
        assertThat(j.get(account("SALES_REVENUE")).negate())
                .isEqualByComparingTo(paid.invoice().netTotalAmount().subtract(chargeNet));
    }

    @Test
    void aDiscountComesOffTheFoodFirst_andTheChargeIsOnWhatIsLeft() {
        chargeTenPercent();
        stock(tacos);
        setCashierCtx();
        RestaurantOrderDto order = openWith(tacos);
        var quote = orders.quote(order.uid(), new QuoteRestaurantOrderRequest(customerId, "TZS",
                new BigDecimal("50"), null));
        assertThat(quote.undiscountedTotal()).isEqualByComparingTo("14160");
        assertThat(quote.discountTotal()).isEqualByComparingTo("7080");
        assertThat(quote.serviceChargeAmount()).isEqualByComparingTo("708");
        assertThat(quote.grossTotal()).isEqualByComparingTo("7788");
        assertThat(quote.amountDue()).isEqualByComparingTo("7788");

        RestaurantPaymentDto paid = orders.pay(order.uid(), "sc-disc", new PayRestaurantOrderRequest(
                sessionUid, customerId, "TZS", null, null, quote.grossTotal(), null, null,
                new BigDecimal("50"), null, null));
        assertThat(paid.invoice().grossTotalAmount()).isEqualByComparingTo("7788");
        assertThat(paid.order().serviceChargeAmount()).isEqualByComparingTo("708");
    }

    @Test
    void takeawayIsNotCharged_unlessTheBranchSaysSo() {
        chargeTenPercent();
        RestaurantOrderDto order = orders.open(new CreateRestaurantOrderRequest(
                RestaurantOrderType.TAKEAWAY, null, null, null));
        orders.addLine(order.uid(), item(tacos));
        assertThat(bill(order).grossTotal()).isEqualByComparingTo("14160");
        assertThatThrownBy(() -> orders.removeServiceCharge(order.uid(),
                new ServiceChargeChangeRequest("none to remove", null)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("no service charge");

        setRootCtx();
        settings.update(null, new UpdateRestaurantSettingsRequest(null, null, true, null, null, null, null));
        setCashierCtx();
        assertThat(bill(order).grossTotal()).isEqualByComparingTo("15576");
    }

    @Test
    void aSplitBillIsChargedOnEachPart() {
        chargeTenPercent();
        RestaurantOrderDto order = openWith(tacos);
        order = orders.addLine(order.uid(), item(latte));
        String latteLine = order.lines().stream().filter(l -> l.productId().equals(latte.id()))
                .findFirst().orElseThrow().uid();
        var split = orders.split(order.uid(), new SplitRestaurantOrderRequest(
                List.of(new SplitRestaurantOrderRequest.Item(latteLine, null))));
        assertThat(bill(split.original()).serviceChargeAmount()).isEqualByComparingTo("1416");
        assertThat(bill(split.created()).serviceChargeAmount()).isEqualByComparingTo("708");
    }

    // ------------------------------------------------------------------ taking it off

    @Test
    void takingItOffNeedsAManager_andThePrintedBillNoLongerStands() {
        chargeTenPercent();
        stock(tacos);
        Long waiterId = staff("sc_waiter", "Neema Waiter", "WAITER");
        setWaiterCtx("sc_waiter");
        RestaurantOrderDto order = openWith(tacos);
        bill(order);

        assertThatThrownBy(() -> orders.removeServiceCharge(order.uid(),
                new ServiceChargeChangeRequest("Slow service", null)))
                .isInstanceOf(ForbiddenException.class).hasMessageContaining("manager's approval");
        assertThatThrownBy(() -> orders.removeServiceCharge(order.uid(),
                new ServiceChargeChangeRequest("Slow service", userUid(waiterId))))
                .as("nobody approves their own request").isInstanceOf(ForbiddenException.class);
        assertThat(orders.get(order.uid()).serviceChargeRemoved()).isFalse();

        RestaurantOrderDto off = orders.removeServiceCharge(order.uid(),
                new ServiceChargeChangeRequest("Slow service", userUid(rootId)));
        assertThat(off.serviceChargeRemoved()).isTrue();
        assertThat(off.serviceChargePercent()).isZero();
        assertThat(off.status()).isEqualTo(RestaurantOrderStatus.OPEN);
        assertThat(jdbc.queryForObject("SELECT service_charge_authorised_by FROM restaurant_orders"
                + " WHERE uid = ?", Long.class, order.uid())).isEqualTo(rootId);
        assertThat(bill(order).grossTotal()).isEqualByComparingTo("14160");

        setRootCtx();
        assertThat(orders.restoreServiceCharge(order.uid(),
                new ServiceChargeChangeRequest(null, null)).serviceChargeRemoved()).isFalse();
        assertThatThrownBy(() -> orders.removeServiceCharge(order.uid(),
                new ServiceChargeChangeRequest(" ", null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Say why");
        setCashierCtx();
        assertThat(bill(order).grossTotal()).isEqualByComparingTo("15576");
    }

    // ------------------------------------------------------------------ returns and reports

    @Test
    void returningTheCharge_debitsItsOwnAccount_andFoodReportsLeaveItOut() {
        chargeTenPercent();
        stock(tacos);
        setCashierCtx();
        RestaurantOrderDto order = openWith(tacos);
        RestaurantBillDto bill = bill(order);
        RestaurantPaymentDto paid = orders.pay(order.uid(), "sc-ret", payment(bill.grossTotal()));

        setRootCtx();
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Dar_es_Salaam"));
        Long co = company.getId();
        var waiters = reports.waiterSales(co, today, today, null, null);
        assertThat(waiters.totals().amount()).isEqualByComparingTo("14160");
        assertThat(waiters.totals().serviceCharge()).isEqualByComparingTo("1416");
        assertThat(reports.waiterItems(co, today, today, null, null).rows()).singleElement()
                .satisfies(r -> assertThat(r.name()).isEqualTo(tacos.name()));
        assertThat(reports.bills(co, today, today, null, null).rows()).singleElement().satisfies(r -> {
            assertThat(r.amount()).as("the whole bill").isEqualByComparingTo("15576");
            assertThat(r.serviceCharge()).isEqualByComparingTo("1416");
            assertThat(r.items()).isEqualTo(tacos.name());
        });
        var summary = reports.billsSummary(co, today, today, null, null).totals();
        assertThat(summary.tenders().get(0)).isEqualByComparingTo(
                summary.amount().add(summary.serviceCharge()));
        var d = insights.dashboard(co, today, today, null);
        assertThat(d.current().sales()).isEqualByComparingTo("14160");
        assertThat(d.current().serviceCharge()).isEqualByComparingTo("1416");
        assertThat(d.current().spendPerGuest()).isZero();
        assertThat(d.topItems()).singleElement();
        assertThat(d.departments()).singleElement();
        assertThat(d.waiters()).as("no counter sale is invented for the charge").singleElement();
        assertThat(insights.daypart(co, today, today, null).departments()).containsExactly("Food");

        String chargeLine = posReturns.listForSale(paid.invoice().uid()).lines().stream()
                .filter(l -> l.productName().equals("Service charge")).findFirst().orElseThrow()
                .invoiceLineUid();
        var ret = posReturns.returnItems(paid.invoice().uid(), null, new PosSaleReturnRequest(
                "Charged by mistake", null,
                List.of(new PosSaleReturnRequest.LineDto(chargeLine, BigDecimal.ONE))));
        dispatchAll();
        assertThat(journal("SALES_REVERSAL", ret.uid())).containsOnly(
                entry(account("CASH"), money("-1416")),
                entry("4110", money("1200")),
                entry(account("VAT_PAYABLE"), money("216")));

        waiters = reports.waiterSales(co, today, today, null, null);
        assertThat(waiters.totals().amount()).as("the food was not returned")
                .isEqualByComparingTo("14160");
        assertThat(waiters.totals().serviceCharge()).isZero();
        d = insights.dashboard(co, today, today, null);
        assertThat(d.current().sales()).isEqualByComparingTo("14160");
        assertThat(d.current().serviceCharge()).isZero();
        assertThat(d.waiters()).singleElement().satisfies(w -> {
            assertThat(w.amount()).isEqualByComparingTo("14160");
            assertThat(w.serviceCharge()).isZero();
        });
    }

    // ------------------------------------------------------------------ settings

    @Test
    void settings_needAServiceItem_andKeepWhatIsLeftOut() {
        setRootCtx();
        assertThat(settings.get(null).serviceChargePercent()).isZero();
        assertThatThrownBy(() -> settings.update(null, new UpdateRestaurantSettingsRequest(
                new BigDecimal("10"), null, null, null, null, null, null)))
                .hasMessageContaining("Choose the service item");
        assertThatThrownBy(() -> settings.update(null, new UpdateRestaurantSettingsRequest(
                new BigDecimal("10"), null, null, tacos.uid(), null, null, null)))
                .hasMessageContaining("kept in stock");
        assertThatThrownBy(() -> settings.update(null, new UpdateRestaurantSettingsRequest(
                new BigDecimal("31"), null, null, null, null, null, null)))
                .hasMessageContaining("between 0 and 30");
        assertThatThrownBy(() -> settings.update(null, new UpdateRestaurantSettingsRequest(
                null, null, null, null, new BigDecimal("2000"), null, null)))
                .hasMessageContaining("delivery fee");

        chargeTenPercent();
        setRootCtx();
        var kept = settings.update(null, new UpdateRestaurantSettingsRequest(
                null, null, true, null, null, null, null));
        assertThat(kept.serviceChargePercent()).isEqualByComparingTo("10");
        assertThat(kept.serviceChargeProductName()).isEqualTo("Service charge");
        assertThat(kept.serviceChargeTakeaway()).isTrue();

        assertThat(kept.kitchenPaidClearMinutes()).as("nothing saved = the usual time").isNull();
        for (int wrong : new int[] {-1, 4, 1441}) {
            assertThatThrownBy(() -> settings.update(null, new UpdateRestaurantSettingsRequest(
                    null, null, null, null, null, null, wrong)))
                    .hasMessageContaining("between 5 and 1440");
        }
        assertThat(settings.update(null, new UpdateRestaurantSettingsRequest(
                null, null, null, null, null, null, 30)).kitchenPaidClearMinutes()).isEqualTo(30);
        assertThat(settings.update(null, new UpdateRestaurantSettingsRequest(
                null, null, null, null, null, null, null)).kitchenPaidClearMinutes())
                .as("left out = kept").isEqualTo(30);
        assertThat(settings.update(null, new UpdateRestaurantSettingsRequest(
                null, null, null, null, null, null, 0)).kitchenPaidClearMinutes())
                .as("0 = back to the usual time").isNull();

        setCashierCtx();
        RestaurantOrderDto order = openWith(tacos);
        assertThatThrownBy(() -> orders.addLine(order.uid(),
                new AddRestaurantOrderLineRequest(charge.id(), pcsId, null, null)))
                .hasMessageContaining("added to the bill automatically");
    }
}
