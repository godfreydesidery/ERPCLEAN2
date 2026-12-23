package com.erp.modules.tax.domain.dto;

import com.erp.modules.tax.domain.enums.VatReturnStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * G-20 / F-17 / TZ-G11: the prior-period documents of a VAT return — documents dated in a month
 * whose return was already FILED when they were entered (a back-dated credit note, a bill keyed or
 * matched after filing, an offline sale synced late). Such a document is carried by the next return
 * filed after it was entered, as a prior-period line that keeps its original date; it is never lost
 * and never counted twice.
 *
 * <p>Derived at read time, never stored: the same derivation feeds the return's totals when it is
 * computed, so {@code outputVat} / {@code inputVat} here are the parts of the return's output and
 * input VAT that came from earlier months.
 *
 * @param carried      false for a return filed before prior-period carry existed — it carried
 *                     nothing, and its lines are empty
 * @param outputVat    Σ VAT of the OUTPUT lines (credit notes negative), base currency
 * @param inputVat     Σ VAT of the INPUT lines (debit notes negative), base currency
 * @param lines        the documents this return carries
 * @param notCarried   documents dated in filed months that were entered before the previous return
 *                     was filed — returns filed before prior-period carry existed never took them.
 *                     Listed for review only (they may already have been corrected with a manual
 *                     adjustment); they are NOT in this return's totals. Empty unless the previous
 *                     return predates the carry.
 */
public record VatPriorPeriodDto(
        String returnNumber,
        VatReturnStatus status,
        boolean carried,
        BigDecimal outputVat,
        BigDecimal inputVat,
        List<Line> lines,
        List<Line> notCarried
) {
    /**
     * One prior-period document.
     *
     * @param side           OUTPUT (sales side) or INPUT (purchases side)
     * @param documentType   INVOICE, CREDIT_NOTE (output); BILL, DEBIT_NOTE, CASH_EXPENSE (input)
     * @param originalDate   the document's own tax date — the month it belongs to
     * @param originalReturn the number of the FILED return of that month, which did not include it
     * @param enteredOn      when it was entered (for a bill: when it was matched and posted)
     * @param documentNumber our number; for a bill, the SUPPLIER's tax invoice number
     * @param ourReference   for a bill, our bill number; otherwise null
     * @param net            base-currency net, signed like {@code vat}
     * @param vat            base-currency VAT; credit and debit notes are negative
     */
    public record Line(
            String side,
            String documentType,
            LocalDate originalDate,
            String originalReturn,
            LocalDate enteredOn,
            String documentNumber,
            String ourReference,
            String partyName,
            String tin,
            String vrn,
            BigDecimal net,
            BigDecimal vat
    ) {}
}
