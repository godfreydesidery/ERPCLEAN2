package com.erp.modules.subscription.repository;

import com.erp.modules.subscription.domain.entity.SubscriptionPaymentMethod;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** The platform's own payment details (ADR-0089). Holds no tenant data. */
public interface SubscriptionPaymentMethodRepository
        extends JpaRepository<SubscriptionPaymentMethod, Long> {

    Optional<SubscriptionPaymentMethod> findByUid(String uid);

    List<SubscriptionPaymentMethod> findAllByOrderBySortOrderAscIdAsc();

    List<SubscriptionPaymentMethod> findByActiveTrueOrderBySortOrderAscIdAsc();
}
