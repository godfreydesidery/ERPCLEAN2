package com.erp.modules.hr.domain.dto;

import com.erp.modules.hr.domain.enums.FinalPayKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.List;

/**
 * G-39: HR's confirmation of a leaver's final-pay lines. Replaces any lines confirmed before, so
 * an empty list withdraws them all. Each line is paid as a one-off earning under the chosen pay
 * component — whose taxable / pensionable settings decide its PAYE and NSSF treatment.
 */
public record ConfirmFinalPayRequest(
        @NotNull @Valid List<Line> lines,
        /* The answers the suggestions were worked out with - kept in the audit row. */
        boolean noticeServed,
        boolean resigned,
        boolean misconduct
) {
    public record Line(
            @NotNull FinalPayKind kind,
            @NotBlank String payComponentUid,
            @NotNull @Positive BigDecimal amount
    ) {}
}
