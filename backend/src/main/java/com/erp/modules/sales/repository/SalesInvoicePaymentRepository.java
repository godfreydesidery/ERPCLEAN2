package com.erp.modules.sales.repository;

import com.erp.modules.sales.domain.dto.TenderSubtotalDto;
import com.erp.modules.sales.domain.entity.SalesInvoicePayment;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SalesInvoicePaymentRepository extends JpaRepository<SalesInvoicePayment, Long> {

    List<SalesInvoicePayment> findByInvoiceId(Long invoiceId);

    /**
     * Resolves a payment uid scoped to its parent invoice — SR finding F16 pattern.
     */
    Optional<SalesInvoicePayment> findByUidAndInvoiceId(String uid, Long invoiceId);

    /** ACC-05 / ARC-01: whether any sale tender in the company landed in this cash/bank account. */
    boolean existsByCompanyIdAndCashBankAccountId(Long companyId, Long cashBankAccountId);

    /**
     * Net CASH tender retained in the till drawer for a POS session — busy-day-simulation
     * bugfix (PosSessionServiceImpl expected-cash formula). Only CASH payments on FINALISED
     * invoices count: card/mobile-money/cheque tenders never enter the physical drawer, so
     * folding them into "expected cash" produced a phantom shortage/overage on every mixed-tender
     * session. Nets over-tender change ({@code amount − change_amount}, BR-SALES-07 — only CASH
     * ever carries a non-zero change_amount).
     */
    @Query("""
            SELECT COALESCE(SUM(p.amount - COALESCE(p.changeAmount, 0)), 0)
            FROM SalesInvoicePayment p
            WHERE p.invoice.posSessionId = :sessionId
              AND p.invoice.status = 'FINALISED'
              AND p.tenderType = 'CASH'
            """)
    BigDecimal sumCashTenderByPosSession(@Param("sessionId") Long sessionId);

    /**
     * ADR-0076 D-6: net CASH tender of the session's late synced sales - FINALISED offline sales
     * linked to the session that reached the server after it closed. The cash was already in the
     * drawer when it was counted; this is what explains the shift's over/short.
     */
    @Query("""
            SELECT COALESCE(SUM(p.amount - COALESCE(p.changeAmount, 0)), 0)
            FROM SalesInvoicePayment p
            WHERE p.invoice.companyId = :companyId
              AND p.invoice.posSessionId = :sessionId
              AND p.invoice.status = 'FINALISED'
              AND p.invoice.syncedAt > :closedAt
              AND p.tenderType = 'CASH'
            """)
    BigDecimal sumLateSyncedCashByPosSession(@Param("companyId") Long companyId,
                                             @Param("sessionId") Long sessionId,
                                             @Param("closedAt") java.time.Instant closedAt);

    /**
     * ADR-0076 D-4: cash of the late sales ALREADY moved out of the shift's cash over - every late
     * sale posted into it except {@code excludeInvoiceId} (the one being posted now). A late sale
     * voided afterwards no longer counts: voiding it reverses its cash reclass journal (a new
     * posting), which gives its share of the over back.
     */
    @Query("""
            SELECT COALESCE(SUM(p.amount - COALESCE(p.changeAmount, 0)), 0)
            FROM SalesInvoicePayment p
            WHERE p.invoice.companyId = :companyId
              AND p.invoice.posSessionId = :sessionId
              AND p.invoice.status = 'FINALISED'
              AND p.invoice.syncedAt > :closedAt
              AND p.invoice.id <> :excludeInvoiceId
              AND p.tenderType = 'CASH'
            """)
    BigDecimal sumReclassedLateCashByPosSession(@Param("companyId") Long companyId,
                                                @Param("sessionId") Long sessionId,
                                                @Param("closedAt") java.time.Instant closedAt,
                                                @Param("excludeInvoiceId") Long excludeInvoiceId);

    /**
     * Per-tender-type net subtotal for a POS session (X/Z-read breakdown) — FINALISED invoices
     * only. See {@link TenderSubtotalDto} for the netting rule.
     */
    @Query("""
            SELECT new com.erp.modules.sales.domain.dto.TenderSubtotalDto(
                       p.tenderType,
                       SUM(p.amount - COALESCE(p.changeAmount, 0)))
            FROM SalesInvoicePayment p
            WHERE p.invoice.posSessionId = :sessionId
              AND p.invoice.status = 'FINALISED'
            GROUP BY p.tenderType
            """)
    List<TenderSubtotalDto> sumByPosSessionGroupedByTender(@Param("sessionId") Long sessionId);
}
