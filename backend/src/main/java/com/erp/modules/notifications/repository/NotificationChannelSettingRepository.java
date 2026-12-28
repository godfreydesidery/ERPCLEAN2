package com.erp.modules.notifications.repository;

import com.erp.modules.notifications.domain.entity.NotificationChannelSetting;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationChannelSettingRepository
        extends JpaRepository<NotificationChannelSetting, Long> {

    Optional<NotificationChannelSetting> findByOrganisationIdAndChannel(Long organisationId,
                                                                        NotificationChannel channel);
}
