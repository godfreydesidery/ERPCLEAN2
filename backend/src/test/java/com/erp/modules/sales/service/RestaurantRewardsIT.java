package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static java.util.Map.entry;

import com.erp.modules.parties.domain.dto.CreateCustomerRequest;
import com.erp.modules.parties.domain.enums.CustomerKind;
import com.erp.modules.parties.domain.enums.PartyType;
import com.erp.modules.sales.domain.dto.AdjustPointsRequest;
import com.erp.modules.sales.domain.dto.BillRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.PayRestaurantOrderRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.RestaurantBillDto;
import com.erp.modules.sales.domain.dto.RestaurantOrderDto;
import com.erp.modules.sales.domain.dto.RestaurantPaymentDto;
import com.erp.modules.sales.domain.dto.RestaurantTipRequest;
import com.erp.modules.sales.domain.dto.RewardsSettingsDto;
import com.erp.modules.sales.domain.dto.SellVoucherRequest;
import com.erp.modules.sales.domain.dto.SoldVoucherDto;
import com.erp.modules.sales.domain.enums.TenderType;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** A restaurant bill paid with a voucher and points (ADR-0086). */
class RestaurantRewardsIT extends RestaurantItSupport {

    @Autowired RewardsService rewards;
    @Autowired GiftVoucherService vouchers;

    @Test
    void aBillTakesAVoucherAndTheNamedCustomersPoints_butATipTakesNeither() {
        setRootCtx();
        var named = customerService.create(new CreateCustomerRequest(company.getId(),
                PartyType.INDIVIDUAL, "Regular Guest", null, null, null, null, null, null, null,
                null, null, null, null, null, CustomerKind.CREDIT_ACCOUNT, null, null, null));
        rewards.saveSettings(company.getUid(), new RewardsSettingsDto(company.getUid(), true,
                new BigDecimal("1000"), BigDecimal.TEN, 1, 12, true, 12, false));
        rewards.adjust(named.uid(), new AdjustPointsRequest(500, "opening points"));
        stock(tacos);
        setCashierCtx();
        SoldVoucherDto gift = vouchers.sell("gift-1", new SellVoucherRequest(
                sessionUid, new BigDecimal("6000"), TenderType.CASH, null, null));
        RestaurantOrderDto order = openWith(tacos);
        RestaurantBillDto bill = orders.bill(order.uid(),
                new BillRestaurantOrderRequest(named.id(), "TZS"));
        assertThat(bill.grossTotal()).isEqualByComparingTo("14160");
        List<PosSaleRequest.PosTender> tenders = List.of(
                new PosSaleRequest.PosTender(TenderType.VOUCHER, new BigDecimal("6000"),
                        null, null, null, null, null, null, gift.code()),
                new PosSaleRequest.PosTender(TenderType.POINTS, new BigDecimal("1000"),
                        null, null, null, null, null),
                new PosSaleRequest.PosTender(TenderType.CASH, new BigDecimal("7160"),
                        null, null, null, null, null));

        for (TenderType tender : List.of(TenderType.VOUCHER, TenderType.POINTS)) {
            assertThatThrownBy(() -> orders.pay(order.uid(), "tip-" + tender,
                    new PayRestaurantOrderRequest(sessionUid, named.id(), "TZS", tenders, null,
                            bill.grossTotal(), null, null, null, null, null, null, null, null,
                            List.of(new RestaurantTipRequest(
                                    tender, new BigDecimal("500"), null, null)))))
                    .isInstanceOf(RuntimeException.class);
        }
        RestaurantPaymentDto paid = orders.pay(order.uid(), "pay-1", new PayRestaurantOrderRequest(
                sessionUid, named.id(), "TZS", tenders, null, bill.grossTotal(), null, null));
        dispatchAll();

        assertThat(paid.invoice().grossTotalAmount()).isEqualByComparingTo("14160");
        assertThat(paid.invoice().pointsEarned()).isEqualTo(7);
        assertThat(paid.invoice().pointsBalance()).isEqualTo(407);
        assertThat(vouchers.check(gift.code()).balance()).isZero();
        assertThat(journal("SALES", paid.invoice().uid())).contains(
                entry(account("CASH"), money("7160")),
                entry("2440", money("6000")),
                entry("2430", money("1000")));
    }
}
