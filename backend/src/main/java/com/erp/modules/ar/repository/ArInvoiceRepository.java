package com.erp.modules.ar.repository;

import com.erp.modules.ar.domain.entity.ArInvoice;
import com.erp.modules.ar.domain.enums.ArInvoiceStatus;
import com.erp.platform.common.money.CurrencyCode;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;

public interface ArInvoiceRepository extends JpaRepository<ArInvoice, Long> {

    Optional<ArInvoice> findByUid(String uid);

    Optional<ArInvoice> findByCompanyIdAndUid(Long companyId, String uid);

    /** An invoice by its numeric id, inside the company (receipt reversal restores by id). */
    Optional<ArInvoice> findByCompanyIdAndId(Long companyId, Long id);

    /** ScopeGuard support (ADR-0014 D-12). */
    @Query("SELECT i.companyId FROM ArInvoice i WHERE i.uid = :uid")
    Optional<Long> findCompanyIdByUid(@Param("uid") String uid);

    /** Idempotency: is there already an open item for this source invoice? */
    @Query("SELECT i FROM ArInvoice i WHERE i.companyId = :companyId AND i.sourceInvoiceUid = :sourceInvoiceUid")
    Optional<ArInvoice> findBySalesInvoiceUid(@Param("companyId") Long companyId,
                                               @Param("sourceInvoiceUid") String sourceInvoiceUid);

    Page<ArInvoice> findByCompanyId(Long companyId, Pageable pageable);

    Page<ArInvoice> findByCompanyIdAndCustomerId(Long companyId, Long customerId, Pageable pageable);

    /** Receivables list filtered by status (ARC-02). */
    Page<ArInvoice> findByCompanyIdAndStatusIn(Long companyId,
                                               java.util.Collection<ArInvoiceStatus> statuses,
                                               Pageable pageable);

    /** Receivables list filtered by customer and status (ARC-02). */
    Page<ArInvoice> findByCompanyIdAndCustomerIdAndStatusIn(Long companyId, Long customerId,
                                                            java.util.Collection<ArInvoiceStatus> statuses,
                                                            Pageable pageable);

    /**
     * Open items for oldest-first allocation + ageing. Ordered by due_date ASC.
     * Uses ix_ar_invoices_open partial index.
     */
    @Query("""
            SELECT i FROM ArInvoice i
            WHERE i.companyId = :companyId
              AND i.customerId = :customerId
              AND i.status IN ('OPEN','PARTIAL')
            ORDER BY i.dueDate ASC, i.id ASC
            """)
    List<ArInvoice> findOpenByCompanyAndCustomerOrderByDueDate(
            @Param("companyId") Long companyId,
            @Param("customerId") Long customerId);

    /**
     * Pessimistic write lock on open items for concurrent allocation (NFR-AR-02).
     * Used when building the allocation set to prevent over-settlement.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT i FROM ArInvoice i
            WHERE i.companyId = :companyId
              AND i.customerId = :customerId
              AND i.status IN ('OPEN','PARTIAL')
            ORDER BY i.dueDate ASC, i.id ASC
            """)
    List<ArInvoice> findOpenForUpdateByCompanyAndCustomer(
            @Param("companyId") Long companyId,
            @Param("customerId") Long customerId);

    /** Sum of outstanding_amount for open/partial invoices — used in balance calculation (D-7). */
    @Query("""
            SELECT COALESCE(SUM(i.outstandingAmount), 0)
            FROM ArInvoice i
            WHERE i.companyId = :companyId
              AND i.customerId = :customerId
              AND i.status IN ('OPEN','PARTIAL')
            """)
    BigDecimal sumOutstandingByCompanyAndCustomer(@Param("companyId") Long companyId,
                                                   @Param("customerId") Long customerId);

    /** Sum of all open outstanding across a company (reconciliation sub-ledger total). */
    @Query("""
            SELECT COALESCE(SUM(i.outstandingAmount), 0)
            FROM ArInvoice i
            WHERE i.companyId = :companyId
              AND i.status IN ('OPEN','PARTIAL')
            """)
    BigDecimal sumOutstandingByCompany(@Param("companyId") Long companyId);

