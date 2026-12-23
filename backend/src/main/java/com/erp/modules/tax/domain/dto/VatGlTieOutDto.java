package com.erp.modules.tax.domain.dto;

import com.erp.modules.tax.domain.enums.VatReturnStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * G-20 / INT-G18 / BR-VAT-08: a VAT return tied out to the ledger — the return's output VAT
 * against the period's movement on the VAT Payable control account, its input VAT against the
 * movement on VAT Input, the difference, and the items that explain it. Read-only.
 *
 * <p>GL movement = postings dated in the return's period, excluding the VAT filing settlement
 * journals themselves (those clear the accounts; they are not VAT charged or claimed).
 *
 * @param figuresAsOf when the return's figures were last computed — for a DRAFT, documents entered
 *                    since then show as an unexplained difference until it is recomputed
 */
public record VatGlTieOutDto(
        String returnNumber,
        VatReturnStatus status,
        LocalDate periodStart,
        LocalDate periodEnd,
        Instant figuresAsOf,
        Side output,
        Side input
) {
    /**
     * One side of the return (output or input) against its control account.
     *
     * @param returnVat   the return's figure (output VAT or input VAT)
     * @param glMovement  the control account's net movement in the period, on the return's sign
     *                    (credits for VAT Payable, debits for VAT Input)
     * @param difference  returnVat − glMovement
     * @param items       what explains the difference; each amount is its effect on the difference
     * @param unexplained difference − Σ item amounts (zero when the side ties out)
     */
    public record Side(
            String accountCode,
            String accountName,
            BigDecimal returnVat,
            BigDecimal glMovement,
            BigDecimal difference,
            List<Item> items,
            BigDecimal unexplained
    ) {}

    /**
     * One reconciling item.
     *
     * @param kind      PRIOR_PERIOD_ON_RETURN — a document from an earlier month carried on this
     *                  return (its ledger posting is in its own month);
     *                  ENTERED_AFTER_FILING — a document dated in this period but entered after the
     *                  return was filed (in the ledger here, carried on a later return);
     *                  OTHER_GL_ENTRY — a journal on the control account from a source that is not
     *                  a VAT document (a manual journal, an opening balance)
     * @param date      the document date or the journal's posting date
     * @param reference the document number, or the journal's batch number
     * @param description party / document type, or the journal description
     * @param journalUid the journal's uid for an OTHER_GL_ENTRY (to open it), otherwise null
     * @param amount    the item's effect on the difference (return − ledger)
     */
    public record Item(
            String kind,
            LocalDate date,
            String reference,
            String description,
            String journalUid,
            BigDecimal amount
    ) {}
}
