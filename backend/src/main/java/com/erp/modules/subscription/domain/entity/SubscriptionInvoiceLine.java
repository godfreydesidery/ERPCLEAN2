package com.erp.modules.subscription.domain.entity;

import com.erp.modules.subscription.domain.enums.BillableItem;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;

/** One charge on a subscription invoice (ADR-0075): the plan, an add-on, or a contract price. */
@Getter
@Entity
@Table(name = "subscription_invoice_lines")
public class SubscriptionInvoiceLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private SubscriptionInvoice invoice;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "item_code", nullable = false, updatable = false, length = 20)
    private BillableItem item;

    @Column(name = "description", nullable = false, updatable = false, length = 200)
    private String description;

    @Column(name = "amount", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    protected SubscriptionInvoiceLine() {
        // JPA
    }

    SubscriptionInvoiceLine(SubscriptionInvoice invoice, int lineNo, BillableItem item,
                            String description, BigDecimal amount) {
        this.invoice = invoice;
        this.lineNo = lineNo;
        this.item = item;
        this.description = description;
        this.amount = amount;
    }
}
