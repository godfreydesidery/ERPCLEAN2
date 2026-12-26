package com.erp.modules.cashbank.repository;

import com.erp.modules.cashbank.domain.entity.BankDeposit;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BankDepositRepository extends JpaRepository<BankDeposit, Long> {

    boolean existsByCompanyIdAndBankAccountIdAndSlipNumberIgnoreCase(
            Long companyId, Long bankAccountId, String slipNumber);

    /** ScopeGuard: resolve uid → companyId. */
    @Query("SELECT d.companyId FROM BankDeposit d WHERE d.uid = :uid")
    Optional<Long> findCompanyIdByUid(@Param("uid") String uid);
}
