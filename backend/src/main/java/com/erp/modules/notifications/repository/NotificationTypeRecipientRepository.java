package com.erp.modules.notifications.repository;

import com.erp.modules.notifications.domain.entity.NotificationTypeRecipient;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationTypeRecipientRepository
        extends JpaRepository<NotificationTypeRecipient, Long> {

    List<NotificationTypeRecipient> findByNotificationTypeIdAndChannel(Long notificationTypeId,
                                                                       NotificationChannel channel);

    List<NotificationTypeRecipient> findByNotificationTypeIdIn(Collection<Long> notificationTypeIds);

    /** At once in the database, so the replacements can be inserted in the same transaction. */
    @Modifying
    @Query("DELETE FROM NotificationTypeRecipient r "
            + "WHERE r.notificationTypeId = :typeId AND r.channel = :channel")
    void deleteFor(@Param("typeId") Long typeId, @Param("channel") NotificationChannel channel);
}
