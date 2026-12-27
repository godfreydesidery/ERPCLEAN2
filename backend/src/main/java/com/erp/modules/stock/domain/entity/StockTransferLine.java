package com.erp.modules.stock.domain.entity;

import com.erp.platform.common.money.CurrencyCode;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * A line item on a stock transfer (ADR-0028 D-5).
 * Immutable after creation (no update domain behaviour).
 * Extends {@link UidEntity} — carries {@code @Version} via the superclass.
 */
@Entity
@Table(name = "stock_transfer_lines")
public class StockTransferLine extends UidEntity {

    @Column(name = "stock_transfer_id", nullable = false, updatable = false)
    private Long stockTransferId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private short lineNo;

    @Column(name = "product_id", nullable = false, updatable = false)
    private Long productId;

    @Column(name = "product_code", nullable = false, updatable = false, length = 50)
    private String productCode;

    @Column(name = "product_name", nullable = false, updatable = false, length = 255)
    private String productName;

    @Column(name = "unit_id", updatable = false)
    private Long unitId;

    @Column(name = "unit_name", updatable = false, length = 50)
    private String unitName;

    @Column(name = "qty_transferred", nullable = false, updatable = false, precision = 19, scale = 6)
    private BigDecimal qtyTransferred;

    @Column(name = "qty_transferred_base", nullable = false, updatable = false, precision = 19, scale = 6)
    private BigDecimal qtyTransferredBase;

    /** P2 D7: qty actually dispatched (partial-transfer tracking). NULL until dispatch recorded. */
    @Column(name = "qty_dispatched", precision = 19, scale = 6)
    private BigDecimal qtyDispatched;

    /** P2 D7: qty actually received at the destination. NULL until receipt recorded. */
    @Column(name = "qty_received", precision = 19, scale = 6)
    private BigDecimal qtyReceived;

    /** Attributed value at dispatch (qty × source avg_cost). Diagnostic, not ledger (D-5). */
    @Column(name = "value_amount", updatable = false, precision = 19, scale = 4)
    private BigDecimal valueAmount;

    /**
     * Unit cost the user typed when raising the transfer, per ONE of the line's unit (V116).
     * REFERENCE ONLY: it is shown on the transfer and its document and never feeds valuation,
     * stock movements or the GL — those keep the company moving average (ADR-0028 D-2/D-5).
     * NULL = not entered.
     */
    @Column(name = "entered_unit_cost", updatable = false, precision = 19, scale = 4)
    private BigDecimal enteredUnitCost;

    @Column(name = "currency", nullable = false, updatable = false, length = 3)
    private CurrencyCode currency;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** The batch to send (ADR-0083, V132); null = the one that expires first. */
    @Column(name = "lot_number", updatable = false, length = 60)
    private String lotNumber;

    protected StockTransferLine() {
        // JPA
    }

    public StockTransferLine(Long stockTransferId, Long companyId, short lineNo,
                              Long productId, String productCode, String productName,
                              Long unitId, String unitName,
                              BigDecimal qtyTransferred, BigDecimal qtyTransferredBase,
                              BigDecimal valueAmount, String currency, Long createdBy) {
        this.stockTransferId   = stockTransferId;
        this.companyId         = companyId;
        this.lineNo            = lineNo;
        this.productId         = productId;
        this.productCode       = productCode;
        this.productName       = productName;
        this.unitId            = unitId;
        this.unitName          = unitName;
        this.qtyTransferred    = qtyTransferred;
        this.qtyTransferredBase = qtyTransferredBase;
        this.valueAmount       = valueAmount;
        this.currency          = CurrencyCode.ofNullable(currency);
        this.createdBy         = createdBy;
    }

    @PrePersist
    void prePersist() {
        if (createdAt == null) createdAt = Instant.now();
    }

    public Long       getStockTransferId()   { return stockTransferId; }
    public Long       getCompanyId()         { return companyId; }
    public short      getLineNo()            { return lineNo; }
    public Long       getProductId()         { return productId; }
    public String     getProductCode()       { return productCode; }
    public String     getProductName()       { return productName; }
    public Long       getUnitId()            { return unitId; }
    public String     getUnitName()          { return unitName; }
    public BigDecimal getQtyTransferred()    { return qtyTransferred; }
    public BigDecimal getQtyTransferredBase(){ return qtyTransferredBase; }
    public BigDecimal getQtyDispatched()     { return qtyDispatched; }
    public BigDecimal getQtyReceived()       { return qtyReceived; }
    public BigDecimal getValueAmount()       { return valueAmount; }
    public BigDecimal getEnteredUnitCost()   { return enteredUnitCost; }

    /** Set once at create, before the line is saved (the column is not updatable). */
    public void setEnteredUnitCost(BigDecimal enteredUnitCost) { this.enteredUnitCost = enteredUnitCost; }

    public String     getLotNumber()         { return lotNumber; }

    /** Set once at create, before the line is saved (the column is not updatable). */
    public void setLotNumber(String lotNumber) { this.lotNumber = lotNumber; }

    public void setQtyDispatched(BigDecimal qtyDispatched) { this.qtyDispatched = qtyDispatched; }
    public void setQtyReceived(BigDecimal qtyReceived)     { this.qtyReceived = qtyReceived; }
    public String     getCurrency()          { return CurrencyCode.value(currency); }
    public Instant    getCreatedAt()         { return createdAt; }
    public Long       getCreatedBy()         { return createdBy; }
    public Instant    getUpdatedAt()         { return updatedAt; }
    public Long       getUpdatedBy()         { return updatedBy; }
}
