package com.erp.api;

import com.erp.modules.subscription.domain.dto.CreateUpgradeRequest;
import com.erp.modules.subscription.domain.dto.MySubscriptionDto;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto;
import com.erp.modules.subscription.service.SubscriptionBillingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * A tenant's own subscription, for its administrators (ADR-0075 D-3, D-6): plan, usage, invoices,
 * payments, and "Request upgrade". Always the caller's own organisation - nothing in the request
 * names a tenant.
 */
@RestController
@RequestMapping("/api/v1/my-subscription")
@Tag(name = "Tenant subscriptions")
public class MySubscriptionController {

    private final SubscriptionBillingService billing;

    public MySubscriptionController(SubscriptionBillingService billing) {
        this.billing = billing;
    }

    @GetMapping
    @Operation(summary = "Your plan, limits in use, invoices and payments")
    @PreAuthorize("@perm.has('COMPANY.MANAGE')")
    public MySubscriptionDto get() {
        return billing.mySubscription();
    }

    @GetMapping("/invoices/uid/{uid}")
    @Operation(summary = "One of your subscription invoices")
    @PreAuthorize("@perm.has('COMPANY.MANAGE')")
    public SubscriptionInvoiceDto invoice(@PathVariable String uid) {
        return billing.myInvoice(uid);
    }

    @PostMapping("/upgrade-requests")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Ask your provider for a bigger plan or a module")
    @PreAuthorize("@perm.has('COMPANY.MANAGE')")
    public void requestUpgrade(@Valid @RequestBody CreateUpgradeRequest request) {
        billing.requestUpgrade(request);
    }
}
