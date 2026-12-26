package com.erp.modules.sales.domain.entity;

import com.erp.platform.common.domain.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;

/**
 * Part of a sale or delivery line and the batch it is sold from (ADR-0083). Rows are replaced while
 * the line is a draft and never changed after the sale.
 */
@Getter
@Entity
@Table(name = "sale_line_batches")
public class SaleLineBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "uid", nullable = false, updatable = false, length = 26)
    private String uid;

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

    @Column(name = "lot_number", nullable = false, updatable = false, length = 60)
    private String lotNumber;

    @Column(name = "expiry_date", updatable = false)
    private LocalDate expiryDate;

    @Column(name = "qty_in_base", nullable = false, updatable = false, precision = 19, scale = 6)
    private BigDecimal qtyInBase;

    @Column(name = "chosen_by_user", nullable = false, updatable = false)
    private boolean chosenByUser;

    @Column(name = "expired_authorised_by", updatable = false)
    private Long expiredAuthorisedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    protected SaleLineBatch() {
        // JPA
    }

    private SaleLineBatch(Long companyId, Long branchId, Long invoiceLineId, Long deliveryLineId,
                          Long productId, String lotNumber, LocalDate expiryDate, BigDecimal qty,
                          boolean chosen, Long expiredAuthorisedBy, Long createdBy) {
        this.companyId = companyId;
        this.branchId = branchId;
        this.salesInvoiceLineId = invoiceLineId;
        this.deliveryLineId = deliveryLineId;
        this.productId = productId;
        this.lotNumber = lotNumber;
        this.expiryDate = expiryDate;
        this.qtyInBase = qty;
        this.chosenByUser = chosen;
        this.expiredAuthorisedBy = expiredAuthorisedBy;
        this.createdBy = createdBy;
    }

    public static SaleLineBatch onInvoiceLine(SalesInvoiceLine line, String lotNumber,
                                              LocalDate expiryDate, BigDecimal qty, boolean chosen,
                                              Long expiredAuthorisedBy, Long actorId) {
        return new SaleLineBatch(line.getCompanyId(), line.getBranchId(), line.getId(), null,
                line.getProductId(), lotNumber, expiryDate, qty, chosen, expiredAuthorisedBy, actorId);
    }

    public static SaleLineBatch onDeliveryLine(DeliveryLine line, String lotNumber,
                                               LocalDate expiryDate, BigDecimal qty, boolean chosen,
                                               Long expiredAuthorisedBy, Long actorId) {
        return new SaleLineBatch(line.getCompanyId(), line.getBranchId(), null, line.getId(),
                line.getProductId(), lotNumber, expiryDate, qty, chosen, expiredAuthorisedBy, actorId);
    }

    @PrePersist
    void stampCreated() {
        if (uid == null) {
            uid = Ulid.next();
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
