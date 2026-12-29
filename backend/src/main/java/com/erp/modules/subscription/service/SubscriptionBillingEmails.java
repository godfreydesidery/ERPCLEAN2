package com.erp.modules.subscription.service;

import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.subscription.domain.dto.PaymentMethodDto;
import com.erp.modules.subscription.domain.dto.SubscriptionBillingEmailPayload;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoicePrintDto;
import com.erp.modules.subscription.domain.entity.OrganisationSubscription;
import com.erp.modules.subscription.domain.entity.SubscriptionInvoice;
import com.erp.modules.subscription.domain.entity.SubscriptionPayment;
import com.erp.modules.subscription.domain.enums.InvoiceStatus;
import com.erp.modules.subscription.repository.OrganisationSubscriptionRepository;
import com.erp.platform.events.DomainEventRepository;
import com.erp.platform.events.DomainEventType;
import com.erp.platform.events.OutboxPublisher;
import com.erp.platform.security.PlatformOrganisationRegistry;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Asks for an invoice or payment email (ADR-0089), in the same transaction as the invoice or
 * payment itself. The notifications module sends it and keeps the record of what happened.
 */
@Component
public class SubscriptionBillingEmails {

    private final OrganisationSubscriptionRepository subscriptions;
    private final SubscriptionPaymentMethodService methods;
    private final PlatformOrganisationRegistry platformRegistry;
    private final OutboxPublisher outbox;
    private final SubscriptionHistory history;
    private final DomainEventRepository events;

    public SubscriptionBillingEmails(OrganisationSubscriptionRepository subscriptions,
                                     SubscriptionPaymentMethodService methods,
                                     PlatformOrganisationRegistry platformRegistry,
                                     OutboxPublisher outbox, SubscriptionHistory history,
                                     DomainEventRepository events) {
        this.subscriptions = subscriptions;
        this.methods = methods;
        this.platformRegistry = platformRegistry;
        this.outbox = outbox;
        this.history = history;
        this.events = events;
    }

    /**
     * @param requestedBy the operator who asked to send it again; null = automatic
     * @return false when the tenant has no company to raise the event under
     */
    boolean invoice(SubscriptionInvoice invoice, Organisation org, Long requestedBy) {
        return publish(invoice.getOrganisationId(), invoice.getId(), invoice.getUid(),
                new SubscriptionBillingEmailPayload(SubscriptionBillingEmailPayload.INVOICE,
                        invoice.getOrganisationId(), invoice.getId(), null, requestedBy,
                        billingEmail(invoice.getOrganisationId()), invoice.getSellerName(),
                        print(invoice, org), null, null));
    }

    /**
     * Remind of an unpaid one-off invoice, once per {@code which}.
     *
     * @return false when that reminder was sent before, or there is no company to raise it under
     */
    boolean reminder(SubscriptionInvoice invoice, Organisation org, String which) {
        String key = invoice.getUid() + ":" + which;
        Optional<Long> companyId = subscriptions.primaryCompanyId(invoice.getOrganisationId());
        if (companyId.isEmpty() || events.existsInCompanyWithPayloadValue(companyId.get(),
                DomainEventType.AGG_SUBSCRIPTION, invoice.getId(),
                DomainEventType.SUBSCRIPTION_BILLING_EMAIL, "reminderKey", key)) {
            return false;
        }
        return publish(invoice.getOrganisationId(), invoice.getId(), invoice.getUid(),
                new SubscriptionBillingEmailPayload(SubscriptionBillingEmailPayload.REMINDER,
                        invoice.getOrganisationId(), invoice.getId(), null, null,
                        billingEmail(invoice.getOrganisationId()), invoice.getSellerName(),
                        print(invoice, org), null, key));
    }

    /** @param invoice the invoice it settled, or null */
    boolean payment(SubscriptionPayment payment, SubscriptionInvoice invoice, Organisation org,
                    Long requestedBy) {
        String seller = invoice != null ? invoice.getSellerName() : platformCompanyId()
                .flatMap(subscriptions::partyOfCompany)
                .map(OrganisationSubscriptionRepository.PartyRow::getName).orElse(null);
        return publish(payment.getOrganisationId(), payment.getId(), payment.getUid(),
                new SubscriptionBillingEmailPayload(SubscriptionBillingEmailPayload.PAYMENT,
                        payment.getOrganisationId(), invoice == null ? null : invoice.getId(),
                        payment.getId(), requestedBy, billingEmail(payment.getOrganisationId()),
                        seller, invoice == null ? null : print(invoice, org),
                        new SubscriptionBillingEmailPayload.Payment(payment.getAmount(),
                                payment.getCurrencyCode(), payment.getPaidOn(),
                                payment.getPaidUntil(), payment.getReference()), null));
    }

    /** The invoice as it prints now: with today's payment details while it is unpaid. */
    SubscriptionInvoicePrintDto print(SubscriptionInvoice invoice, Organisation org) {
        List<PaymentMethodDto> howToPay = invoice.getStatus() != InvoiceStatus.OPEN ? List.of()
                : methods.active().stream().filter(m -> m.takes(invoice.getCurrencyCode())).toList();
        return new SubscriptionInvoicePrintDto(history.toDto(invoice, org),
                platformCompanyId().orElse(null), howToPay);
    }

    private boolean publish(Long organisationId, Long aggregateId, String aggregateUid,
                            SubscriptionBillingEmailPayload payload) {
        Optional<Long> companyId = subscriptions.primaryCompanyId(organisationId);
        companyId.ifPresent(company -> outbox.publish(DomainEventType.SUBSCRIPTION_BILLING_EMAIL,
                DomainEventType.AGG_SUBSCRIPTION, aggregateId, aggregateUid, company, null,
                payload));
        return companyId.isPresent();
    }

    private String billingEmail(Long organisationId) {
        return subscriptions.findByOrganisationId(organisationId)
                .map(OrganisationSubscription::getBillingEmail).orElse(null);
    }

    private Optional<Long> platformCompanyId() {
        return platformRegistry.platformOrganisationId().flatMap(subscriptions::primaryCompanyId);
    }
}
