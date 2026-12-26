package com.erp.modules.pharmacy.repository;

import com.erp.modules.pharmacy.domain.entity.PrescriptionLine;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PrescriptionLineRepository extends JpaRepository<PrescriptionLine, Long> {

    /** A scalar read, so the prescriptions can be locked before anything of them is loaded. */
    @Query("SELECT DISTINCT l.prescriptionId FROM PrescriptionLine l "
            + "WHERE l.companyId = :companyId AND l.uid IN :uids")
    List<Long> findPrescriptionIdsByCompanyIdAndUids(@Param("companyId") Long companyId,
                                                     @Param("uids") Collection<String> uids);

    List<PrescriptionLine> findByCompanyIdAndUidIn(Long companyId, Collection<String> uids);

    List<PrescriptionLine> findByCompanyIdAndPrescriptionIdInOrderByPrescriptionIdAscLineNoAsc(
            Long companyId, Collection<Long> prescriptionIds);

    void deleteByCompanyIdAndPrescriptionId(Long companyId, Long prescriptionId);
}
