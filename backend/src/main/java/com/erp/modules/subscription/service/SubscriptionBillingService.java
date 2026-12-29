package com.erp.modules.subscription.service;

import com.erp.modules.subscription.domain.dto.BillingEmailRequest;
import com.erp.modules.subscription.domain.dto.CreateUpgradeRequest;
import com.erp.modules.subscription.domain.dto.DueTenantDto;
import com.erp.modules.subscription.domain.dto.HandleUpgradeRequest;
import com.erp.modules.subscription.domain.dto.IssueInvoiceRequest;
import com.erp.modules.subscription.domain.dto.IssueOneOffInvoiceRequest;
import com.erp.modules.subscription.domain.dto.IssueSmsInvoiceRequest;
import com.erp.modules.subscription.domain.dto.MySubscriptionDto;
import com.erp.modules.subscription.domain.dto.SavePricesRequest;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoicePrintDto;
import com.erp.modules.subscription.domain.dto.SubscriptionOverviewDto;
import com.erp.modules.subscription.domain.dto.SubscriptionPriceDto;
import com.erp.modules.subscription.domain.dto.UpgradeRequestDto;
import com.erp.modules.subscription.domain.dto.VoidInvoiceRequest;
import java.time.LocalDate;
import java.util.List;

/**
 * Subscription billing (ADR-0075): the price list, invoices, reminders, the operator's due list and
 * overview, upgrade requests, and the tenant's own subscription page. The ladder itself stays in
 * {@link SubscriptionGate} - computed from dates; an invoice only moves paid-until when it is paid.
 */
public interface SubscriptionBillingService {

    // ---- platform operator ----

    List<SubscriptionPriceDto> prices();

    List<SubscriptionPriceDto> savePrices(SavePricesRequest request);

    /** Issue the tenant's next invoice now; refused while another is open. */
    SubscriptionInvoiceDto issueInvoice(String organisationUid, IssueInvoiceRequest request);

    SubscriptionInvoiceDto voidInvoice(String invoiceUid, VoidInvoiceRequest request);

    SubscriptionInvoiceDto invoice(String invoiceUid);

    /** The invoice as it prints now, with the current payment details while it is unpaid. */
    SubscriptionInvoicePrintDto invoicePrint(String invoiceUid);

    /** Email the invoice again. */
    void emailInvoice(String invoiceUid);

    /** Email the confirmation of this tenant's payment again. */
    void emailPayment(String organisationUid, String paymentUid);

    /** Where this tenant's invoices go; blank = its administrators. */
    void setBillingEmail(String organisationUid, BillingEmailRequest request);

    /** An invoice with the operator's own lines, such as setup, training or devices. */
    SubscriptionInvoiceDto issueOneOffInvoice(String organisationUid,
                                              IssueOneOffInvoiceRequest request);

    /** Sell one SMS bundle; its messages are added when the invoice is paid in full. */
    SubscriptionInvoiceDto issueSmsInvoice(String organisationUid, IssueSmsInvoiceRequest request);

    /** Every tenant's unpaid one-off and SMS invoices, longest overdue first. */
    List<SubscriptionInvoiceDto> unpaidOneOffInvoices();

    /** Tenants due within {@code days}, or already in grace, read-only or suspended. */
    List<DueTenantDto> dueList(int days);

    SubscriptionOverviewDto overview();

    List<UpgradeRequestDto> upgradeRequests(boolean openOnly);

    UpgradeRequestDto handleUpgradeRequest(String uid, HandleUpgradeRequest request);

    /**
     * The nightly run, for every tenant with a plan: issue invoices that are due to go out, and
     * publish the reminder that applies today. One tenant's failure never stops the others. Returns
     * a line per thing it did, for the log.
     */
    List<String> runLifecycle(LocalDate today);

    // ---- the tenant's own administrators ----

    MySubscriptionDto mySubscription();

    SubscriptionInvoiceDto myInvoice(String invoiceUid);

    SubscriptionInvoicePrintDto myInvoicePrint(String invoiceUid);

    void setMyBillingEmail(BillingEmailRequest request);

    void requestUpgrade(CreateUpgradeRequest request);
}
