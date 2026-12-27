package com.erp.modules.products.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class VariantCellsTest {

    @Test
    void readsNamesAndValuesInTheOrderWritten() {
        VariantCells cells = VariantCells.parse(" Phone X ", " Colour = Black ;Storage=128GB; ");

        assertThat(cells.group()).isEqualTo("Phone X");
        assertThat(cells.values().keySet()).containsExactly("Colour", "Storage");
        assertThat(cells.values().values()).containsExactly("Black", "128GB");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Black", "Colour=", "=Black", ";;", "Colour=Black, Storage=128GB"})
    void malformedTextSaysHowToWriteIt(String text) {
        assertThatThrownBy(() -> VariantCells.parse("Phone X", text))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Colour=Black; Storage=128GB");
    }

    @Test
    void oneCellWithoutTheOtherIsRefused() {
        assertThatThrownBy(() -> VariantCells.parse("Phone X", ""))
                .hasMessageContaining("or leave both blank");
        assertThatThrownBy(() -> VariantCells.parse("", "Colour=Black"))
                .hasMessageContaining("or leave both blank");
    }

    @Test
    void limitsMatchTheScreens() {
        assertThatThrownBy(() -> VariantCells.parse("x".repeat(161), "Colour=Black"))
                .hasMessageContaining("too long");
        assertThatThrownBy(() -> VariantCells.parse("Phone X", "Colour=" + "x".repeat(41)))
                .hasMessageContaining("longer than 40");
        assertThatThrownBy(() -> VariantCells.parse("Phone X", "Colour=Black; colour=Blue"))
                .hasMessageContaining("more than once");
        assertThatThrownBy(() -> VariantCells.parse("Phone X", "A=1;B=2;C=3;D=4;E=5"))
                .hasMessageContaining("at most");
    }
}
