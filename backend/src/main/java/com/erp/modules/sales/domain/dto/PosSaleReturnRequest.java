package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.PosReturnDisposition;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * Body of {@code POST /api/v1/pos/sales/uid/{invoiceUid}/returns} — return chosen items of a
 * finalised POS sale and refund them in cash from the till (ADR-0072).
 *
 * @param reason          why the goods came back; at least 3 characters, recorded on the return, the
 *                        refund payout and the audit row
 * @param authorisedByUid the uid a successful manager step-up returned ({@code POST
 *                        /api/v1/auth/verify-authority}); required unless the caller themselves hold
 *                        {@code SALES.INVOICE.VOID}. Re-verified server-side, never trusted.
 * @param lines           the sold lines being returned — each sold line at most once
 * @param sessionUid      the caller's own OPEN till session (ADR-0080). Optional: without it, or when
 *                        it is the session that sold the goods, the return is a same-shift one. It
 *                        matters only when the company allows returns on a later shift; the cash then
 *                        comes out of this session's drawer.
 */
public record PosSaleReturnRequest(
        @NotBlank @Size(min = 3, max = 255) String reason,
        @Size(max = 26) String authorisedByUid,
        @NotEmpty @Valid List<LineDto> lines,
        @Size(max = 26) String sessionUid,
        /** ADR-0086: give the money part back as a new voucher instead of cash. */
        Boolean refundAsVoucher
) {

    /** Back-compat: the money part comes back in cash. */
    public PosSaleReturnRequest(String reason, String authorisedByUid, List<LineDto> lines,
                                String sessionUid) {
        this(reason, authorisedByUid, lines, sessionUid, null);
    }

    /** Back-compat: a same-shift return (tills that predate ADR-0080). */
    public PosSaleReturnRequest(String reason, String authorisedByUid, List<LineDto> lines) {
        this(reason, authorisedByUid, lines, null, null);
    }

    /**
     * One returned line.
     *
     * @param invoiceLineUid the uid of the SOLD invoice line (from {@code GET
     *                       /sales-invoices/uid/{uid}/lines})
     * @param qty            how much to return, in the sold line's own unit; &gt; 0 and at most the
     *                       quantity not yet returned
     * @param disposition    {@code DAMAGED} moves the goods to the branch's quarantine location;
     *                       absent means {@code SELLABLE}
     */
    public record LineDto(
            @NotBlank @Size(max = 26) String invoiceLineUid,
            @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal qty,
            PosReturnDisposition disposition,
            /** ADR-0078: which units came back, when the line was sold with IMEI / serial numbers. */
            @Size(max = 500) List<String> serialNumbers
    ) {

        /** Back-compat: goods that go back on the shelf, sold without IMEI / serial numbers. */
        public LineDto(String invoiceLineUid, BigDecimal qty) {
            this(invoiceLineUid, qty, null, null);
        }

        public boolean isDamaged() {
            return disposition == PosReturnDisposition.DAMAGED;
        }
    }
}
