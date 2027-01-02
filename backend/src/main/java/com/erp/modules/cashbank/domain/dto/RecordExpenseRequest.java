package com.erp.modules.cashbank.domain.dto;

import com.erp.modules.cashbank.domain.enums.ExpenseKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * An expense in plain words (ADR-0093): the server picks the ledger account from {@code kind}.
 *
 * @param vatAmount input VAT included in {@code amount}; null or zero for none
 */
public record RecordExpenseRequest(
        @NotBlank String companyUid,
        @NotNull ExpenseKind kind,
        @NotNull @Positive BigDecimal amount,
        @NotNull LocalDate paidOn,
        @NotBlank String cashBankAccountUid,
        @Size(max = 200) String note,
        @PositiveOrZero BigDecimal vatAmount
) {}
