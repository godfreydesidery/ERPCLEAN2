package com.erp.modules.iam.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erp.platform.common.api.ConflictException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("brand colour validation (V118)")
class BrandColorsTest {

    @Test
    @DisplayName("null, empty and blank all mean the product default")
    void blankMeansDefault() {
        assertThat(BrandColors.normalise(null)).isNull();
        assertThat(BrandColors.normalise("")).isNull();
        assertThat(BrandColors.normalise("   ")).isNull();
    }

    @Test
    @DisplayName("a valid colour is trimmed and lower-cased")
    void validColourIsNormalised() {
        assertThat(BrandColors.normalise("  #2563EB ")).isEqualTo("#2563eb");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2563eb", "#25e", "#2563eg", "#2563eb00", "blue", "rgb(1,2,3)"})
    @DisplayName("anything but #rrggbb is refused with a user-safe message")
    void malformedIsRefused(String raw) {
        assertThatThrownBy(() -> BrandColors.normalise(raw))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("six hex digits");
    }

    @ParameterizedTest
    // #0e8a5f was the mock-up's "emerald": 4.3:1, just under AA - the rule is doing its job.
    @ValueSource(strings = {"#ffffff", "#facc15", "#60a5fa", "#22c55e", "#0e8a5f"})
    @DisplayName("a colour too light for white button text is refused")
    void tooLightIsRefused(String raw) {
        assertThatThrownBy(() -> BrandColors.normalise(raw))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("too light");
    }

    @ParameterizedTest
    @ValueSource(strings = {"#2563eb", "#047857", "#9b1c3c", "#5b5bd6", "#111318"})
    @DisplayName("typical brand shades pass AA with white")
    void darkEnoughIsAccepted(String raw) {
        assertThat(BrandColors.contrastWithWhite(raw))
                .isGreaterThanOrEqualTo(BrandColors.MIN_CONTRAST_WITH_WHITE);
        assertThat(BrandColors.normalise(raw)).isEqualTo(raw);
    }

    @Test
    @DisplayName("contrast maths matches the WCAG reference points")
    void contrastReferencePoints() {
        assertThat(BrandColors.contrastWithWhite("#000000")).isCloseTo(21.0, org.assertj.core.data.Offset.offset(0.01));
        assertThat(BrandColors.contrastWithWhite("#ffffff")).isCloseTo(1.0, org.assertj.core.data.Offset.offset(0.01));
    }
}
