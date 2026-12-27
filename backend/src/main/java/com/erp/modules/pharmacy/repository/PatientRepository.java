package com.erp.modules.pharmacy.repository;

import com.erp.modules.pharmacy.domain.entity.Patient;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatientRepository extends JpaRepository<Patient, Long> {

    Optional<Patient> findByUid(String uid);

    Optional<Patient> findByCompanyIdAndId(Long companyId, Long id);

    List<Patient> findByCompanyIdAndIdIn(Long companyId, Collection<Long> ids);

    List<Patient> findByCompanyIdAndFullNameIgnoreCaseOrderByIdAsc(Long companyId, String fullName);

    @Query("SELECT p FROM Patient p WHERE p.companyId = :companyId AND (CAST(:q AS String) IS NULL "
            + "OR LOWER(p.fullName) LIKE LOWER(CONCAT('%', CAST(:q AS String), '%')) "
            + "OR p.phone LIKE CONCAT('%', CAST(:q AS String), '%')) ORDER BY LOWER(p.fullName), p.id")
    Page<Patient> search(@Param("companyId") Long companyId, @Param("q") String q,
                         Pageable pageable);
}
