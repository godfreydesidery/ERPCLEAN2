package com.erp.modules.subscription.repository;

import com.erp.modules.subscription.domain.entity.SubscriptionUpgradeRequest;
import com.erp.modules.subscription.domain.enums.UpgradeRequestStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Upgrade requests (ADR-0075 D-6), for the platform console. */
public interface SubscriptionUpgradeRequestRepository
        extends JpaRepository<SubscriptionUpgradeRequest, Long> {

    Optional<SubscriptionUpgradeRequest> findByUid(String uid);

    List<SubscriptionUpgradeRequest> findByStatusOrderByCreatedAtAsc(UpgradeRequestStatus status);

    List<SubscriptionUpgradeRequest> findTop50ByOrderByCreatedAtDesc();

    List<SubscriptionUpgradeRequest> findByOrganisationIdOrderByCreatedAtDesc(Long organisationId);

    boolean existsByOrganisationIdAndStatus(Long organisationId, UpgradeRequestStatus status);
}
