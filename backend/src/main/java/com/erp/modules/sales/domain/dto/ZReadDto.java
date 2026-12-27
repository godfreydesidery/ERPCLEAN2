package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Z-read: end-of-session reconciliation report (ADR-0029 D-5).
 * Produced at reconcile time; includes the variance posting reference.
 *
 * <p>{@code totalSalesAmount} is gross turnover across every tender type — a reporting figure
 * only. {@code cashTenderAmount} is the net CASH tender actually retained in the drawer (change
 * netted, BR-SALES-07) — this, not {@code totalSalesAmount}, feeds {@code expectedCashAmount}
 * and the variance calculation.
 *
 * <p>{@code payoutSubtotals} breaks {@code totalPayoutsNetAmount} down per
 * {@link com.erp.modules.sales.domain.enums.PosPayoutType} (zero-filled, enum order) so refunds,
 * drawer drops and till EXPENSES each print as their own line instead of one merged "Payouts"
 * figure — a printed Z that lumps a refund together with a paid-out expense is what K8 fixes. It
 * always sums back to {@code totalPayoutsNetAmount}.
 *
 * <p><b>{@code tillName} / {@code cashierName} / {@code branchName}</b> (UAT, 2026-08): a Z-read is
 * the document a shift is signed off on, and with only {@code posTillId: "1"} and
 * {@code cashierId: "7"} on it nobody could tell whose shift it was without three lookups. The
 * labels are resolved by the same batch path {@code PosSessionDto} uses; the ids stay alongside.
 *
 * <p>The Z-read is <em>re-readable</em>: reconciling a session returns this record once, and
 * {@code GET /api/v1/pos/sessions/uid/&#123;uid&#125;/z-read} recomputes the identical record from
 * persisted data for any RECONCILED session, so the report can be reprinted or re-opened after the
 * dialog closes. Both paths build the record through the same code, so the two are identical.
 */
public record ZReadDto(
        String sessionUid,
        Long posTillId,
        String tillName,
        Long cashierId,
        String cashierName,
        Long branchId,
        String branchName,
        String openedAt,
        String closedAt,
        String reconciledAt,
        BigDecimal openingFloatAmount,
        BigDecimal totalSalesAmount,
        BigDecimal cashTenderAmount,
        BigDecimal totalPayoutsNetAmount,
        BigDecimal expectedCashAmount,
        BigDecimal countedCashAmount,
        BigDecimal varianceAmount,
        Long varianceJournalId,
        long invoiceCount,
        List<TenderSubtotalDto> tenderSubtotals,
        List<PayoutSubtotalDto> payoutSubtotals,
        /**
         * The shift's sales sections — summary, categories, departments, team members (see
         * {@link ZReadBreakdownDto}). Additive: every field above is unchanged, and a till or app
         * that does not know this field ignores it. Null only where the service runs without it.
         */
        ZReadBreakdownDto breakdown,
        /** ADR-0084 A-4: cash moved to and from the safe, and what was counted at close. */
        BigDecimal safeDropTotal,
        BigDecimal topUpTotal,
        List<PosSessionCountDto> counts,
        /** ADR-0085 A-5: tips by payment type, not in any figure above except the expected cash. */
        List<TenderSubtotalDto> tips,
        /** ADR-0085 C-2: booking deposits; like tips, those taken are only in the expected cash. */
        SessionDepositsDto deposits,
        /** ADR-0086: vouchers sold (not sales) and what vouchers and points paid. */
        SessionVouchersDto vouchers
) {

    /**
     * The same report for someone who counts blind, while the shift is not settled: without what
     * the drawer should hold, and without the takings it can be worked out from (#563 P7, owner
     * ruling 2026-12-27). Amounts carry null and lists are empty; the number of sales stays.
     */
    public ZReadDto withoutExpectedCash() {
        return new ZReadDto(sessionUid, posTillId, tillName, cashierId, cashierName, branchId,
                branchName, openedAt, closedAt, reconciledAt, openingFloatAmount, null,
                null, totalPayoutsNetAmount, null, countedCashAmount, null,
                varianceJournalId, invoiceCount, List.of(), payoutSubtotals, null,
                safeDropTotal, topUpTotal, PosSessionCountDto.blind(counts), List.of(),
                SessionDepositsDto.NONE, SessionVouchersDto.NONE);
    }

    /** The shape before the safe and the counts. */
    public ZReadDto(String sessionUid, Long posTillId, String tillName, Long cashierId,
                    String cashierName, Long branchId, String branchName, String openedAt,
                    String closedAt, String reconciledAt, BigDecimal openingFloatAmount,
                    BigDecimal totalSalesAmount, BigDecimal cashTenderAmount,
                    BigDecimal totalPayoutsNetAmount, BigDecimal expectedCashAmount,
                    BigDecimal countedCashAmount, BigDecimal varianceAmount,
                    Long varianceJournalId, long invoiceCount,
                    List<TenderSubtotalDto> tenderSubtotals,
                    List<PayoutSubtotalDto> payoutSubtotals, ZReadBreakdownDto breakdown) {
        this(sessionUid, posTillId, tillName, cashierId, cashierName, branchId, branchName,
                openedAt, closedAt, reconciledAt, openingFloatAmount, totalSalesAmount,
                cashTenderAmount, totalPayoutsNetAmount, expectedCashAmount, countedCashAmount,
                varianceAmount, varianceJournalId, invoiceCount, tenderSubtotals, payoutSubtotals,
                breakdown, BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of(),
                SessionDepositsDto.NONE, SessionVouchersDto.NONE);
    }

    /** The shape before {@code breakdown}. */
    public ZReadDto(String sessionUid, Long posTillId, String tillName, Long cashierId,
                    String cashierName, Long branchId, String branchName, String openedAt,
                    String closedAt, String reconciledAt, BigDecimal openingFloatAmount,
                    BigDecimal totalSalesAmount, BigDecimal cashTenderAmount,
                    BigDecimal totalPayoutsNetAmount, BigDecimal expectedCashAmount,
                    BigDecimal countedCashAmount, BigDecimal varianceAmount,
                    Long varianceJournalId, long invoiceCount,
                    List<TenderSubtotalDto> tenderSubtotals,
                    List<PayoutSubtotalDto> payoutSubtotals) {
        this(sessionUid, posTillId, tillName, cashierId, cashierName, branchId, branchName,
                openedAt, closedAt, reconciledAt, openingFloatAmount, totalSalesAmount,
                cashTenderAmount, totalPayoutsNetAmount, expectedCashAmount, countedCashAmount,
                varianceAmount, varianceJournalId, invoiceCount, tenderSubtotals, payoutSubtotals,
                null);
    }
}
