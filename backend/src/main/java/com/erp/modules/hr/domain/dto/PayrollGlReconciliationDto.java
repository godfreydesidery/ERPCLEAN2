package com.erp.modules.hr.domain.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Payroll-to-GL reconciliation over a pay-date window (G-59, INT-G18): every POSTED, PAID or
 * REVERSED payroll run whose pay date falls in the window, tied out account by account to the
 * PAYROLL journals that carry it, plus a roll-forward of each payroll liability account.
 *
 * @param runsWithDifferences runs with at least one line that does not tie
 * @param pendingRunCount     runs in the window not posted yet (draft, calculated or approved) —
 *                            nothing is expected in the GL for them, so they are not listed
 * @param currency            the company base currency every amount is in
 */
public record PayrollGlReconciliationDto(
        Long companyId,
        LocalDate fromDate,
        LocalDate toDate,
        String currency,
        List<PayrollGlReconRunDto> runs,
        int runsWithDifferences,
        int pendingRunCount,
        List<PayrollLiabilityRollForwardDto> liabilities,
        String generatedAt
) {
    public PayrollGlReconciliationDto {
        runs = runs == null ? List.of() : List.copyOf(runs);
        liabilities = liabilities == null ? List.of() : List.copyOf(liabilities);
    }
}
