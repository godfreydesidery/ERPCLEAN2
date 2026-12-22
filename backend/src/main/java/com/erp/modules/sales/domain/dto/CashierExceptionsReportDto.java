package com.erp.modules.sales.domain.dto;

import com.erp.modules.reporting.domain.dto.ReportCompanyHeaderDto;
import java.math.BigDecimal;
import java.util.List;

/**
 * Cashier exceptions (G-29): the till events an owner watches for leakage — voided sales, item
 * returns, discounts, complimentary tenders, cash paid out and till over/short — per cashier, with
 * the individual events behind the totals. Amounts are in the invoice's face currency (POS sells in
 * the company's base currency).
 *
 * @param rows            one per cashier, ordered by name
 * @param totals          every cashier together ({@code cashierUid} null)
 * @param events          newest first; capped at {@code eventLimit}
 * @param eventsTruncated true when more events matched than {@code events} holds
 * @param cashiers        every cashier with an exception in the period and branch, for the picker
 */
public record CashierExceptionsReportDto(
        ReportCompanyHeaderDto       company,
        String                       fromDate,
        String                       toDate,
        String                       branchName,
        String                       cashierName,
        List<Row>                    rows,
        Row                          totals,
        List<Event>                  events,
        int                          eventLimit,
        boolean                      eventsTruncated,
        List<CashierRef>             cashiers,
        String                       generatedAt
) {

    /**
     * One cashier's exceptions. Counts are events; amounts are positive (a short till is a positive
     * {@code shortAmount}). {@code kitchenVoids} are restaurant order lines voided after they were
     * sent, attributed to the person who voided them (no price is held on the line).
     */
    public record Row(
            String     cashierUid,
            String     cashierName,
            long       voidCount,
            BigDecimal voidAmount,
            long       returnCount,
            BigDecimal returnAmount,
            long       discountCount,
            BigDecimal discountAmount,
            long       compCount,
            BigDecimal compAmount,
            long       paidOutCount,
            BigDecimal paidOutAmount,
            long       overCount,
            BigDecimal overAmount,
            long       shortCount,
            BigDecimal shortAmount,
            long       kitchenVoids
    ) {}

    /**
     * One exception.
     *
     * @param type         VOID_SALE, RETURN, DISCOUNT, COMPLIMENTARY, PAID_OUT, TILL_OVER,
     *                     TILL_SHORT or KITCHEN_VOID
     * @param reference    the sale, return or session number; for a kitchen void the product
     * @param amount       positive; null for a kitchen void (quantity in {@code quantity})
     * @param reason       as recorded (void / return / payout reason, comp reference, session note)
     * @param actorName    who did it when that is not the cashier (voided by, returned by)
     * @param authorisedBy supervisor who approved it, when recorded
     */
    public record Event(
            String     at,
            String     type,
            String     cashierName,
            String     branchName,
            String     reference,
            BigDecimal amount,
            BigDecimal quantity,
            String     reason,
            String     actorName,
            String     authorisedBy
    ) {}

    public record CashierRef(String uid, String name) {}
}
