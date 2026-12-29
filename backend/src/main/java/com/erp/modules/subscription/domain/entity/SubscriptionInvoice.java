package com.erp.modules.subscription.domain.entity;

import com.erp.modules.subscription.domain.enums.BillableItem;
import com.erp.modules.subscription.domain.enums.BillingCycle;
import com.erp.modules.subscription.domain.enums.InvoiceKind;
import com.erp.modules.subscription.domain.enums.InvoiceStatus;
import com.erp.modules.subscription.domain.enums.OneOffItem;
import com.erp.modules.subscription.domain.enums.PlanCode;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.Getter;

/**
 * A subscription invoice (ADR-0075 D-2). Amounts, seller and buyer are fixed at issue: a later price
 * change or company edit never alters an issued tax document. OPEN until paid (its period end then
 * becomes the subscription's paid-until) or voided; at most one OPEN subscription invoice per tenant.
 * A one-off invoice (ADR-0089) has no plan or period and is paid when its payments reach the total.
 */
@Getter
@Entity
@Table(name = "subscription_invoices")
public class SubscriptionInvoice extends UidEntity {

    @Column(name = "invoice_no", nullable = false, updatable = false, length = 20)
    private String invoiceNo;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private Long organisationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, updatable = false, length = 20)
    private InvoiceKind kind = InvoiceKind.SUBSCRIPTION;

    /** The messages it buys; set on an SMS invoice only (ADR-0090). */
    @Column(name = "sms_messages", updatable = false)
    private Integer smsMessages;

    @Enumerated(EnumType.STRING)
    @Column(name = "plan_code", updatable = false, length = 20)
    private PlanCode planCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "billing_cycle", updatable = false, length = 20)
    private BillingCycle billingCycle;

    @Column(name = "period_start", updatable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", updatable = false)
    private LocalDate periodEnd;

    @Column(name = "issued_on", nullable = false, updatable = false)
    private LocalDate issuedOn;

    @Column(name = "due_on", nullable = false, updatable = false)
    private LocalDate dueOn;

    @Column(name = "currency_code", nullable = false, updatable = false, length = 3)
    private String currencyCode;

    @Column(name = "subtotal", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "vat_rate", nullable = false, updatable = false, precision = 5, scale = 2)
    private BigDecimal vatRate;

    @Column(name = "vat_amount", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal vatAmount;

    @Column(name = "total", nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal total;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private InvoiceStatus status = InvoiceStatus.OPEN;

    @Column(name = "paid_on")
    private LocalDate paidOn;

    @Column(name = "void_reason", length = 300)
    private String voidReason;

    @Column(name = "voided_at")
    private Instant voidedAt;

    @Column(name = "voided_by")
    private Long voidedBy;

    @Column(name = "seller_name", updatable = false, length = 200)
    private String sellerName;

    @Column(name = "seller_tin", updatable = false, length = 60)
    private String sellerTin;

    @Column(name = "seller_vrn", updatable = false, length = 40)
    private String sellerVrn;

    @Column(name = "buyer_name", updatable = false, length = 200)
    private String buyerName;

    @Column(name = "buyer_tin", updatable = false, length = 60)
    private String buyerTin;

    @Column(name = "buyer_vrn", updatable = false, length = 40)
    private String buyerVrn;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo ASC")
    private List<SubscriptionInvoiceLine> lines = new ArrayList<>();

    /** Who the invoice is from and to, copied at issue. */
    public record Party(String name, String tin, String vrn) {
    }

    /** One charge before VAT. Quantity and unit price are set on a one-off invoice only. */
    public record Charge(String itemCode, String description, BigDecimal quantity,
                         BigDecimal unitPrice, BigDecimal amount) {

        public Charge(BillableItem item, String description, BigDecimal amount) {
            this(item.name(), description, null, null, amount);
        }

        public static Charge of(OneOffItem item, String description, BigDecimal quantity,
                                BigDecimal unitPrice) {
            return new Charge(item.name(), description, quantity, unitPrice,
                    quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP));
        }
    }

    protected SubscriptionInvoice() {
        // JPA
    }

    /**
     * Issue an invoice for {@code periodStart..periodEnd}. VAT is {@code vatRate} percent on top of
     * the charges (prices exclude VAT, owner ruling 2026-12-10), rounded half-up to cents.
     */
    public static SubscriptionInvoice issue(String invoiceNo, Long organisationId, PlanCode plan,
                                            BillingCycle cycle, LocalDate periodStart,
                                            LocalDate periodEnd, LocalDate issuedOn,
                                            LocalDate dueOn, String currencyCode,
                                            List<Charge> charges, BigDecimal vatRate,
                                            Party seller, Party buyer, Long actorId) {
        if (periodEnd.isBefore(periodStart)) {
            throw new IllegalArgumentException("The period cannot end before it starts.");
        }
        SubscriptionInvoice inv = charged(invoiceNo, organisationId, issuedOn, dueOn, currencyCode,
                charges, vatRate, seller, buyer, actorId);
        inv.planCode = plan;
        inv.billingCycle = cycle;
        inv.periodStart = periodStart;
        inv.periodEnd = periodEnd;
        return inv;
    }

    /** An invoice with the operator's own lines (ADR-0089). */
    public static SubscriptionInvoice oneOff(String invoiceNo, Long organisationId,
                                             LocalDate issuedOn, LocalDate dueOn,
                                             String currencyCode, List<Charge> charges,
                                             BigDecimal vatRate, Party seller, Party buyer,
                                             Long actorId) {
        SubscriptionInvoice inv = charged(invoiceNo, organisationId, issuedOn, dueOn, currencyCode,
                charges, vatRate, seller, buyer, actorId);
        inv.kind = InvoiceKind.ONE_OFF;
        return inv;
    }

    /** Makes a new one-off invoice buy {@code messages} prepaid SMS (ADR-0090). */
    public SubscriptionInvoice forSms(int messages) {
        if (getId() != null || kind != InvoiceKind.ONE_OFF || messages < 1) {
            throw new IllegalStateException("Only a new one-off invoice can be made to buy SMS.");
        }
        this.kind = InvoiceKind.SMS;
        this.smsMessages = messages;
        return this;
    }

    private static SubscriptionInvoice charged(String invoiceNo, Long organisationId,
                                               LocalDate issuedOn, LocalDate dueOn,
                                               String currencyCode, List<Charge> charges,
                                               BigDecimal vatRate, Party seller, Party buyer,
                                               Long actorId) {
        if (charges.isEmpty()) {
            throw new IllegalArgumentException("An invoice needs at least one charge.");
        }
        SubscriptionInvoice inv = new SubscriptionInvoice();
        inv.invoiceNo = invoiceNo;
        inv.organisationId = organisationId;
        inv.issuedOn = issuedOn;
        inv.dueOn = dueOn;
        inv.currencyCode = currencyCode;
        BigDecimal subtotal = BigDecimal.ZERO;
        int lineNo = 1;
        for (Charge c : charges) {
            BigDecimal amount = c.amount().setScale(2, RoundingMode.HALF_UP);
            inv.lines.add(new SubscriptionInvoiceLine(inv, lineNo++, c, amount));
            subtotal = subtotal.add(amount);
        }
        inv.subtotal = subtotal;
        inv.vatRate = vatRate.setScale(2, RoundingMode.HALF_UP);
        inv.vatAmount = subtotal.multiply(inv.vatRate)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        inv.total = subtotal.add(inv.vatAmount);
        if (seller != null) {
            inv.sellerName = seller.name();
            inv.sellerTin = seller.tin();
            inv.sellerVrn = seller.vrn();
        }
        if (buyer != null) {
            inv.buyerName = buyer.name();
            inv.buyerTin = buyer.tin();
            inv.buyerVrn = buyer.vrn();
        }
        inv.createdBy = actorId;
        return inv;
    }

    public List<SubscriptionInvoiceLine> getLines() {
        return Collections.unmodifiableList(lines);
    }

    public boolean isOpen() {
        return status == InvoiceStatus.OPEN;
    }

    public boolean isSubscription() {
        return kind == InvoiceKind.SUBSCRIPTION;
    }

    /** A payment on a paid one-off invoice was cancelled, so there is a balance again. */
    public void reopen(Long actorId) {
        if (isSubscription() || status != InvoiceStatus.PAID) {
            throw new IllegalStateException("Only a paid one-off invoice can be opened again.");
        }
        this.status = InvoiceStatus.OPEN;
        this.paidOn = null;
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }

    /** Settled: its payments reach exactly {@link #total}. */
    public void markPaid(LocalDate paidOn, Long actorId) {
        if (!isOpen()) {
            throw new IllegalStateException("Invoice " + invoiceNo + " is "
                    + status.name().toLowerCase(java.util.Locale.ROOT) + ".");
        }
        this.status = InvoiceStatus.PAID;
        this.paidOn = paidOn;
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }

    /** Cancelled before payment (a plan change, a mistake). An issued number is never reused. */
    public void voidIt(String reason, Long actorId) {
        if (!isOpen()) {
            throw new IllegalStateException("Invoice " + invoiceNo + " is "
                    + status.name().toLowerCase(java.util.Locale.ROOT) + ".");
        }
        this.status = InvoiceStatus.VOID;
        this.voidReason = reason;
        this.voidedAt = Instant.now();
        this.voidedBy = actorId;
        this.updatedAt = this.voidedAt;
        this.updatedBy = actorId;
    }
}
