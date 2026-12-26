package com.erp.modules.pharmacy.domain.entity;

import com.erp.modules.pharmacy.domain.enums.PrescriptionStatus;
import com.erp.platform.common.domain.UidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/** A prescription. What is left of it is worked out from the dispense rows, never stored. */
@Entity
@Table(name = "prescriptions")
@Getter
public class Prescription extends UidEntity {

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "prescription_number", nullable = false, updatable = false, length = 40)
    private String prescriptionNumber;

    @Column(name = "paper_number", length = 60)
    @Setter
    private String paperNumber;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "patient_name", nullable = false, length = 200)
    private String patientName;

    @Column(name = "prescriber_name", nullable = false, length = 200)
    @Setter
    private String prescriberName;

    @Column(name = "prescriber_reg_no", length = 60)
    @Setter
    private String prescriberRegNo;

    @Column(name = "facility_name", length = 200)
    @Setter
    private String facilityName;

    @Column(name = "prescribed_on", nullable = false)
    @Setter
    private LocalDate prescribedOn;

    @Column(name = "valid_until")
    @Setter
    private LocalDate validUntil;

    @Column(name = "repeats_allowed", nullable = false)
    @Setter
    private short repeatsAllowed;

    @Column(name = "repeat_interval_days")
    @Setter
    private Short repeatIntervalDays;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 12)
    private PrescriptionStatus status = PrescriptionStatus.ACTIVE;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected Prescription() {
        // JPA
    }

    public Prescription(Long companyId, Long branchId, String prescriptionNumber, Long actorId) {
        this.companyId = companyId;
        this.branchId = branchId;
        this.prescriptionNumber = prescriptionNumber;
        this.createdBy = actorId;
    }

    public void forPatient(Long patientId, String patientName) {
        this.patientId = patientId;
        this.patientName = patientName;
    }

    public void touch(Long actorId) {
        this.updatedAt = Instant.now();
        this.updatedBy = actorId;
    }

    public void cancel(String reason, Long actorId) {
        this.status = PrescriptionStatus.CANCELLED;
        this.cancelReason = reason;
        touch(actorId);
    }
}
