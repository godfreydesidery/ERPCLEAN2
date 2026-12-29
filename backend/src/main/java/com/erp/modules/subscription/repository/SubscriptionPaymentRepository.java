package com.erp.modules.subscription.repository;

import com.erp.modules.subscription.domain.entity.SubscriptionPayment;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Payment history (ADR-0069 D-8). Callers save, read, and cancel a payment on a one-off invoice. */
public interface SubscriptionPaymentRepository extends JpaRepository<SubscriptionPayment, Long> {

    Optional<SubscriptionPayment> findByUid(String uid);

    List<SubscriptionPayment> findByOrganisationIdOrderByPaidOnDescIdDesc(Long organisationId);

    interface PaidRow {
        Long getInvoiceId();

        BigDecimal getPaid();
    }

    @Query("SELECT p.invoiceId AS invoiceId, SUM(p.amount) AS paid FROM SubscriptionPayment p "
            + "WHERE p.invoiceId IN :invoiceIds AND p.cancelledAt IS NULL GROUP BY p.invoiceId")
    List<PaidRow> paidOnInvoices(@Param("invoiceIds") Collection<Long> invoiceIds);

    /** @return 0 when it was already cancelled, or is not a payment on a one-off invoice */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE subscription_payments SET cancelled_at = now(), cancelled_by = :actorId,"
            + " cancel_reason = :reason WHERE id = :id AND organisation_id = :organisationId"
            + " AND cancelled_at IS NULL AND paid_until IS NULL", nativeQuery = true)
    int cancel(@Param("id") Long id, @Param("organisationId") Long organisationId,
               @Param("actorId") Long actorId, @Param("reason") String reason);
}
