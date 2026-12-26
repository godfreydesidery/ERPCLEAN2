package com.erp.modules.stock.domain.entity;

import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

/**
 * One tracked unit (IMEI / serial) travelling on a stock transfer line (V124, ADR-0078). Written at
 * dispatch; {@code receivedAt} is null while the unit is on the road.
 */
@Getter
@Entity
@Table(name = "stock_transfer_line_serials")
public class StockTransferLineSerial extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "stock_transfer_line_id", nullable = false, updatable = false)
    private Long stockTransferLineId;

    @Column(name = "serial_number", nullable = false, updatable = false, length = 80)
    private String serialNumber;

    @Column(name = "received_at")
    private Instant receivedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected StockTransferLineSerial() {
        // JPA
    }

    public StockTransferLineSerial(Long companyId, Long stockTransferLineId, String serialNumber,
                                   Long createdBy) {
        this.companyId = companyId;
        this.stockTransferLineId = stockTransferLineId;
        this.serialNumber = serialNumber;
        this.createdBy = createdBy;
    }

    /** The unit arrived at the destination. */
    public void markReceived(Instant at, Long actorId) {
        this.receivedAt = at;
        this.updatedAt = at;
        this.updatedBy = actorId;
    }
}
