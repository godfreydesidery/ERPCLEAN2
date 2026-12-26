package com.erp.modules.sales.domain.entity;

import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/** Someone who carries a branch's deliveries (ADR-0085 C-3). Not a user of the system. */
@Getter
@Entity
@Table(name = "restaurant_riders")
public class RestaurantRider extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "name", nullable = false, length = 120)
    @Setter
    private String name;

    @Column(name = "phone", length = 30)
    @Setter
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Setter
    private MasterStatus status = MasterStatus.ACTIVE;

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

    protected RestaurantRider() {}

    public RestaurantRider(Long companyId, Long branchId, String name, Long createdBy) {
        this.companyId = companyId;
        this.branchId  = branchId;
        this.name      = name;
        this.createdBy = createdBy;
    }
}
