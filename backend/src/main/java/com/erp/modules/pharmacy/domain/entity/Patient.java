package com.erp.modules.pharmacy.domain.entity;

import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;

/** A patient. Deliberately not a customer: many roles may view customers (ADR-0087). */
@Entity
@Table(name = "patients")
@Getter
public class Patient extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "full_name", nullable = false, length = 200)
    private String fullName;

    @Column(name = "phone", length = 40)
    private String phone;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private MasterStatus status = MasterStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected Patient() {
        // JPA
    }

    public Patient(Long companyId, String fullName, String phone, LocalDate birthDate,
                   Long actorId) {
        this.companyId = companyId;
        this.fullName = fullName;
        this.phone = phone;
        this.birthDate = birthDate;
        this.createdBy = actorId;
    }

    public void update(String fullName, String phone, LocalDate birthDate, MasterStatus status,
                       Long actorId) {
        this.fullName = fullName;
        this.phone = phone;
        this.birthDate = birthDate;
        if (status != null) {
            this.status = status;
        }
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }
}
