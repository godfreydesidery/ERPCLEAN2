package com.erp.modules.notifications.repository;

import com.erp.modules.notifications.domain.entity.SubscriptionBillingEmail;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Invoice and payment emails (ADR-0089). Every read names its organisation. */
public interface SubscriptionBillingEmailRepository
        extends JpaRepository<SubscriptionBillingEmail, Long> {

    Optional<SubscriptionBillingEmail> findByIdAndOrganisationId(Long id, Long organisationId);
}
