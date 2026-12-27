package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * X-read: mid-session sales summary without closing the session (ADR-0029 D-5).
 *
 * <p>{@code totalSalesAmount} is gross turnover across every tender type — a reporting figure
 * only. {@code cashTenderAmount} is the net CASH tender actually retained in the drawer (change
 * netted, BR-SALES-07) — this, not {@code totalSalesAmount}, feeds {@code expectedCashAmount}.
 * {@code tenderSubtotals} breaks turnover down per tender type for the cashier/manager to see at
 * a glance why "sales" and "cash" can legitimately differ.
 *
 * <p>{@code payoutSubtotals} does the same for {@code totalPayoutsNetAmount}: one row per
 * {@link com.erp.modules.sales.domain.enums.PosPayoutType} (zero-filled, enum order) so refunds,
 * drawer drops and till EXPENSES each print as their own line rather than one merged figure. It
 * always sums back to {@code totalPayoutsNetAmount}.
 *
 * <p><b>{@code tillName} / {@code cashierName} / {@code branchName}</b> (UAT, 2026-08): the same
 * labels the Z-read carries, for the same reason — a mid-shift snapshot that names only
 * {@code posTillId: "1"} cannot be read at a glance. Kept identical to the Z-read so the two
 * reports of one shift never describe it differently.
 *
 * <p>An X-read is a mid-shift, NON-resetting read and may be taken on an OPEN or a CLOSED session
 * — a shift that has ended can still be re-examined. Once the session is RECONCILED the Z-read is
 * the authoritative report.
 */
public record XReadDto(
        String sessionUid,
        Long posTillId,
        String tillName,
        Long cashierId,
        String cashierName,
        Long branchId,
        String branchName,
        String openedAt,
        BigDecimal openingFloatAmount,
        BigDecimal totalSalesAmount,
        BigDecimal cashTenderAmount,
        BigDecimal totalPayoutsNetAmount,
        BigDecimal expectedCashAmount,
        long invoiceCount,
        List<TenderSubtotalDto> tenderSubtotals,
        List<PayoutSubtotalDto> payoutSubtotals,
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
     * The same report for someone who counts blind (POS-04): without {@code expectedCashAmount},
     * and without the takings it can be worked out from (#563 P7, owner ruling 2026-12-27) - total
     * sales, cash taken, the payment types, tips, booking deposits and vouchers. The fields stay in
     * the payload - older clients parse them - but the amounts carry null and the lists are empty.
     */
    public XReadDto withoutExpectedCash() {
        return new XReadDto(sessionUid, posTillId, tillName, cashierId, cashierName, branchId,
                branchName, openedAt, openingFloatAmount, null, null,
                totalPayoutsNetAmount, null, invoiceCount, List.of(), payoutSubtotals,
                safeDropTotal, topUpTotal, PosSessionCountDto.blind(counts), List.of(),
                SessionDepositsDto.NONE, SessionVouchersDto.NONE);
    }
}
