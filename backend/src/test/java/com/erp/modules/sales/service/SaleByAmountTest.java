package com.erp.modules.sales.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.junit.jupiter.api.Test;

/** #487: money asked for → quantity, and the total the customer is then charged. */
class SaleByAmountTest {

    private static final BigDecimal VAT = new BigDecimal("0.18");

    private static BigDecimal qty(String amount, String price, boolean inclusive) {
        return SaleByAmount.quantityFor("Sugar", new BigDecimal(amount), new BigDecimal(price),
                inclusive, VAT);
    }

    @Test
    void sugarFor500At3000PerKg() {
        assertThat(qty("500", "3000", true)).isEqualByComparingTo("0.166667");
    }

    @Test
    void vatInclusivePrice_totalIsAlwaysExactlyTheAmount() {
        for (String price : new String[] {"1", "7", "333", "2999", "3000", "17850", "950000"}) {
            for (int amount = 50; amount <= 20_000; amount += 50) {
                BigDecimal total = qty(String.valueOf(amount), price, true)
                        .multiply(new BigDecimal(price)).setScale(0, RoundingMode.HALF_UP);
                assertThat(total).as("%s at %s", amount, price)
                        .isEqualByComparingTo(String.valueOf(amount));
            }
        }
    }

    @Test
    void vatExclusivePrice_totalIsWithinOneShilling() {
        for (int amount = 50; amount <= 20_000; amount += 50) {
            BigDecimal net = qty(String.valueOf(amount), "2542", false)
                    .multiply(new BigDecimal("2542")).setScale(0, RoundingMode.HALF_UP);
            BigDecimal gross = net.add(net.multiply(VAT).setScale(0, RoundingMode.HALF_UP));
            assertThat(gross.subtract(BigDecimal.valueOf(amount)).abs())
                    .as("amount %s", amount).isLessThanOrEqualTo(BigDecimal.ONE);
        }
    }

    @Test
    void refusesZeroAmountMissingPriceAndNothingSold() {
        assertThatThrownBy(() -> qty("0", "3000", true)).hasMessageContaining("greater than zero");
        assertThatThrownBy(() -> qty("-5", "3000", true)).hasMessageContaining("greater than zero");
        assertThatThrownBy(() -> qty("500", "0", true)).hasMessageContaining("no selling price");
        assertThatThrownBy(() -> qty("1", "9000000", true)).hasMessageContaining("too small");
    }
}
