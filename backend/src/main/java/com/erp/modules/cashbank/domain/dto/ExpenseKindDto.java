package com.erp.modules.cashbank.domain.dto;

import com.erp.modules.cashbank.domain.enums.ExpenseKind;

/** One choice of the "what was it for" list. */
public record ExpenseKindDto(ExpenseKind kind, String label) {}
