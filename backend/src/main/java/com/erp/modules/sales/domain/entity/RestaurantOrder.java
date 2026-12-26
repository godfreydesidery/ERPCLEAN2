package com.erp.modules.sales.domain.entity;

import com.erp.modules.sales.domain.enums.RestaurantOrderStatus;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/**
 * A restaurant order — the "check" (ADR-0065 D-5). Lives on the server so any device can serve it
 * and a till restart loses nothing. Carries no prices: pricing stays server-authoritative and is
 * resolved at bill time and again at payment, when the order becomes an ordinary POS sale.
 *
 * <p>State transitions are behaviour methods here; the service decides WHEN they are allowed.
 */
@Getter
@Entity
@Table(name = "restaurant_orders")
public class RestaurantOrder extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    /** {@code ORD-####}, per company. */
    @Column(name = "order_number", nullable = false, length = 30, updatable = false)
    private String orderNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_type", nullable = false, length = 20)
    private RestaurantOrderType orderType = RestaurantOrderType.DINE_IN;

    /** Required for DINE_IN ({@code chk_restaurant_order_table_needed}); null for TAKEAWAY. */
    @Column(name = "restaurant_table_id")
    private Long restaurantTableId;

    @Column(name = "guest_count")
    @Setter
    private Short guestCount;

    /** Optional; the till's walk-in customer is used at payment when null. */
    @Column(name = "customer_id")
    @Setter
    private Long customerId;

    /** Who is at the table, as typed: a person or a company. Printed on the bill. */
    @Column(name = "customer_name", length = 120)
    @Setter
    private String customerName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private RestaurantOrderStatus status = RestaurantOrderStatus.OPEN;

    /** The server / waiter who opened the order. */
    @Column(name = "opened_by", nullable = false, updatable = false)
    private Long openedBy;

    @Column(name = "opened_at", nullable = false, updatable = false)
    private Instant openedAt = Instant.now();

    /** The waiter holding the order since the last transfer (ADR-0067); null = {@link #openedBy}. */
    @Column(name = "served_by")
    private Long servedBy;

    @Column(name = "served_since")
    private Instant servedSince;

    @Column(name = "billed_at")
    private Instant billedAt;

    /** The gross total the customer was shown on the last printed bill. */
    @Column(name = "billed_total_amount", precision = 19, scale = 4)
    private BigDecimal billedTotalAmount;

    @Column(name = "bill_print_count", nullable = false)
    private Integer billPrintCount = 0;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "sales_invoice_id")
    private Long salesInvoiceId;

    @Column(name = "sales_invoice_uid", length = 26)
    private String salesInvoiceUid;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private Long cancelledBy;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    /** What the paid bill carried (ADR-0085 A-3); null when it carried none or is not paid. */
    @Column(name = "service_charge_amount", precision = 19, scale = 4)
    private BigDecimal serviceChargeAmount;

    @Column(name = "service_charge_removed_at")
    private Instant serviceChargeRemovedAt;

    @Column(name = "service_charge_removed_by")
    private Long serviceChargeRemovedBy;

    /** The manager who approved it at the till; null when the remover had the authority. */
    @Column(name = "service_charge_authorised_by")
    private Long serviceChargeAuthorisedBy;

    @Column(name = "service_charge_remove_reason", length = 255)
    private String serviceChargeRemoveReason;

    @Column(name = "notes", length = 500)
    @Setter
    private String notes;

    /** Opened on the main till without internet (V141, ADR-0085 D). */
    @Column(name = "opened_offline", nullable = false, updatable = false)
    private boolean openedOffline;

    /** The till's own key for this order; the printed offline number, "|", and a random part. */
    @Column(name = "offline_client_key", length = 64, updatable = false)
    private String offlineClientKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    @Setter
    private Instant updatedAt;

    @Column(name = "updated_by")
    @Setter
    private Long updatedBy;

    protected RestaurantOrder() {}

    public RestaurantOrder(Long companyId, Long branchId, String orderNumber,
                           RestaurantOrderType orderType, Long restaurantTableId, Long openedBy) {
        if (orderType == RestaurantOrderType.DINE_IN && restaurantTableId == null) {
            throw new IllegalArgumentException("Choose a table for a dine-in order.");
        }
        this.companyId         = companyId;
        this.branchId          = branchId;
        this.orderNumber       = orderNumber;
        this.orderType         = orderType;
        this.restaurantTableId = orderType == RestaurantOrderType.DINE_IN ? restaurantTableId : null;
        this.openedBy          = openedBy;
        this.createdBy         = openedBy;
    }

    /** Marks a NEW order as one a till opened without internet, at the till's time. */
    public void recordOffline(String clientKey, Instant at) {
        this.openedOffline    = true;
        this.offlineClientKey = clientKey;
        this.openedAt         = at;
    }

    /** The number the till printed while it had no internet; null for any other order. */
    public String offlineNumber() {
        if (offlineClientKey == null) {
            return null;
        }
        int bar = offlineClientKey.indexOf('|');
        return bar < 0 ? offlineClientKey : offlineClientKey.substring(0, bar);
    }

    /** Moves a dine-in order to another table. A takeaway has no table to move. */
    /** The waiter who holds the order now: the last one it was transferred to, else its opener. */
    public Long currentWaiter() {
        return servedBy != null ? servedBy : openedBy;
    }

    /** Hands the order to another waiter (ADR-0067 D-2). */
    public void transferTo(Long waiterId, Instant at) {
        if (status != RestaurantOrderStatus.OPEN && status != RestaurantOrderStatus.BILLED) {
            throw new IllegalArgumentException("Only an open order can move to another waiter.");
        }
        if (waiterId.equals(currentWaiter())) {
            throw new IllegalArgumentException("That waiter is already serving this order.");
        }
        this.servedBy    = waiterId;
        this.servedSince = at;
    }

    public void moveToTable(Long tableId) {
        if (orderType != RestaurantOrderType.DINE_IN) {
            throw new IllegalArgumentException((orderType == RestaurantOrderType.DELIVERY ? "A delivery" : "A takeaway")
                    + " order is not at a table.");
        }
        this.restaurantTableId = tableId;
    }

    /**
     * Any change to the items reopens a billed order: the printed bill no longer matches it, so
     * it must be printed again before payment.
     */
    public void reopenAfterChange() {
        if (status == RestaurantOrderStatus.BILLED) {
            status = RestaurantOrderStatus.OPEN;
        }
    }

    /** Records a bill printing: the total shown and the reprint counter. */
    public void markBilled(BigDecimal grossTotal, Instant at) {
        this.status            = RestaurantOrderStatus.BILLED;
        this.billedTotalAmount = grossTotal;
        this.billedAt          = at;
        this.billPrintCount    = (billPrintCount == null ? 0 : billPrintCount) + 1;
    }

    public boolean isServiceChargeRemoved() {
        return serviceChargeRemovedAt != null;
    }

    public void removeServiceCharge(String reason, Long by, Long authorisedBy, Instant at) {
        this.serviceChargeRemovedAt    = at;
        this.serviceChargeRemovedBy    = by;
        this.serviceChargeAuthorisedBy = authorisedBy;
        this.serviceChargeRemoveReason = reason;
    }

    public void restoreServiceCharge() {
        this.serviceChargeRemovedAt    = null;
        this.serviceChargeRemovedBy    = null;
        this.serviceChargeAuthorisedBy = null;
        this.serviceChargeRemoveReason = null;
    }

    /** Records the charge the paid bill carried; zero is kept as none. */
    public void recordServiceCharge(BigDecimal charged) {
        this.serviceChargeAmount = charged == null || charged.signum() == 0 ? null : charged;
    }

    public void markPaid(Long invoiceId, String invoiceUid, Instant at) {
        this.status          = RestaurantOrderStatus.PAID;
        this.salesInvoiceId  = invoiceId;
        this.salesInvoiceUid = invoiceUid;
        this.paidAt          = at;
    }

    public void cancel(String reason, Long by, Instant at) {
        this.status       = RestaurantOrderStatus.CANCELLED;
        this.cancelReason = reason;
        this.cancelledBy  = by;
        this.cancelledAt  = at;
    }
}
