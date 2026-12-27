package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.TenderType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.util.List;

/**
 * Request to close an open POS session — cashier declares counted cash (ADR-0029 D-5), and
 * optionally what was counted per payment type (ADR-0084 A-5; older tills send no {@code counts}).
 */
public record CloseSessionRequest(
        @NotNull BigDecimal countedCashAmount,
        String notes,
        @Valid List<@NotNull Count> counts
) {

    public record Count(
            @NotNull TenderType tenderType,
            @NotNull @PositiveOrZero @Digits(integer = 15, fraction = 4) BigDecimal amount,
            @Valid List<@NotNull Denomination> denominations) {}

    public record Denomination(
            @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal value,
            @NotNull @PositiveOrZero Integer quantity) {}

    public CloseSessionRequest(BigDecimal countedCashAmount, String notes) {
        this(countedCashAmount, notes, null);
    }
}
