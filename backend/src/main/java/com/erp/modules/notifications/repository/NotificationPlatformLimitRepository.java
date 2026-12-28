package com.erp.modules.notifications.repository;

import com.erp.modules.notifications.domain.entity.NotificationPlatformLimit;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationPlatformLimitRepository
        extends JpaRepository<NotificationPlatformLimit, Long> {

    /** The rule for the whole platform. */
    Optional<NotificationPlatformLimit> findByOrganisationIdIsNullAndChannel(
            NotificationChannel channel);

    Optional<NotificationPlatformLimit> findByOrganisationIdAndChannel(
            Long organisationId, NotificationChannel channel);

    /** Every tenant's rule, for the platform operator's screen. */
    List<NotificationPlatformLimit> findByOrganisationIdIsNotNullAndChannel(
            NotificationChannel channel);
}
