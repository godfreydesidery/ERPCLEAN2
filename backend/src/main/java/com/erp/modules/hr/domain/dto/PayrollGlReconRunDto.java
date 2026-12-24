package com.erp.modules.hr.domain.dto;

import com.erp.modules.hr.domain.enums.PayrollRunStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * One payroll run's tie-out to the GL (G-59): its totals from the payroll lines, and per account
 * what should have been posted against what was.
 *
 * <p>A REVERSED run should net to nothing in the GL (its posting and the reversal cancel), so its
 * payroll amounts are all zero and any GL residue is the difference.
 *
 * @param journalCount    PAYROLL journals carrying this run (1 when posted; 2 once reversed)
 * @param totalDifference Σ |difference| over the lines — zero only when every line ties
 * @param note            user-safe sentence on anything an auditor should read first (no journal,
 *                        reversed run); null when there is nothing to say
 */
public record PayrollGlReconRunDto(
        String runUid,
        String runNumber,
        int periodYear,
        int periodMonth,
        LocalDate payDate,
        PayrollRunStatus status,
        int employeeCount,
        BigDecimal grossTotal,
        BigDecimal payeTotal,
        BigDecimal nssfEmployeeTotal,
        BigDecimal nssfEmployerTotal,
        BigDecimal wcfTotal,
        BigDecimal sdlTotal,
        BigDecimal heslbTotal,
        BigDecimal deductionTotal,
        BigDecimal netTotal,
        String glEntryUid,
        int journalCount,
        List<PayrollGlReconLineDto> lines,
        BigDecimal totalDifference,
        boolean reconciled,
        String note
) {
    public PayrollGlReconRunDto {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }
}
