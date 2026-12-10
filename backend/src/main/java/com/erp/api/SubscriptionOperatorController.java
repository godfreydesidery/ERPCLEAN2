package com.erp.api;

import com.erp.modules.subscription.domain.dto.DueTenantDto;
import com.erp.modules.subscription.domain.dto.HandleUpgradeRequest;
import com.erp.modules.subscription.domain.dto.SubscriptionOverviewDto;
import com.erp.modules.subscription.domain.dto.UpgradeRequestDto;
import com.erp.modules.subscription.service.SubscriptionBillingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The platform operator's subscription desk: who is due, the totals, upgrade requests (ADR-0075). */
@RestController
@RequestMapping("/api/v1/subscriptions")
@Tag(name = "Tenant subscriptions")
public class SubscriptionOperatorController {

    private final SubscriptionBillingService billing;

    public SubscriptionOperatorController(SubscriptionBillingService billing) {
        this.billing = billing;
    }

    @GetMapping("/due")
    @Operation(summary = "Tenants due within N days, or already in grace, read-only or suspended")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public List<DueTenantDto> due(@RequestParam(defaultValue = "14") int days) {
        return billing.dueList(days);
    }

    @GetMapping("/overview")
    @Operation(summary = "Recurring revenue, outstanding invoices and tenants by stage")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public SubscriptionOverviewDto overview() {
        return billing.overview();
    }

    @GetMapping("/upgrade-requests")
    @Operation(summary = "Upgrade requests from tenant administrators")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public List<UpgradeRequestDto> upgradeRequests(
            @RequestParam(defaultValue = "true") boolean openOnly) {
        return billing.upgradeRequests(openOnly);
    }

    @PutMapping("/upgrade-requests/uid/{uid}")
    @Operation(summary = "Mark an upgrade request done or declined")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public UpgradeRequestDto handle(@PathVariable String uid,
                                    @Valid @RequestBody HandleUpgradeRequest request) {
        return billing.handleUpgradeRequest(uid, request);
    }
}
