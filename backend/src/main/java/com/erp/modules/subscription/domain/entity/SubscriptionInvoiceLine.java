package com.erp.modules.subscription.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

    /** A {@code BillableItem} or, on a one-off invoice, a {@code OneOffItem}. */
    @Column(name = "item_code", nullable = false, updatable = false, length = 20)
    private String itemCode;

    @Column(name = "description", nullable = false, updatable = false, length = 200)
    private String description;

    @Column(name = "amount", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    /** Both null on a subscription invoice. */
    @Column(name = "quantity", updatable = false, precision = 12, scale = 2)
    private BigDecimal quantity;

    @Column(name = "unit_price", updatable = false, precision = 19, scale = 2)
    private BigDecimal unitPrice;

    protected SubscriptionInvoiceLine() {
        // JPA
    }

    SubscriptionInvoiceLine(SubscriptionInvoice invoice, int lineNo,
                            SubscriptionInvoice.Charge charge, BigDecimal amount) {
        this.invoice = invoice;
        this.lineNo = lineNo;
        this.itemCode = charge.itemCode();
        this.description = charge.description();
        this.quantity = charge.quantity();
        this.unitPrice = charge.unitPrice();
        this.amount = amount;
    }
}
