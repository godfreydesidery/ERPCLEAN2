package com.erp.modules.cashbank.domain.dto;

import com.erp.modules.cashbank.domain.enums.ExpenseKind;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One expense already recorded.
 *
 * @param kind null when it was recorded on another expense account, from the Cash / Bank Entry screen
 * @param what the kind's label, or the name of that account
 */
public record ExpenseDto(
        String uid,
        String txnNumber,
        ExpenseKind kind,
        String what,
        BigDecimal amount,
        String currency,
        LocalDate paidOn,
        String cashBankAccountUid,
        String paidFrom,
        String note
) {}
