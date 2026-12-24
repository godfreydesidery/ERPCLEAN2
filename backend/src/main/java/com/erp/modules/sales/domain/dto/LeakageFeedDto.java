package com.erp.modules.sales.domain.dto;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import java.math.BigDecimal;
import java.util.List;

/**
 * Leakage feed (G-29): one newest-first list of every event an owner watches for leakage — the till
 * exceptions of the cashier exceptions report (voids, returns, discounts, comps, paid-outs, till
 * over/short, kitchen voids) plus product price and cost changes and stock written off by negative
 * adjustments. Read-only, derived from existing records.
 *
 * @param scope           what the read covers: "All branches", a branch name or the caller's
 *                        branches
 * @param type            the type filter, or null for every type
 * @param totals          per type: how many events and their value, over the whole period (not
 *                        capped by {@code eventLimit}); only types that occurred, in feed order
 * @param events          newest first; capped at {@code eventLimit}
 * @param eventsTruncated true when more events matched than {@code events} holds
 */
public record LeakageFeedDto(
        ReportCompanyHeaderDto company,
        String                 fromDate,
        String                 toDate,
        String                 scope,
        String                 type,
        List<TypeTotal>        totals,
        List<Event>            events,
        int                    eventLimit,
        boolean                eventsTruncated,
        String                 generatedAt
) {

    /**
     * One type's events in the period. {@code amount} is null for price and cost changes, where a
     * sum of new prices means nothing.
     */
    public record TypeTotal(String type, long count, BigDecimal amount) {}

    /**
     * One event.
     *
     * @param type           VOID_SALE, RETURN, DISCOUNT, COMPLIMENTARY, PAID_OUT, TILL_OVER,
     *                       TILL_SHORT, KITCHEN_VOID, PRICE_CHANGE, COST_CHANGE or STOCK_WRITE_OFF
     * @param personName     who it is counted against: the till's cashier for a till event, else
     *                       the person who made the change
     * @param branchName     the branch; "All branches" for a company-wide price or cost change
     * @param reference      the sale, return or session number; the product (and price list) for a
     *                       price, cost or stock line
     * @param amount         positive value: what was voided, refunded, discounted, given away, paid
     *                       out, over/short or written off (at cost); the NEW price or cost for a
     *                       change (null when it was removed); null for a kitchen void
     * @param previousAmount the price or cost before a change; null for every other type
     * @param quantity       units voided in the kitchen or written off; null otherwise
     * @param reason         as recorded (void / return / payout / adjustment reason, note)
     * @param actorName      who did it when that is not {@code personName}
     * @param authorisedBy   supervisor who approved it, when recorded
     */
    public record Event(
            String     at,
            String     type,
            String     personName,
            String     branchName,
            String     reference,
            BigDecimal amount,
            BigDecimal previousAmount,
            BigDecimal quantity,
            String     reason,
            String     actorName,
            String     authorisedBy
    ) {}
}
