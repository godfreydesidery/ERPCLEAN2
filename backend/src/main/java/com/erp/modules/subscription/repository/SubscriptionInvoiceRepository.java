package com.erp.modules.subscription.repository;

import com.erp.modules.subscription.domain.entity.SubscriptionInvoice;
import com.erp.modules.subscription.domain.enums.InvoiceKind;
import com.erp.modules.subscription.domain.enums.InvoiceStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.query.Param;

/**
 * Subscription invoices (ADR-0075). Platform billing records: every read names its organisation,
 * and the tenant-facing reads are always for the caller's own organisation (from its principal).
 */
public interface SubscriptionInvoiceRepository extends JpaRepository<SubscriptionInvoice, Long> {

    Optional<SubscriptionInvoice> findByUid(String uid);

    List<SubscriptionInvoice> findByOrganisationIdOrderByIssuedOnDescIdDesc(Long organisationId);

    /** Locked until the transaction ends, so its payments cannot change meanwhile. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM SubscriptionInvoice i WHERE i.uid = :uid")
    Optional<SubscriptionInvoice> lockByUid(@Param("uid") String uid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM SubscriptionInvoice i WHERE i.id = :id")
    Optional<SubscriptionInvoice> lockById(@Param("id") Long id);

    Optional<SubscriptionInvoice> findFirstByOrganisationIdAndKindAndStatus(
            Long organisationId, InvoiceKind kind, InvoiceStatus status);

    /** The tenant's open subscription invoice; there is at most one. */
    default Optional<SubscriptionInvoice> openSubscriptionInvoice(Long organisationId) {
        return findFirstByOrganisationIdAndKindAndStatus(organisationId, InvoiceKind.SUBSCRIPTION,
                InvoiceStatus.OPEN);
    }

    /** Whether a live (open or paid) invoice already covers a period starting on {@code start}. */
    boolean existsByOrganisationIdAndPeriodStartAndStatusIn(Long organisationId, LocalDate start,
                                                            List<InvoiceStatus> statuses);

    List<SubscriptionInvoice> findByStatus(InvoiceStatus status);

    @Query(value = "SELECT nextval('subscription_invoice_no_seq')", nativeQuery = true)
    long nextNumber();
}
