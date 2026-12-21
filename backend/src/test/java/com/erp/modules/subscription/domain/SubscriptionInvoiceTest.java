package com.erp.modules.subscription.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.modules.subscription.domain.entity.SubscriptionInvoice;
import com.erp.modules.subscription.domain.enums.BillableItem;
import com.erp.modules.subscription.domain.enums.BillingCycle;
import com.erp.modules.subscription.domain.enums.InvoiceStatus;
import com.erp.modules.subscription.domain.enums.PlanCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("SubscriptionInvoice (ADR-0075 D-2)")
class SubscriptionInvoiceTest {

    private static final LocalDate START = LocalDate.of(2027, 1, 1);

    private static SubscriptionInvoice invoice(String... amounts) {
        List<SubscriptionInvoice.Charge> charges = new java.util.ArrayList<>();
        for (String a : amounts) {
            charges.add(new SubscriptionInvoice.Charge(BillableItem.BASIC, "Basic", new BigDecimal(a)));
        }
        return SubscriptionInvoice.issue("SUB-000001", 1L, PlanCode.BASIC, BillingCycle.MONTHLY,
                START, START.plusMonths(1).minusDays(1), START.minusDays(7), START.minusDays(1),
                "TZS", charges, new BigDecimal("18.00"),
                new SubscriptionInvoice.Party("Platform Ltd", "100-200-300", "40-012345-A"),
                new SubscriptionInvoice.Party("Duka Ltd", null, null), 9L);
    }

    @Test
    void vatIsAddedOnTopAndRoundedHalfUp() {
        SubscriptionInvoice i = invoice("50000.00", "20000.00");
        assertThat(i.getSubtotal()).isEqualByComparingTo("70000.00");
        assertThat(i.getVatAmount()).isEqualByComparingTo("12600.00");
        assertThat(i.getTotal()).isEqualByComparingTo("82600.00");
        assertThat(i.getLines()).hasSize(2);
        assertThat(i.getSellerTin()).isEqualTo("100-200-300");

        SubscriptionInvoice odd = invoice("0.03");
        assertThat(odd.getVatAmount()).isEqualByComparingTo("0.01");   // 0.0054 -> 0.01
        assertThat(odd.getTotal()).isEqualByComparingTo(odd.getSubtotal().add(odd.getVatAmount()));
    }

    @Test
    void paidOrVoidedOnlyOnce() {
        SubscriptionInvoice i = invoice("100.00");
        i.markPaid(START, 9L);
        assertThat(i.getStatus()).isEqualTo(InvoiceStatus.PAID);
        assertThatThrownBy(() -> i.voidIt("late", 9L)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> i.markPaid(START, 9L)).isInstanceOf(IllegalStateException.class);
    }
}
