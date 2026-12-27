package com.erp.modules.pharmacy.repository;

import com.erp.modules.pharmacy.domain.entity.Prescription;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PrescriptionRepository extends JpaRepository<Prescription, Long> {

    Optional<Prescription> findByUid(String uid);

    List<Prescription> findByCompanyIdAndPatientIdOrderByPrescribedOnDescIdDesc(Long companyId,
                                                                                Long patientId);

    /** Taken before the quantity left is read, so two tills cannot both supply the last of it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Prescription p WHERE p.companyId = :companyId AND p.id IN :ids "
            + "ORDER BY p.id")
    List<Prescription> lockByCompanyIdAndIds(@Param("companyId") Long companyId,
                                             @Param("ids") Collection<Long> ids);

    @Query("SELECT p FROM Prescription p WHERE p.companyId = :companyId "
            + "AND (CAST(:patientId AS Long) IS NULL OR p.patientId = :patientId) "
            + "AND (CAST(:q AS String) IS NULL "
            + "OR LOWER(p.prescriptionNumber) LIKE LOWER(CONCAT('%', CAST(:q AS String), '%')) "
            + "OR LOWER(p.paperNumber) LIKE LOWER(CONCAT('%', CAST(:q AS String), '%')) "
            + "OR LOWER(p.patientName) LIKE LOWER(CONCAT('%', CAST(:q AS String), '%'))) "
            + "ORDER BY p.createdAt DESC, p.id DESC")
    Page<Prescription> search(@Param("companyId") Long companyId,
                              @Param("patientId") Long patientId, @Param("q") String q,
                              Pageable pageable);
}
