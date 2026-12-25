package com.erp.modules.hr.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Everything the printed payslip shows (P-06), assembled in the HR module so the documents module
 * renders it without reading HR tables or re-deriving a figure (BR-DOC-02 / BR-DOC-09).
 *
 * <p>Every amount is copied from what the payroll run stored: the itemised earnings and voluntary /
 * loan deductions from {@code payroll_line_items}, the statutory deductions and employer
 * contributions from the {@code payroll_lines} row, the totals and year-to-date figures from the
 * {@code payslips} row. Zero statutory amounts are left out, so a non-HESLB employee's slip has no
 * "HESLB 0.00" line.
 *
 * @param runStatus the payroll run's status name; a REVERSED run's payslip is stamped as such
 */
public record PayslipPrintDto(
        Long companyId,
        String uid,
        String payslipNumber,
        LocalDate payDate,
        Short periodYear,
        Short periodMonth,
        String runNumber,
        String runStatus,
        String employeeName,
        String employeeNumber,
        String departmentName,
        String currency,
        String payeeMethod,
        String payeeBankName,
        List<Item> earnings,
        BigDecimal grossAmount,
        List<Item> deductions,
        BigDecimal deductionAmount,
        BigDecimal netAmount,
        List<Item> employerContributions,
        BigDecimal employerCostAmount,
        BigDecimal ytdGross,
        BigDecimal ytdPaye,
        BigDecimal ytdNssfEmployee,
        BigDecimal ytdNet
) {

    /** One labelled amount on the slip. */
    public record Item(String label, BigDecimal amount) {}
}
