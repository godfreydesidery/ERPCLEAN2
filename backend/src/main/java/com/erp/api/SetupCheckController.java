package com.erp.api;

import com.erp.modules.reporting.domain.dto.SetupCheckItemDto;
import com.erp.modules.reporting.domain.dto.TenantHealthDto;
import com.erp.modules.reporting.service.SetupCheckService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** What is still missing in a company's set-up, and every tenant at a glance (ADR-0094). */
@RestController
@RequestMapping("/api/v1/setup-check")
@Tag(name = "Set-up check")
public class SetupCheckController {

    private final SetupCheckService checks;

    public SetupCheckController(SetupCheckService checks) {
        this.checks = checks;
    }

    @GetMapping
    @Operation(summary = "Open set-up items of a company; only those the caller may put right")
    @PreAuthorize("@perm.hasOrMember('COMPANY.VIEW')")
    public List<SetupCheckItemDto> check(@RequestParam Long companyId) {
        return checks.check(companyId);
    }

    @GetMapping("/tenants")
    @Operation(summary = "Open items, last sale and last sign-in of every tenant (platform operator)")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public List<TenantHealthDto> tenants() {
        return checks.tenants();
    }
}
