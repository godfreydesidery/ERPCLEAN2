package com.erp.api;

import com.erp.modules.documents.service.SubscriptionInvoicePdf;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoicePrintDto;
import com.erp.modules.subscription.domain.dto.VoidInvoiceRequest;
import com.erp.modules.subscription.service.SubscriptionBillingService;
import com.erp.modules.reporting.export.ExportResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Subscription invoices, for the platform operator (ADR-0075 D-2). */
@RestController
@RequestMapping("/api/v1/subscription-invoices")
@Tag(name = "Tenant subscriptions")
public class SubscriptionInvoiceController {

    private final SubscriptionBillingService billing;
    private final SubscriptionInvoicePdf pdf;

    public SubscriptionInvoiceController(SubscriptionBillingService billing,
                                         SubscriptionInvoicePdf pdf) {
        this.billing = billing;
        this.pdf = pdf;
    }

    @GetMapping("/unpaid-one-off")
    @Operation(summary = "Every tenant's unpaid one-off invoices, longest overdue first")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public List<SubscriptionInvoiceDto> unpaidOneOff() {
        return billing.unpaidOneOffInvoices();
    }

    @GetMapping("/uid/{uid}")
    @Operation(summary = "One invoice, with its lines and the seller and buyer as issued")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public SubscriptionInvoiceDto get(@PathVariable String uid) {
        return billing.invoice(uid);
    }

    @GetMapping("/uid/{uid}/pdf")
    @Operation(summary = "The invoice as a PDF, with the current payment details while it is unpaid")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public ResponseEntity<byte[]> pdf(@PathVariable String uid) {
        SubscriptionInvoicePrintDto print = billing.invoicePrint(uid);
        return ExportLetterhead.download(new ExportResult(pdf.render(print), "application/pdf",
                print.invoice().invoiceNo() + ".pdf"));
    }

    @PostMapping("/uid/{uid}/emails")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Email the invoice again; the tenant's email list shows the result")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public void email(@PathVariable String uid) {
        billing.emailInvoice(uid);
    }

    @PostMapping("/uid/{uid}/void")
    @Operation(summary = "Void an open invoice; its number is never reused")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public SubscriptionInvoiceDto voidInvoice(@PathVariable String uid,
                                              @Valid @RequestBody VoidInvoiceRequest request) {
        return billing.voidInvoice(uid, request);
    }
}
