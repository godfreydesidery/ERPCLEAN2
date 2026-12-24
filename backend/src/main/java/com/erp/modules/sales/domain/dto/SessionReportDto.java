package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.PosSessionStatus;
import java.math.BigDecimal;
import java.util.List;

/**
 * Everything that happened in one POS session, for the Session Report (web, export, POS reprint).
 *
 * <p>Built on the session's Z-read ({@link #zRead}) so every figure here agrees with the printed
 * slip: the summary, payment types, cash, payouts, departments and categories are the Z-read's own.
 * Added on top: the items sold, the waiter rows, and the bills still open at the branch when the
 * session closed. A sale belongs to the session in which it was PAID (that is where the money was
 * taken); items, waiters and departments are net of the item returns recorded in the session, the
 * Z-read's basis, so each list sums to the session's sales.
 *
 * <p>Available in every status. For a session that is not yet reconciled the cash count and
 * variance are empty, and {@link #provisional} is true — the figures can still change.
 */
public record SessionReportDto(
        String sessionUid,
        String sessionNumber,
        PosSessionStatus status,
        String branchName,
        String tillName,
        String cashierName,
        String openedAt,
        String closedAt,
        String reconciledAt,
        /** True until the session is reconciled: sales may still be added, the cash is not counted. */
        boolean provisional,
        ZReadDto zRead,
        List<Item> items,
        List<Waiter> waiters,
        OpenBills openBills,
        /** ADR-0076 D-6: late synced sales posted into this shift; null when none. */
        LateSyncedSalesDto lateSyncedSales
) {

    /** Shape before ADR-0076 (no late synced sales) — kept so existing callers compile unchanged. */
    public SessionReportDto(String sessionUid, String sessionNumber, PosSessionStatus status,
                            String branchName, String tillName, String cashierName,
                            String openedAt, String closedAt, String reconciledAt,
                            boolean provisional, ZReadDto zRead, List<Item> items,
                            List<Waiter> waiters, OpenBills openBills) {
        this(sessionUid, sessionNumber, status, branchName, tillName, cashierName, openedAt,
                closedAt, reconciledAt, provisional, zRead, items, waiters, openBills, null);
    }

    /** One item sold in the session (sold − returned), by item and unit, largest amount first. */
    public record Item(String productCode, String productName, String unitName,
                       BigDecimal quantity, BigDecimal amount) {}

    /**
     * One waiter (the person who served the bill; the cashier for a counter sale): sales, bills,
     * average bill, guests, complimentary given on their bills, and items voided on their bills.
     */
    public record Waiter(String name, BigDecimal amount, long bills, BigDecimal averageBill,
                         long guests, BigDecimal complimentary, BigDecimal voidedItems) {}

    /**
     * Table orders at the session's branch that were still open (not paid, not cancelled) when the
     * session closed — or now, while it is open. Informational: they are NOT in the session's sales.
     * {@code billedAmount} sums the bills printed by then; an order not yet billed has no amount.
     */
    public record OpenBills(String asAt, long count, BigDecimal billedAmount, List<OpenBill> bills) {}

    /** {@code state} is the order's state at {@code asAt}: OPEN or BILLED. */
    public record OpenBill(String orderNumber, String table, String waiter, String openedAt,
                           String state, BigDecimal billedAmount) {}
}
