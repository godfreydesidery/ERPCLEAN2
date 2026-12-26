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
import lombok.Getter;

/** One ingredient of a {@link KitchenBatch}: what the recipe says and what was really used. */
@Getter
@Entity
@Table(name = "kitchen_batch_lines")
public class KitchenBatchLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "uid", nullable = false, updatable = false, length = 26)
    private String uid;

    @Column(name = "line_no", nullable = false, updatable = false)
    private short lineNo;

    @Column(name = "product_id", nullable = false, updatable = false)
    private Long productId;

    @Column(name = "planned_quantity", nullable = false, updatable = false, precision = 19, scale = 6)
    private BigDecimal plannedQuantity;

    @Column(name = "quantity", nullable = false, updatable = false, precision = 19, scale = 6)
    private BigDecimal quantity;

    /** Null when the ingredient had no cost yet; it then adds nothing to the batch's cost. */
    @Column(name = "unit_cost_amount", precision = 19, scale = 4)
    private BigDecimal unitCost;

    @Column(name = "value_amount", precision = 19, scale = 4)
    private BigDecimal value;

    @Column(name = "movement_uid", length = 26)
    private String movementUid;

    protected KitchenBatchLine() {
        // JPA
    }

    public KitchenBatchLine(short lineNo, Long productId, BigDecimal plannedQuantity,
                            BigDecimal quantity) {
        this.lineNo = lineNo;
        this.productId = productId;
        this.plannedQuantity = plannedQuantity;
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
}
