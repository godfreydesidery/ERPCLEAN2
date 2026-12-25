package com.erp.modules.hr.domain.dto;

import java.math.BigDecimal;

/**
 * A payroll liability account over the reconciliation window (G-59): balance before the window,
 * what payroll journals credited in it, every other movement (statutory payments, wage
 * disbursements, manual journals) and the balance at its end. All amounts credit-positive, so a
 * positive closing balance is still owed. {@code opening + payrollPostings + otherMovements =
 * closingBalance}.
 *
 * @param components which payroll liabilities are mapped to this account (e.g. {@code "PAYE"})
 */
public record PayrollLiabilityRollForwardDto(
        String components,
        String label,
        Long accountId,
        String accountCode,
        String accountName,
        BigDecimal openingBalance,
        BigDecimal payrollPostings,
        BigDecimal otherMovements,
        BigDecimal closingBalance
) {}
