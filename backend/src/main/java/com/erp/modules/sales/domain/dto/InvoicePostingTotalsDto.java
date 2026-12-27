package com.erp.modules.sales.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The monetary facts GL's SalesPostingHandler and AR's ArSalePostedHandler need when
 * re-reading a finalised invoice (ADR-0013 D-6/D-12, ADR-0014 D-10).
 * Sales-owned DTO; GL and AR import this, never a Sales entity (NFR-AR-06).
 *
 * <p>isCashSale: derives from customer_kind (CASH_WALK_IN=true) or paid-in-full for credit
 * customers (ADR-0014 D-10). When false, GL DRs ACCOUNTS_RECEIVABLE and AR creates an open item.
 *
 * <p>outstandingAmount: the unpaid residual (gross − Σ payments). For a fully-unpaid credit sale
 * this equals grossTotalAmount. AR uses this as the open item amount (D-10).
 *
 * <p>ADR-0025 D-6: {@code costCentreValueId} and {@code departmentValueId} are the invoice's
 * header-level dimension defaults (scalar ids, nullable — null = untagged). SalesPostingHandler
 * stamps the revenue LineDrafts with these ids.
 *
 * <p>ADR-0036 D-4 (fix): {@code fxRate}, {@code baseGrossTotalAmount}, {@code rateAt} carry the
 * immutable FX triple stamped at finalise on {@code sales_invoices}. ArSalePostedHandler uses
 * them to stamp the AR open item so realized FX (I-3) and revaluation (I-4) are computed at the
 * ORIGINAL invoice rate, not the default rate=1.
 */
public record InvoicePostingTotalsDto(
        String invoiceUid,
        String status,
        String currency,
        Long customerId,
        boolean isCashSale,
        BigDecimal netTotalAmount,
        BigDecimal vatTotalAmount,
        BigDecimal grossTotalAmount,
        Instant finalisedAt,
        /** Unpaid residual at finalise — the AR open-item amount (ADR-0014 D-10). */
        BigDecimal outstandingAmount,
        // --- cost-centre (ADR-0025 D-6) ---
        /** Cost Centre dimension default id (nullable — untagged when null). */
        Long costCentreValueId,
        /** Department dimension default id (nullable — untagged when null). */
        Long departmentValueId,
        // --- projects (ADR-0033 D-4c) ---
        /** Project id (nullable — untagged when null). Threaded onto the revenue GL leg. */
        Long projectId,
        /** Project task id (nullable). */
        Long projectTaskId,
        // --- ADR-0036 D-4 FX triple (fix: was missing, causing I-3/I-4 violations) ---
        /**
         * The rate at which this invoice was stamped at finalise (sales_invoices.fx_rate).
         * ONE for base-currency invoices (identity path). Null-safe: treat null as ONE.
         */
        BigDecimal fxRate,
        /**
         * Gross total in company base currency (sales_invoices.base_gross_total_amount).
         * Null for legacy pre-FX rows where the column was not yet populated.
         */
        BigDecimal baseGrossTotalAmount,
        /**
         * Instant when rate was stamped (sales_invoices.rate_at). Null for legacy rows.
         */
        Instant rateAt,
        /**
         * ADR-0041 D1 — the payment_terms_id stamped on the invoice at finalise (override or customer
         * default; nullable). Exposed so the AR consumer can derive the open-item due date from the
         * SAME term the invoice carries, honouring a direct-SI payment-terms override.
         */
        Long paymentTermsId,
        /** ADR-0085 A-4: the part of the net that is service charge; null when there is none. */
        BigDecimal serviceChargeNetAmount,
        /** The number printed on the invoice, for the journal's description. Null when not known. */
        String invoiceNumber
) {

    /** An invoice without a service charge. */
    public InvoicePostingTotalsDto(String invoiceUid, String status, String currency,
                                   Long customerId, boolean isCashSale, BigDecimal netTotalAmount,
                                   BigDecimal vatTotalAmount, BigDecimal grossTotalAmount,
                                   Instant finalisedAt, BigDecimal outstandingAmount,
                                   Long costCentreValueId, Long departmentValueId, Long projectId,
                                   Long projectTaskId, BigDecimal fxRate,
                                   BigDecimal baseGrossTotalAmount, Instant rateAt,
                                   Long paymentTermsId) {
        this(invoiceUid, status, currency, customerId, isCashSale, netTotalAmount, vatTotalAmount,
                grossTotalAmount, finalisedAt, outstandingAmount, costCentreValueId,
                departmentValueId, projectId, projectTaskId, fxRate, baseGrossTotalAmount, rateAt,
                paymentTermsId, null, null);
    }
}
