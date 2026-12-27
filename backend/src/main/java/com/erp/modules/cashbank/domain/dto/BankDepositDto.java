package com.erp.modules.cashbank.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * A bank deposit (ADR-0084 A-10).
 *
 * @param sessions the shifts it covers; null in a list, which carries only {@code sessionCount}
 */
public record BankDepositDto(
        Long id,
        String uid,
        Long companyId,
        Long branchId,
        String branchName,
        String depositNumber,
        LocalDate depositDate,
        String slipNumber,
        String fromAccountUid,
        String fromAccountName,
        String bankAccountUid,
        String bankAccountName,
        BigDecimal amount,
        String currency,
        String note,
        String transferUid,
        String transferNumber,
        String journalEntryUid,
        Instant createdAt,
        String createdByName,
        int sessionCount,
        List<DepositSessionDto> sessions
) {
    public BankDepositDto withSessions(List<DepositSessionDto> covered) {
        return new BankDepositDto(id, uid, companyId, branchId, branchName, depositNumber,
                depositDate, slipNumber, fromAccountUid, fromAccountName, bankAccountUid,
                bankAccountName, amount, currency, note, transferUid, transferNumber,
                journalEntryUid, createdAt, createdByName, sessionCount, covered);
    }
}
