package com.erp.modules.subscription.repository;

import com.erp.modules.subscription.domain.entity.SubscriptionInvoice;
import com.erp.modules.subscription.domain.enums.InvoiceStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Subscription invoices (ADR-0075). Platform billing records: every read names its organisation,
 * and the tenant-facing reads are always for the caller's own organisation (from its principal).
 */
public interface SubscriptionInvoiceRepository extends JpaRepository<SubscriptionInvoice, Long> {

    Optional<SubscriptionInvoice> findByUid(String uid);

    List<SubscriptionInvoice> findByOrganisationIdOrderByPeriodStartDescIdDesc(Long organisationId);

    Optional<SubscriptionInvoice> findFirstByOrganisationIdAndStatus(Long organisationId,
                                                                     InvoiceStatus status);

    /** Whether a live (open or paid) invoice already covers a period starting on {@code start}. */
    boolean existsByOrganisationIdAndPeriodStartAndStatusIn(Long organisationId, LocalDate start,
                                                            List<InvoiceStatus> statuses);

    List<SubscriptionInvoice> findByStatus(InvoiceStatus status);

    @Query(value = "SELECT nextval('subscription_invoice_no_seq')", nativeQuery = true)
    long nextNumber();
}
