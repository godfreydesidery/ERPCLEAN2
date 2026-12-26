package com.erp.modules.sales.domain.entity;

import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;

/**
 * One unit (IMEI / serial number) on a sale or delivery line, with the warranty given on it (V123,
 * ADR-0078). A void or a return RELEASES the row; a sold unit's row is never deleted, so its history
 * stays. Only a row on a draft invoice, which was never sold, is removed with its line.
 *
 * <p>At most one live (unreleased) row per company, product and number, enforced by
 * {@code uq_sold_serial_live}: two tills can never sell one unit.
 */
@Getter
@Entity
@Table(name = "sold_serials")
public class SoldSerial extends UidEntity {

    public static final String RELEASED_BY_VOID = "VOID";
    public static final String RELEASED_BY_RETURN = "RETURN";

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "sales_invoice_line_id", updatable = false)
    private Long salesInvoiceLineId;

    @Column(name = "delivery_line_id", updatable = false)
    private Long deliveryLineId;

    @Column(name = "product_id", nullable = false, updatable = false)
    private Long productId;

    @Column(name = "serial_number", nullable = false, updatable = false, length = 80)
    private String serialNumber;

    @Column(name = "warranty_months")
    private Short warrantyMonths;

    @Column(name = "warranty_until")
    private LocalDate warrantyUntil;

    @Column(name = "released_at")
    private Instant releasedAt;

    @Column(name = "released_reason", length = 10)
    private String releasedReason;

    @Column(name = "released_document_uid", length = 26)
    private String releasedDocumentUid;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected SoldSerial() {
        // JPA
    }

    private SoldSerial(Long companyId, Long branchId, Long salesInvoiceLineId, Long deliveryLineId,
                       Long productId, String serialNumber, Long createdBy) {
        this.companyId = companyId;
        this.branchId = branchId;
        this.salesInvoiceLineId = salesInvoiceLineId;
        this.deliveryLineId = deliveryLineId;
        this.productId = productId;
        this.serialNumber = serialNumber;
        this.createdBy = createdBy;
    }

    public static SoldSerial onInvoiceLine(Long companyId, Long branchId, Long lineId, Long productId,
                                           String serialNumber, Long actorId) {
        return new SoldSerial(companyId, branchId, lineId, null, productId, serialNumber, actorId);
    }

    public static SoldSerial onDeliveryLine(Long companyId, Long branchId, Long lineId, Long productId,
                                            String serialNumber, Long actorId) {
        return new SoldSerial(companyId, branchId, null, lineId, productId, serialNumber, actorId);
    }

    /** Copies the product's warranty as it is on the day of the sale; null months = none. */
    public void giveWarranty(Short months, LocalDate soldOn, Long actorId) {
        this.warrantyMonths = months;
        this.warrantyUntil = months == null ? null : soldOn.plusMonths(months);
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }

    /** The unit is no longer with this customer. */
    public void release(String reason, String documentUid, Long actorId) {
        if (releasedAt != null) {
            throw new IllegalStateException("This unit was already given back.");
        }
        this.releasedAt = Instant.now();
        this.releasedReason = reason;
        this.releasedDocumentUid = documentUid;
        this.updatedAt = releasedAt;
        this.updatedBy = actorId;
    }
}
