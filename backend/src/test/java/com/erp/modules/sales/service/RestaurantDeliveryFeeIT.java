package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import com.erp.modules.products.domain.dto.ProductDto;
import com.erp.modules.sales.domain.dto.BillRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.CreateRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.QuoteRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.RestaurantDeliveryRequest;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantRiderRequest;
import com.erp.modules.sales.domain.dto.SettleRiderRequest;
import com.erp.modules.sales.domain.dto.UpdateRestaurantSettingsRequest;
import com.erp.modules.sales.domain.dto.VoidInvoiceRequest;
import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.modules.sales.domain.enums.TenderType;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The delivery fee from the setting to the ledger and the rider's hand-in (ADR-0085 C-4). */
class RestaurantDeliveryFeeIT extends RestaurantItSupport {

    @Autowired RestaurantSettingsService settings;
    @Autowired RestaurantDeliveryService deliveries;
    @Autowired RestaurantRiderService riders;

    private ProductDto fee;

    /** 10% service charge as well, which a delivery must not carry. */
    private void usualFee(String amount) {
        setRootCtx();
        fee = serviceItem("Delivery fee");
        settings.update(null, new UpdateRestaurantSettingsRequest(new BigDecimal("10"), true, true,
                serviceItem("Service charge").uid(), new BigDecimal(amount), fee.uid(), null));
        setCashierCtx();
    }

    private RestaurantOrderDto delivery(String feeAmount) {
        RestaurantOrderDto o = orders.open(new CreateRestaurantOrderRequest(
                RestaurantOrderType.DELIVERY, null, null, null, null, "Salma",
                new RestaurantDeliveryRequest("0755 111", "House 5",
                        feeAmount == null ? null : new BigDecimal(feeAmount), null)));
        return orders.addLine(o.uid(), item(tacos));
    }

    private static RestaurantDeliveryRequest onlyFee(String amount) {
        return new RestaurantDeliveryRequest(null, null, new BigDecimal(amount), null);
    }

    @Test
    void theUsualFee_isOnTheBillTheSaleAndTheLedger_andAVoidTakesItBack() {
        usualFee("2360");
        stock(tacos);
        setCashierCtx();
        RestaurantOrderDto o = delivery(null);
        assertThat(o.delivery().feeAmount()).isEqualByComparingTo("2360");
        assertThat(o.deliveryFeeAmount()).isEqualByComparingTo("2360");

        var bill = orders.bill(o.uid(), new BillRestaurantOrderRequest(customerId, "TZS"));
        assertThat(bill.lines()).as("the fee is not one of the items").hasSize(1);
        assertThat(bill.deliveryFeeAmount()).isEqualByComparingTo("2360");
        assertThat(bill.serviceChargeAmount()).as("a delivery carries no service charge").isZero();
        assertThat(bill.grossTotal()).isEqualByComparingTo("16520");
        var quote = orders.quote(o.uid(), new QuoteRestaurantOrderRequest(customerId, "TZS",
                new BigDecimal("50"), null));
        assertThat(quote.grossTotal()).as("a discount leaves the fee alone").isEqualByComparingTo("9440");

        var paid = orders.pay(o.uid(), "fee-1", payment(bill.grossTotal()));
        assertThat(paid.invoice().grossTotalAmount()).isEqualByComparingTo("16520");
        dispatchAll();
        assertThat(journal("SALES", paid.invoice().uid())).containsOnly(
                entry(account("CASH"), money("16520")),
                entry(account("SALES_REVENUE"), money("-14000")),
                entry(account("VAT_PAYABLE"), money("-2520")));

        setRootCtx();
        posSales.reverseSale(paid.invoice().uid(), new VoidInvoiceRequest("Wrong address"));
        dispatchAll();
        assertThat(journal("SALES_REVERSAL", paid.invoice().uid())).containsOnly(
                entry(account("CASH"), money("-16520")),
                entry(account("SALES_REVENUE"), money("14000")),
                entry(account("VAT_PAYABLE"), money("2520")));
    }

    @Test
    void aChangedFee_reopensThePrintedBill_andTheRiderOwesAndHandsInTheNewTotal() {
        usualFee("2000");
        var juma = riders.create(new RestaurantRiderRequest(null, "Juma", null, null));
        stock(tacos);
        setCashierCtx();
        RestaurantOrderDto o = delivery("500");
        orders.bill(o.uid(), new BillRestaurantOrderRequest(customerId, "TZS"));
        assertThat(deliveries.change(o.uid(), onlyFee("1000")).status())
                .isEqualTo(RestaurantOrderStatus.OPEN);
        deliveries.sendOut(o.uid(), juma.uid());
        assertThat(riders.owing(null)).singleElement().satisfies(r ->
                assertThat(r.amount()).isEqualByComparingTo("15160"));

        var settled = riders.settle(juma.uid(), new SettleRiderRequest(sessionUid, List.of(o.uid()),
                TenderType.CASH, null, null, customerId, "TZS", null, "hand-in-1"));
        assertThat(settled.total()).isEqualByComparingTo("15160");
        assertThat(settled.payments().get(0).order().deliveryFeeAmount()).isEqualByComparingTo("1000");
        assertThat(riders.owing(null)).isEmpty();
        setRootCtx();
        assertThat(sessionService.xRead(sessionUid).expectedCashAmount()).isEqualByComparingTo("15160");
    }

    @Test
    void aFeeNeedsAnItemToBeSoldAs_andWholeShillings_andNoFeeAddsNoLine() {
        setCashierCtx();
        assertThatThrownBy(() -> delivery("1000")).hasMessageContaining("Choose the service item");
        RestaurantOrderDto none = delivery(null);
        assertThat(none.delivery().feeAmount()).isZero();
        assertThatThrownBy(() -> deliveries.change(none.uid(), onlyFee("1000")))
                .hasMessageContaining("Choose the service item");
        assertThat(orders.quote(none.uid(), new QuoteRestaurantOrderRequest(customerId, "TZS", null, null))
                .grossTotal()).isEqualByComparingTo("14160");

        usualFee("2000");
        assertThat(delivery("0").delivery().feeAmount()).as("typed as free").isZero();
        assertThatThrownBy(() -> delivery("10.1234")).hasMessageContaining("decimal places");
        assertThatThrownBy(() -> orders.addLine(none.uid(), item(fee)))
                .hasMessageContaining("cannot be ordered");
        RestaurantOrderDto o = delivery(null);
        assertThatThrownBy(() -> orders.quote(o.uid(),
                new QuoteRestaurantOrderRequest(customerId, "USD", null, null)))
                .isInstanceOf(RuntimeException.class);
    }
}
