package com.erp.api;

import com.erp.modules.documents.service.SubscriptionInvoicePdf;
import com.erp.modules.notifications.domain.dto.SmsCreditDto;
import com.erp.modules.notifications.service.SmsCreditService;
import com.erp.modules.subscription.domain.dto.BillingEmailRequest;
import com.erp.modules.subscription.domain.dto.CreateUpgradeRequest;
import com.erp.modules.subscription.domain.dto.MySubscriptionDto;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoicePrintDto;
import com.erp.modules.subscription.service.SubscriptionBillingService;
import com.erp.modules.reporting.export.ExportResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
 * A tenant's own subscription, for its administrators (ADR-0075 D-3, D-6): plan, usage, invoices,
 * payments, and "Request upgrade". Always the caller's own organisation - nothing in the request
 * names a tenant.
 */
@RestController
@RequestMapping("/api/v1/my-subscription")
@Tag(name = "Tenant subscriptions")
public class MySubscriptionController {

    private final SubscriptionBillingService billing;
    private final SubscriptionInvoicePdf pdf;
    private final SmsCreditService smsCredit;

    public MySubscriptionController(SubscriptionBillingService billing,
                                    SubscriptionInvoicePdf pdf, SmsCreditService smsCredit) {
        this.billing = billing;
        this.pdf = pdf;
        this.smsCredit = smsCredit;
    }

    @GetMapping("/sms-credit")
    @Operation(summary = "Your prepaid SMS messages left")
    @PreAuthorize("@perm.has('COMPANY.MANAGE')")
    public SmsCreditDto smsCredit() {
        return smsCredit.mine();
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

    @GetMapping("/invoices/uid/{uid}/pdf")
    @Operation(summary = "One of your subscription invoices as a PDF")
    @PreAuthorize("@perm.has('COMPANY.MANAGE')")
    public ResponseEntity<byte[]> pdf(@PathVariable String uid) {
        SubscriptionInvoicePrintDto print = billing.myInvoicePrint(uid);
        return ExportLetterhead.download(new ExportResult(pdf.render(print), "application/pdf",
                print.invoice().invoiceNo() + ".pdf"));
    }

    @PutMapping("/billing-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Where your invoices are emailed; blank = your administrators")
    @PreAuthorize("@perm.has('COMPANY.MANAGE')")
    public void billingEmail(@Valid @RequestBody BillingEmailRequest request) {
        billing.setMyBillingEmail(request);
    }

    @PostMapping("/upgrade-requests")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Ask your provider for a bigger plan or a module")
    @PreAuthorize("@perm.has('COMPANY.MANAGE')")
    public void requestUpgrade(@Valid @RequestBody CreateUpgradeRequest request) {
        billing.requestUpgrade(request);
    }
}
