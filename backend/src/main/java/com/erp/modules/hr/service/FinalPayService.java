package com.erp.modules.hr.service;

import com.erp.modules.hr.domain.dto.ConfirmFinalPayRequest;
import com.erp.modules.hr.domain.dto.FinalPayDto;

/**
 * G-39 leavers' final pay. Suggests notice pay, leave encashment and severance (owner ruling
 * 2026-12-23: suggestions only, HR confirms) and, on confirmation, adds them to the leaver's final
 * payroll as one-off earnings. The outstanding-loan offset itself happens in the payroll run.
 */
public interface FinalPayService {

    /**
     * @param noticeServed the employer gave (and the employee worked) the notice period
     * @param resigned     the employee ended the employment (no notice pay, no severance)
     * @param misconduct   fair termination for misconduct (no notice pay, no severance)
     */
    FinalPayDto suggest(String employeeUid, boolean noticeServed, boolean resigned, boolean misconduct);

    /** Replaces the leaver's confirmed final-pay lines; returns the refreshed view. */
    FinalPayDto confirm(String employeeUid, ConfirmFinalPayRequest req);
}
