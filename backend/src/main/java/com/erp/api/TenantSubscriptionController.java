package com.erp.api;

import com.erp.modules.notifications.domain.dto.BillingEmailDto;
import com.erp.modules.notifications.service.BillingEmailQuery;
import com.erp.modules.subscription.domain.dto.BillingEmailRequest;
import com.erp.modules.subscription.domain.dto.CancelPaymentRequest;
import com.erp.modules.subscription.domain.dto.IssueOneOffInvoiceRequest;
import com.erp.modules.subscription.domain.dto.IssueSmsInvoiceRequest;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto;
import com.erp.modules.subscription.domain.dto.RecordSubscriptionPaymentRequest;
import com.erp.modules.subscription.domain.dto.TenantSubscriptionDto;
import com.erp.modules.subscription.domain.dto.UpdateTenantSubscriptionRequest;
import com.erp.modules.subscription.service.SubscriptionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * A tenant's subscription, for the platform console (ADR-0069). Platform codes only (D-11): reading
 * needs ORG.CREATE (as the tenant list does), changing it or recording a payment needs ORG.SUSPEND.
 * The service checks for the platform operator again.
 */
@RestController
@RequestMapping("/api/v1/organisations/uid/{uid}/subscription")
@Tag(name = "Tenant subscriptions")
public class TenantSubscriptionController {

    private final SubscriptionService subscriptions;
    private final com.erp.modules.subscription.service.SubscriptionBillingService billing;
    private final BillingEmailQuery emails;

    public TenantSubscriptionController(SubscriptionService subscriptions,
            com.erp.modules.subscription.service.SubscriptionBillingService billing,
            BillingEmailQuery emails) {
        this.subscriptions = subscriptions;
        this.billing = billing;
        this.emails = emails;
    }

    @GetMapping
    @Operation(summary = "A tenant's plan, add-ons, caps in use, ladder dates and payments")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public TenantSubscriptionDto get(@PathVariable String uid) {
        return subscriptions.get(uid);
    }

    @PutMapping
    @Operation(summary = "Assign a plan to a tenant, or change its subscription terms")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public TenantSubscriptionDto update(@PathVariable String uid,
                                        @Valid @RequestBody UpdateTenantSubscriptionRequest request) {
        return subscriptions.update(uid, request);
    }

    @PostMapping("/payments")
    @Operation(summary = "Record a payment; its paid-until date becomes the subscription's")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public TenantSubscriptionDto recordPayment(
            @PathVariable String uid, @Valid @RequestBody RecordSubscriptionPaymentRequest request) {
        return subscriptions.recordPayment(uid, request);
    }

    @PostMapping("/payments/uid/{paymentUid}/cancel")
    @Operation(summary = "Cancel a payment on a one-off invoice; it stays on record")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public TenantSubscriptionDto cancelPayment(@PathVariable String uid,
                                               @PathVariable String paymentUid,
                                               @Valid @RequestBody CancelPaymentRequest request) {
        return subscriptions.cancelPayment(uid, paymentUid, request);
    }

    @PostMapping("/one-off-invoices")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Issue an invoice with your own lines, such as setup, training or devices")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public SubscriptionInvoiceDto issueOneOffInvoice(
            @PathVariable String uid, @Valid @RequestBody IssueOneOffInvoiceRequest request) {
        return billing.issueOneOffInvoice(uid, request);
    }

    @PostMapping("/sms-invoices")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Sell one SMS bundle; the messages are added when it is paid in full")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public SubscriptionInvoiceDto issueSmsInvoice(
            @PathVariable String uid, @Valid @RequestBody IssueSmsInvoiceRequest request) {
        return billing.issueSmsInvoice(uid, request);
    }

    @GetMapping("/emails")
    @Operation(summary = "The tenant's latest invoice and payment emails, and whether they were sent")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public List<BillingEmailDto> emails(@PathVariable String uid) {
        return emails.forOrganisation(uid);
    }

    @PostMapping("/payments/uid/{paymentUid}/emails")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Email the confirmation of a payment again")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public void emailPayment(@PathVariable String uid, @PathVariable String paymentUid) {
        billing.emailPayment(uid, paymentUid);
    }

    @PutMapping("/billing-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Where the tenant's invoices are emailed; blank = its administrators")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public void billingEmail(@PathVariable String uid,
                             @Valid @RequestBody BillingEmailRequest request) {
        billing.setBillingEmail(uid, request);
    }

    @PostMapping("/invoices")
    @Operation(summary = "Issue the tenant's next invoice now (ADR-0075); refused while one is open")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto issueInvoice(
            @PathVariable String uid,
            @Valid @RequestBody(required = false)
            com.erp.modules.subscription.domain.dto.IssueInvoiceRequest request) {
        return billing.issueInvoice(uid, request);
    }
}
