package com.erp.api;

import com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto;
import com.erp.modules.subscription.domain.dto.VoidInvoiceRequest;
import com.erp.modules.subscription.service.SubscriptionBillingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Subscription invoices, for the platform operator (ADR-0075 D-2). */
@RestController
@RequestMapping("/api/v1/subscription-invoices")
@Tag(name = "Tenant subscriptions")
public class SubscriptionInvoiceController {

    private final SubscriptionBillingService billing;

    public SubscriptionInvoiceController(SubscriptionBillingService billing) {
        this.billing = billing;
    }

    @GetMapping("/uid/{uid}")
    @Operation(summary = "One invoice, with its lines and the seller and buyer as issued")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public SubscriptionInvoiceDto get(@PathVariable String uid) {
        return billing.invoice(uid);
    }

    @PostMapping("/uid/{uid}/void")
    @Operation(summary = "Void an open invoice; its number is never reused")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public SubscriptionInvoiceDto voidInvoice(@PathVariable String uid,
                                              @Valid @RequestBody VoidInvoiceRequest request) {
        return billing.voidInvoice(uid, request);
    }
}
