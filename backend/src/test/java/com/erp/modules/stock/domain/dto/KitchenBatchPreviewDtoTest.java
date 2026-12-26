package com.erp.modules.stock.domain.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class KitchenBatchPreviewDtoTest {

    /** {@code short} is a Java keyword, so the component has another name than the field sent. */
    @Test
    void theMissingQuantityIsSentAsShort() {
        JsonNode line = new ObjectMapper().valueToTree(new KitchenBatchPreviewDto.Line("U", "Tomato",
                "KG", new BigDecimal("12.5"), BigDecimal.TEN, new BigDecimal("2.5")));

        assertThat(line.get("short").decimalValue()).isEqualByComparingTo("2.5");
        assertThat(line.has("shortBy")).isFalse();
    }
}
