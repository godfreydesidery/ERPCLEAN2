package com.erp.modules.hr.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * G-39: a leaver's final pay — suggested lines HR confirms, the loan balance the final payroll
 * will offset, and the state of that payroll.
 *
 * @param finalPeriod         the payroll month that pays the leaver ("2026-06")
 * @param finalRunNumber      that month's payroll run, if one exists
 * @param finalRunStatus      its status, if one exists
 * @param canConfirm          false once that run is posted or paid (lines can no longer be added)
 * @param outstandingLoanTotal active loan balances the final payroll deducts, up to net pay
 * @param notes               plain-language points for HR (loan offset, tax treatment, limits)
 */
public record FinalPayDto(
        String employeeUid,
        String employeeNumber,
        String employeeName,
        LocalDate hireDate,
        LocalDate terminationDate,
        String terminationReason,
        BigDecimal monthlyBasic,
        String currency,
        int completedYears,
        boolean noticeServed,
        boolean resigned,
        boolean misconduct,
        String finalPeriod,
        String finalRunNumber,
        String finalRunStatus,
        boolean canConfirm,
        BigDecimal outstandingLoanTotal,
        List<FinalPayLineDto> lines,
        List<String> notes
) {}
