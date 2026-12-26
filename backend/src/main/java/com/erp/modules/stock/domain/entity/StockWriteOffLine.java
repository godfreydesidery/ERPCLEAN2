package com.erp.modules.stock.domain.entity;

import com.erp.platform.common.domain.Ulid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** One product (and batch) on a write-off; lives and dies with its {@link StockWriteOff}. */
@Entity
@Table(name = "stock_write_off_lines")
public class StockWriteOffLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "uid", nullable = false, updatable = false, length = 26)
    private String uid;

    @Column(name = "line_no", nullable = false)
    private short lineNo;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "product_code", nullable = false, length = 40)
    private String productCode;

    @Column(name = "product_name", nullable = false, length = 200)
    private String productName;

    /** Null = stock with no batch. */
    @Column(name = "stock_batch_id")
    private Long stockBatchId;

    @Column(name = "qty_in_base", nullable = false, precision = 19, scale = 6)
    private BigDecimal quantity;

    @Column(name = "unit_cost_amount", precision = 19, scale = 4)
    private BigDecimal unitCost;

    @Column(name = "value_amount", precision = 19, scale = 4)
    private BigDecimal value;

    @Column(name = "movement_uid", length = 26)
    private String movementUid;

    protected StockWriteOffLine() {
        // JPA
    }

    public StockWriteOffLine(short lineNo, Long productId, String productCode, String productName,
                             Long stockBatchId, BigDecimal quantity) {
        this.lineNo = lineNo;
        this.productId = productId;
        this.productCode = productCode;
        this.productName = productName;
        this.stockBatchId = stockBatchId;
        this.quantity = quantity;
    }

    @PrePersist
    void assignUid() {
        if (uid == null) {
            uid = Ulid.next();
        }
    }

    public void posted(String movementUid, BigDecimal unitCost, BigDecimal value) {
        this.movementUid = movementUid;
        this.unitCost = unitCost;
        this.value = value;
    }

    public Long getProductId() { return productId; }
    public String getProductName() { return productName; }
    public String getProductCode() { return productCode; }
    public Long getStockBatchId() { return stockBatchId; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getValue() { return value; }
}
