package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.entity.PosTenderAccount;
import com.erp.modules.sales.domain.enums.TenderType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PosTenderAccountRepository extends JpaRepository<PosTenderAccount, Long> {

    Optional<PosTenderAccount> findByUid(String uid);

    List<PosTenderAccount> findByCompanyId(Long companyId);

    List<PosTenderAccount> findByCompanyIdAndTenderType(Long companyId, TenderType tenderType);

    boolean existsByCompanyIdAndCashBankAccountId(Long companyId, Long cashBankAccountId);
}
