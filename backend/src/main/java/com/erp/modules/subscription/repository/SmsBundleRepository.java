package com.erp.modules.subscription.repository;

import com.erp.modules.subscription.domain.entity.SmsBundle;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** The operator's SMS price list, the same for every tenant (ADR-0090). */
public interface SmsBundleRepository extends JpaRepository<SmsBundle, Long> {

    Optional<SmsBundle> findByUid(String uid);

    List<SmsBundle> findAllByOrderByMessagesAscIdAsc();

    List<SmsBundle> findByActiveTrueOrderByMessagesAscIdAsc();
}
