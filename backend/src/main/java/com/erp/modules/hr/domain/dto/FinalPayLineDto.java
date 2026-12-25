package com.erp.modules.hr.domain.dto;

import com.erp.modules.hr.domain.enums.FinalPayKind;
import java.math.BigDecimal;

/**
 * G-39: one suggested final-pay line (notice pay, leave encashment or severance). A suggestion is
 * never paid by itself: HR confirms it (amount may be changed) and only then does it become a
 * one-off earning on the leaver's final payroll.
 *
 * @param applicable    false when the rules say nothing is owed (e.g. notice was served); the
 *                      {@code basis} then says why
 * @param days          days the amount is based on
 * @param dailyRate     rate per day used
 * @param amount        suggested amount (whole shillings)
 * @param basis         plain-language working, e.g. "28 days × 32,877 (1,000,000 × 12 ÷ 365)"
 * @param confirmedAmount       the amount HR confirmed, or null if not confirmed yet
 * @param confirmedPayComponent the pay component it was confirmed under, or null
 */
public record FinalPayLineDto(
        FinalPayKind kind,
        String label,
        boolean applicable,
        BigDecimal days,
        BigDecimal dailyRate,
        BigDecimal amount,
        String basis,
        BigDecimal confirmedAmount,
        String confirmedPayComponent
) {}
