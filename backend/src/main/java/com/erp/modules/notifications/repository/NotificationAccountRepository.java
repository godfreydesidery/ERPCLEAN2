package com.erp.modules.notifications.repository;

import com.erp.modules.notifications.domain.entity.NotificationAccount;
import com.erp.modules.notifications.domain.enums.NotificationAccountStatus;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface NotificationAccountRepository extends JpaRepository<NotificationAccount, Long> {

    Optional<NotificationAccount> findByUid(String uid);

    /** A tenant's accounts, or the platform's when {@code organisationId} is null. */
    @Query("""
            SELECT a FROM NotificationAccount a
            WHERE ((:organisationId IS NULL AND a.organisationId IS NULL) OR a.organisationId = :organisationId)
              AND a.status <> com.erp.modules.notifications.domain.enums.NotificationAccountStatus.ARCHIVED
            ORDER BY a.channel, a.priority, a.id
            """)
    List<NotificationAccount> findCurrentByOrganisationId(@Param("organisationId") Long organisationId);

    List<NotificationAccount> findByOrganisationIdAndChannelAndStatusOrderByPriorityAscIdAsc(
            Long organisationId, NotificationChannel channel, NotificationAccountStatus status);

    List<NotificationAccount> findByOrganisationIdIsNullAndChannelAndStatusOrderByPriorityAscIdAsc(
            NotificationChannel channel, NotificationAccountStatus status);

    /** Notes a send without touching the version, so it never clashes with someone editing. */
    @Transactional
    @Modifying
    @Query("UPDATE NotificationAccount a SET a.lastSentAt = :at WHERE a.id = :id")
    void noteSent(@Param("id") Long id, @Param("at") Instant at);

    @Transactional
    @Modifying
    @Query("UPDATE NotificationAccount a SET a.lastFailedAt = :at, a.lastError = :error WHERE a.id = :id")
    void noteFailed(@Param("id") Long id, @Param("at") Instant at, @Param("error") String error);
}
