package com.erp.platform.common.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** One spelling per IMEI / serial number, and one number per base unit (ADR-0078). */
class SerialNumbersTest {

    @Test
    void clean_trimsUpperCasesAndDropsBlanks() {
        assertThat(SerialNumbers.clean(Arrays.asList(" ab1 ", null, "", "CD2")))
                .containsExactly("AB1", "CD2");
        assertThat(SerialNumbers.clean(null)).isEmpty();
    }

    @Test
    void clean_refusesTheSameNumberInAnotherSpelling_andOneTooLong() {
        assertThatThrownBy(() -> SerialNumbers.clean(List.of("ab1", "AB1 ")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("AB1");
        assertThatThrownBy(() -> SerialNumbers.clean(List.of("9".repeat(81))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("80");
    }

    @Test
    void requireOnePerUnit_wantsAWholeQuantityAndExactlyThatMany() {
        assertThatCode(() -> SerialNumbers.requireOnePerUnit("Phone", new BigDecimal("2.0000"),
                List.of("A", "B"))).doesNotThrowAnyException();
        assertThatThrownBy(() -> SerialNumbers.requireOnePerUnit("Phone", new BigDecimal("2"),
                List.of("A"))).hasMessageContaining("2 needed, 1 entered");
        assertThatThrownBy(() -> SerialNumbers.requireOnePerUnit("Phone", new BigDecimal("1.5"),
                List.of("A"))).hasMessageContaining("whole number");
    }
}
