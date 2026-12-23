package com.erp.modules.hr.service;

import com.erp.modules.hr.domain.entity.EmployeeRecurringItem;
import com.erp.modules.hr.domain.enums.FinalPayKind;
import java.util.Optional;

/**
 * G-39: a confirmed final-pay line is an employee recurring item whose note starts with
 * {@link #PREFIX} followed by its {@link FinalPayKind}. The payroll never pro-rates such a line
 * and leaves it out of the unpaid-leave reduction — it is a one-off amount, not monthly pay.
 */
final class FinalPayNotes {

    static final String PREFIX = "Final pay: ";

    private FinalPayNotes() {
    }

    static String noteFor(FinalPayKind kind) {
        return PREFIX + kind.name() + " (confirmed by HR)";
    }

    static boolean isFinalPay(EmployeeRecurringItem item) {
        return item != null && item.getNote() != null && item.getNote().startsWith(PREFIX);
    }

    static Optional<FinalPayKind> kindOf(EmployeeRecurringItem item) {
        if (!isFinalPay(item)) {
            return Optional.empty();
        }
        String rest = item.getNote().substring(PREFIX.length());
        int end = rest.indexOf(' ');
        String token = end < 0 ? rest : rest.substring(0, end);
        try {
            return Optional.of(FinalPayKind.valueOf(token));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
