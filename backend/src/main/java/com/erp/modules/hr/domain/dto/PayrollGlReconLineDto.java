package com.erp.modules.hr.domain.dto;

import java.math.BigDecimal;

/**
 * One account line of a payroll run's GL tie-out (G-59): what the run's payroll lines say should
 * have been posted to the account, against what the run's PAYROLL journals actually posted there.
 *
 * @param components    what the payroll side of this line is made of, e.g. {@code "PAYE"} or
 *                      {@code "NSSF"}; several when two items are mapped to one account;
 *                      {@code "OTHER"} for an account the journals touched that no payroll figure
 *                      maps to today
 * @param label         plain-English name of the components
 * @param side          {@code DEBIT} (expense) or {@code CREDIT} (liability / recovery): both
 *                      amounts are positive on this side
 * @param accountId     the GL account; null when the payroll item has no account mapped
 * @param payrollAmount the amount the run's lines put on this account
 * @param glAmount      the net amount the run's journals put on this account (posting less any
 *                      reversal), on {@code side}
 * @param difference    {@code payrollAmount − glAmount}; zero when the line ties
 */
public record PayrollGlReconLineDto(
        String components,
        String label,
        String side,
        Long accountId,
        String accountCode,
        String accountName,
        BigDecimal payrollAmount,
        BigDecimal glAmount,
        BigDecimal difference
) {}
