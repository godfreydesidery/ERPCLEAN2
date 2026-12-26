package com.erp.modules.products.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class InHouseBarcodeTest {

    @Test
    void isAValidEan13BuiltFromTheProductId() {
        assertThat(InHouseBarcode.forProduct(667)).isEqualTo("2900000006676");
        for (long id = 1; id < 5000; id++) {
            String v = InHouseBarcode.forProduct(id);
            int sum = 0;
            for (int i = 0; i < 13; i++) {
                sum += (v.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
            }
            assertThat(sum % 10).as(v).isZero();
        }
    }

    @Test
    void refusesAnIdThatDoesNotFit() {
        assertThatThrownBy(() -> InHouseBarcode.forProduct(10_000_000_000L))
                .isInstanceOf(IllegalStateException.class);
    }
}
