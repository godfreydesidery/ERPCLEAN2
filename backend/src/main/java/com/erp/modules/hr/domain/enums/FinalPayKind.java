package com.erp.modules.hr.domain.enums;

/**
 * G-39: the suggested final-pay lines for a leaver. Not stored in a constrained column — a
 * confirmed line is an ordinary one-off earning (an employee recurring item limited to the final
 * month) whose note names its kind.
 */
public enum FinalPayKind {
    /** Pay in lieu of notice not served (ELRA s.41). */
    NOTICE_PAY,
    /** Untaken annual leave (ELRA s.44(1)(d) with s.31). */
    LEAVE_ENCASHMENT,
    /** Severance pay (ELRA s.42). */
    SEVERANCE
}
