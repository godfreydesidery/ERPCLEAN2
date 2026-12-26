package com.erp.modules.cashbank.domain.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Cash taken to the bank (ADR-0084 A-10). {@code sessionUids} are the closed shifts it covers. */
public record RecordBankDepositRequest(
        @NotNull LocalDate depositDate,
        @NotBlank @Size(max = 60) String slipNumber,
        @NotBlank String fromAccountUid,
        @NotBlank String bankAccountUid,
        @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal amount,
        @Size(max = 255) String note,
        List<String> sessionUids
) {}
