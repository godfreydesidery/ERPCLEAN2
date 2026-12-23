package com.erp.api;

import com.erp.modules.hr.domain.dto.PayrollGlReconciliationDto;
import com.erp.modules.hr.service.PayrollGlReconciliationQuery;
import com.erp.platform.security.RequestContext;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Payroll-to-GL reconciliation over a pay-date range (G-59): each posted, paid or reversed payroll
 * run tied out account by account to its PAYROLL journals, plus a roll-forward of the payroll
 * liability accounts. Read-only.
 *
 * <p>Gated {@code HR.PAYROLL.VIEW} (the run figures, as on the payroll-run screens) AND
 * {@code GL.VIEW} (the ledger balances). Company from the request context, never a parameter —
 * like the payroll statutory report beside it.
 */
@RestController
@RequestMapping("/api/v1/reports/payroll-gl-reconciliation")
public class PayrollGlReconciliationController {

    private final PayrollGlReconciliationQuery query;

    public PayrollGlReconciliationController(PayrollGlReconciliationQuery query) {
        this.query = query;
    }

    @GetMapping
    @PreAuthorize("@perm.has('HR.PAYROLL.VIEW') and @perm.has('GL.VIEW')")
    public PayrollGlReconciliationDto reconcile(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate toDate) {
        return query.reconcile(RequestContext.get().companyId(), fromDate, toDate);
    }
}
