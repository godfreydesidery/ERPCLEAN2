package com.erp.modules.subscription.service;

import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.subscription.domain.dto.SubscriptionInvoiceDto;
import com.erp.modules.subscription.domain.dto.TenantSubscriptionDto;
import com.erp.modules.subscription.domain.entity.SubscriptionInvoice;
import com.erp.modules.subscription.domain.entity.SubscriptionPayment;
import com.erp.modules.subscription.domain.enums.InvoiceStatus;
import com.erp.modules.subscription.repository.OrganisationSubscriptionRepository;
import com.erp.modules.subscription.repository.SubscriptionInvoiceRepository;
import com.erp.modules.subscription.repository.SubscriptionPaymentRepository;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** A tenant's invoices with their balances, and its payments, for both consoles (ADR-0089). */
@Component
class SubscriptionHistory {

    private final SubscriptionInvoiceRepository invoices;
    private final SubscriptionPaymentRepository payments;
    private final OrganisationSubscriptionRepository subscriptions;

    SubscriptionHistory(SubscriptionInvoiceRepository invoices,
                        SubscriptionPaymentRepository payments,
                        OrganisationSubscriptionRepository subscriptions) {
        this.invoices = invoices;
        this.payments = payments;
        this.subscriptions = subscriptions;
    }

    /** Newest first. Voided invoices are the operator's business only. */
    List<SubscriptionInvoiceDto> invoicesOf(Organisation org, boolean operator) {
        List<SubscriptionInvoice> rows = invoices
                .findByOrganisationIdOrderByIssuedOnDescIdDesc(org.getId()).stream()
                .filter(i -> operator || i.getStatus() != InvoiceStatus.VOID)
                .toList();
        Map<Long, BigDecimal> paid = paidOn(rows);
        return rows.stream().map(i -> toDto(i, org, paid)).toList();
    }

    /** Newest first. The tenant sees what it paid, not who recorded it or the operator's notes. */
    List<TenantSubscriptionDto.Payment> paymentsOf(Organisation org, boolean operator) {
        Map<Long, String> numbers = invoices
                .findByOrganisationIdOrderByIssuedOnDescIdDesc(org.getId()).stream()
                .collect(Collectors.toMap(SubscriptionInvoice::getId,
                        SubscriptionInvoice::getInvoiceNo));
        return payments.findByOrganisationIdOrderByPaidOnDescIdDesc(org.getId()).stream()
                .map(p -> new TenantSubscriptionDto.Payment(p.getUid(), p.getAmount(),
                        p.getCurrencyCode(), p.getPaidOn(), p.getPaidUntil(), p.getReference(),
                        operator ? p.getNote() : null, p.getCreatedAt(),
                        operator ? recordedBy(p) : null,
                        p.getInvoiceId() == null ? null : numbers.get(p.getInvoiceId()),
                        p.getCancelledAt(), operator ? p.getCancelReason() : null))
                .toList();
    }

    SubscriptionInvoiceDto toDto(SubscriptionInvoice invoice, Organisation org) {
        return toDto(invoice, org, paidOn(List.of(invoice)));
    }

    /** What has been received for this invoice, without cancelled payments. */
    BigDecimal paidOn(SubscriptionInvoice invoice) {
        return amountPaid(invoice, paidOn(List.of(invoice)));
    }

    Map<Long, BigDecimal> paidOn(Collection<SubscriptionInvoice> of) {
        List<Long> oneOff = of.stream().filter(i -> !i.isSubscription())
                .map(SubscriptionInvoice::getId).toList();
        return oneOff.isEmpty() ? Map.of() : payments.paidOnInvoices(oneOff).stream()
                .collect(Collectors.toMap(SubscriptionPaymentRepository.PaidRow::getInvoiceId,
                        SubscriptionPaymentRepository.PaidRow::getPaid));
    }

    static BigDecimal balance(SubscriptionInvoice i, Map<Long, BigDecimal> paid) {
        return i.isOpen() ? i.getTotal().subtract(amountPaid(i, paid)) : BigDecimal.ZERO;
    }

    /** A subscription invoice is paid in full or not at all. */
    private static BigDecimal amountPaid(SubscriptionInvoice i, Map<Long, BigDecimal> paid) {
        if (i.isSubscription()) {
            return i.getStatus() == InvoiceStatus.PAID ? i.getTotal() : BigDecimal.ZERO;
        }
        return paid.getOrDefault(i.getId(), BigDecimal.ZERO);
    }

    static SubscriptionInvoiceDto toDto(SubscriptionInvoice i, Organisation org,
                                        Map<Long, BigDecimal> paid) {
        return new SubscriptionInvoiceDto(i.getUid(), i.getInvoiceNo(),
                org == null ? null : org.getUid(), org == null ? null : org.getName(),
                i.getPlanCode() == null ? null : i.getPlanCode().name(),
                i.getPlanCode() == null ? null : i.getPlanCode().displayName(),
                i.getBillingCycle() == null ? null : i.getBillingCycle().name(),
                i.getPeriodStart(), i.getPeriodEnd(), i.getIssuedOn(), i.getDueOn(),
                i.getCurrencyCode(), i.getSubtotal(), i.getVatRate(), i.getVatAmount(),
                i.getTotal(), i.getStatus().name(), i.getPaidOn(), i.getVoidReason(),
                new SubscriptionInvoiceDto.Party(i.getSellerName(), i.getSellerTin(),
                        i.getSellerVrn()),
                new SubscriptionInvoiceDto.Party(i.getBuyerName(), i.getBuyerTin(),
                        i.getBuyerVrn()),
                i.getLines().stream().map(l -> new SubscriptionInvoiceDto.Line(l.getLineNo(),
                        l.getItemCode(), l.getDescription(), l.getAmount(), l.getQuantity(),
                        l.getUnitPrice())).toList(),
                i.getKind().name(), amountPaid(i, paid), balance(i, paid),
                i.getSmsMessages());
    }

    private String recordedBy(SubscriptionPayment p) {
        return p.getCreatedBy() == null ? null
                : subscriptions.usernameOf(p.getCreatedBy()).orElse(null);
    }
}