    /** Open/partial invoices for a customer ordered by due date — for statement. */
    @Query("""
            SELECT i FROM ArInvoice i
            WHERE i.companyId = :companyId
              AND i.customerId = :customerId
              AND i.status IN ('OPEN','PARTIAL')
            ORDER BY i.dueDate ASC
            """)
    List<ArInvoice> findOpenForStatement(@Param("companyId") Long companyId,
                                          @Param("customerId") Long customerId);

    /** All open/partial invoices for a company (company-wide ageing — no customer filter). */
    @Query("""
            SELECT i FROM ArInvoice i
            WHERE i.companyId = :companyId
              AND i.status IN ('OPEN','PARTIAL')
            ORDER BY i.customerId ASC, i.dueDate ASC
            """)
    List<ArInvoice> findOpenForCompany(@Param("companyId") Long companyId);

    /** Status check only. */
    boolean existsByCompanyIdAndUid(Long companyId, String uid);

    // --- FX revaluation aggregate (ADR-0036 D-6) ---

    /**
     * Returns all OPEN/PARTIAL AR invoices in a foreign currency (currency != baseCurrency)
     * for the given company — used by the period-end FX revaluation run to compute the
     * unrealized adjustment per currency. Caller groups by currency in-service.
     */
    @Query("""
            SELECT i FROM ArInvoice i
            WHERE i.companyId = :companyId
              AND i.status IN ('OPEN','PARTIAL')
              AND i.currency <> :baseCurrency
            """)
    List<ArInvoice> findOpenForeignForRevaluation(
            @Param("companyId") Long companyId,
            @Param("baseCurrency") CurrencyCode baseCurrency);

    /**
     * Native patch used by FX integration tests to stamp a foreign currency on an open item
     * whose currency column is {@code updatable=false} in JPA.
     * Test-support only — not called from production code.
     */
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query(value = """
            UPDATE ar_invoices
            SET currency = :currency,
                outstanding_amount = :outstanding,
                fx_rate = :fxRate,
                base_original_amount = :baseOriginal,
                base_outstanding_amount = :baseOutstanding
            WHERE id = :id
            """,
           nativeQuery = true)
    void patchForFxTest(@Param("id") Long id,
                        @Param("currency") String currency,
                        @Param("outstanding") BigDecimal outstanding,
                        @Param("fxRate") BigDecimal fxRate,
                        @Param("baseOriginal") BigDecimal baseOriginal,
                        @Param("baseOutstanding") BigDecimal baseOutstanding);

    // --- notifications scanner (ADR-0024 D-7): invoice-overdue scan ---

    /**
     * Open/partial invoices past due date for a company — used by {@code NotificationScanner}
     * (ADR-0024 D-7). Backed by {@code ix_ar_invoices_overdue_scan} (V26).
     */
    @Query("""
            SELECT i FROM ArInvoice i
            WHERE i.companyId = :companyId
              AND i.status IN ('OPEN','PARTIAL')
              AND i.dueDate < :today
            ORDER BY i.dueDate ASC
            """)
    List<ArInvoice> findOverdueByCompany(
            @Param("companyId") Long companyId,
            @Param("today") java.time.LocalDate today);

    /**
     * G-52: the customer opening balances in base currency — every open item that came in as an
     * opening balance, at its original value (what the AR control should hold at go-live).
     */
    @org.springframework.data.jpa.repository.Query("""
            SELECT COALESCE(SUM(COALESCE(i.baseOriginalAmount, i.originalAmount)), 0)
            FROM ArInvoice i
            WHERE i.companyId = :companyId
              AND i.source = com.erp.modules.ar.domain.enums.ArInvoiceSource.OPENING_BALANCE
            """)
    java.math.BigDecimal sumOpeningBalanceBase(
            @org.springframework.data.repository.query.Param("companyId") Long companyId);

    /** G-52: duplicate guard for imported customer open items (same customer + document no.). */
    boolean existsByCompanyIdAndCustomerIdAndSourceAndDocumentNo(
            Long companyId, Long customerId, com.erp.modules.ar.domain.enums.ArInvoiceSource source,
            String documentNo);
}
