package com.erp.api;

import com.erp.modules.hr.domain.dto.ConfirmFinalPayRequest;
import com.erp.modules.hr.domain.dto.FinalPayDto;
import com.erp.modules.hr.service.FinalPayService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * G-39: a leaver's final pay. Suggestions (notice pay, leave encashment, severance) are read with
 * the payroll-view code — {@code /payroll-runs/.../lines} already discloses the same salary detail;
 * confirming them adds pay to a payroll, so it needs the payroll-run code. No new permission codes.
 */
@RestController
@RequestMapping("/api/v1/hr/final-pay")
public class HrFinalPayController {

    private final FinalPayService service;

    public HrFinalPayController(FinalPayService service) {
        this.service = service;
    }

    @GetMapping("/employee/{employeeUid}")
    @PreAuthorize("@perm.scoped(#employeeUid,'employee','HR.PAYROLL.VIEW')")
    public FinalPayDto suggest(@PathVariable String employeeUid,
                               @RequestParam(defaultValue = "false") boolean noticeServed,
                               @RequestParam(defaultValue = "false") boolean resigned,
                               @RequestParam(defaultValue = "false") boolean misconduct) {
        return service.suggest(employeeUid, noticeServed, resigned, misconduct);
    }

    @PostMapping("/employee/{employeeUid}/confirm")
    @PreAuthorize("@perm.scoped(#employeeUid,'employee','HR.PAYROLL.RUN')")
    public FinalPayDto confirm(@PathVariable String employeeUid,
                               @Valid @RequestBody ConfirmFinalPayRequest req) {
        return service.confirm(employeeUid, req);
    }
}
