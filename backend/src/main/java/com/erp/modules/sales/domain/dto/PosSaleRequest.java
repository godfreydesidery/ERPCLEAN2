package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.TenderType;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * Quick-sale request via a POS session (ADR-0029 D-5).
 * Creates a DIRECT SalesInvoice tagged with the session uid and immediately finalises it.
 */
public record PosSaleRequest(
        @NotBlank String sessionUid,
        @NotNull  Long customerId,
        /**
         * Selling agent for the sale (optional, ADR-0042 D-4). <strong>The submitted value IS
         * applied</strong>: it is resolved to the agent's uid, scoped to the session's company, and
         * carried onto the created invoice — so it drives agent commission and every agent-filtered
         * sales report. An id that does not belong to the session's company is rejected as not found.
         *
         * <p>Omit it (null) to fall back to the signed-in user's own agent record; a cashier with no
         * agent record and no {@code agentId} cannot sell at all (BR-SALES-06). This field was once
         * documented as ignored while the code already honoured it — the mismatch caused a production
         * defect, so keep this note true to {@code PosSaleServiceImpl}.
         */
        Long agentId,
        @NotBlank String currency,
        @NotEmpty @Valid List<LineItem> lines,
        /**
         * Optional tenders (ADR-0042 D-3). When present, each is recorded as an invoice payment
         * (CASH / CARD / MOBILE_MONEY / CHEQUE) and their sum must cover the gross total. When absent
         * or empty, the sale is settled as a single exact CASH payment — the original behaviour.
         */
        @Valid List<PosTender> tenders,
        /** Total tendered (for receipt printing, not stored on invoice). */
        BigDecimal tenderedAmount,
        @Size(max = 500) String notes,
        /**
         * Age-verification acknowledgement (ADR-0044 D-3a, BR-11). Optional — existing clients
         * that omit this field are treated as {@code false}. When any sale line contains a product
         * with {@code restrictedKind != NONE}, either this must be {@code true} OR the cashier
         * must hold {@code POS.SALE.AGE_OVERRIDE}; otherwise the sale is rejected with 409.
         */
        Boolean ageVerified,
        /**
         * Below-cost approval acknowledgement (V93). Optional — existing clients that omit this
         * field are treated as {@code false}. Only consulted when the company's below-cost policy is
         * {@code APPROVE}: a line priced at or below cost then goes through if this is {@code true}
         * AND the cashier holds {@code SALES.BELOW_COST.OVERRIDE}; otherwise the sale is rejected
         * with 409. Passed straight through to the invoice finalise, which is where the policy is
         * enforced.
         */
        Boolean belowCostApproved,
        /**
         * When the till captured this basket (K11 stale-replay guard). Optional — clients that omit
         * it behave exactly as before.
         *
         * <p>The "unfinished sale" dialog keeps a basket on the device until it is resolved. If that
         * basket is submitted days later it would be re-priced at today's prices and taken out of
         * today's stock, silently posting an old sale into the current period. When this timestamp is
         * present and older than {@code erp.pos.sale.max-age}, the sale is refused with
         * {@code STALE_REPLAY} instead — the cashier is told to ring it again.
         *
         * <p>A value in the future is ignored (clock skew must never block a live till).
         */
        java.time.Instant capturedAt,
        /**
         * G-44 — sale on account (owner ruling 2026-12-23). Optional; absent or {@code false} keeps
         * today's rule that the tenders must cover the gross. When {@code true} the tenders may total
         * LESS than the gross (or be empty — no exact CASH payment is then added) and the unpaid rest
         * becomes an ordinary credit invoice in AR. Allowed only for a named
         * {@code CREDIT_ACCOUNT} customer who is not on hold, only through the ONLINE sale endpoint
         * (offline sync refuses it, ADR-0068), and within the customer's credit limit unless a manager
         * approves going over it ({@link #creditAuthorisedByUid}).
         */
        Boolean onAccount,
        /**
         * G-44 — the {@code authoriserUid} from a successful manager step-up
         * ({@code POST /api/v1/auth/verify-authority}, permission {@code SALES.CREDIT.OVERRIDE}) for
         * an on-account sale over the customer's credit limit. Re-verified server-side at finalise;
         * ignored when the sale is within the limit or the cashier holds the authority themselves.
         */
        @Size(max = 26) String creditAuthorisedByUid,
        /** ADR-0085 A-3: set by the server for a restaurant bill; never read from a request body. */
        @JsonIgnore List<BillExtra> billExtras,
        /** ADR-0085 C-2: the booking deposit used on this bill; set by the server, never by a request. */
        @JsonIgnore BigDecimal depositAmount,
        /** ADR-0087: what the dispenser says about the medicines; null for every other sale. */
        @Valid SaleDispensingDto dispensing,
        /**
         * ADR-0086: a client that shows offers sends the version it understands (1). Absent = today's
         * prices: no offers and no quantity prices.
         */
        Integer offersVersion,
        /** ADR-0086: the total the client showed; a different total is refused PRICE_CHANGED. */
        BigDecimal expectedTotal,
        /** ADR-0086: {@code pricedAt} of the quote; honoured for 15 minutes. */
        java.time.Instant pricedAt,
        /** ADR-0086: a discount off the whole bill. */
        @Valid BillDiscountRequest billDiscount,
        /** ADR-0086: when each line was ordered; set by the server for a restaurant bill only. */
        @JsonIgnore List<java.time.Instant> orderedAt
) {

    /** Every field a client may send. */
    public PosSaleRequest(String sessionUid, Long customerId, Long agentId, String currency,
                          List<LineItem> lines, List<PosTender> tenders,
                          BigDecimal tenderedAmount, String notes, Boolean ageVerified,
                          Boolean belowCostApproved, java.time.Instant capturedAt,
                          Boolean onAccount, String creditAuthorisedByUid) {
        this(sessionUid, customerId, agentId, currency, lines, tenders, tenderedAmount, notes,
                ageVerified, belowCostApproved, capturedAt, onAccount, creditAuthorisedByUid, null,
                null);
    }

    /** Every field up to the restaurant's server-only parts. */
    public PosSaleRequest(String sessionUid, Long customerId, Long agentId, String currency,
                          List<LineItem> lines, List<PosTender> tenders,
                          BigDecimal tenderedAmount, String notes, Boolean ageVerified,
                          Boolean belowCostApproved, java.time.Instant capturedAt,
                          Boolean onAccount, String creditAuthorisedByUid,
                          List<BillExtra> billExtras, BigDecimal depositAmount) {
        this(sessionUid, customerId, agentId, currency, lines, tenders, tenderedAmount, notes,
                ageVerified, belowCostApproved, capturedAt, onAccount, creditAuthorisedByUid,
                billExtras, depositAmount, null, null, null, null, null, null);
    }

    /** The same sale with exactly these server-only parts, which only the restaurant payment has. */
    public PosSaleRequest withServerParts(List<BillExtra> extras, BigDecimal deposit) {
        return new PosSaleRequest(sessionUid, customerId, agentId, currency, lines, tenders,
                tenderedAmount, notes, ageVerified, belowCostApproved, capturedAt, onAccount,
                creditAuthorisedByUid, extras, deposit, dispensing, offersVersion, expectedTotal, pricedAt,
                billDiscount, orderedAt);
    }

    /** The same sale, paid with exactly these tenders; everything else the till sent is kept. */
    public PosSaleRequest withTenders(List<PosTender> paid) {
        return new PosSaleRequest(sessionUid, customerId, agentId, currency, lines, paid,
                tenderedAmount, notes, ageVerified, belowCostApproved, capturedAt, onAccount,
                creditAuthorisedByUid, billExtras, depositAmount, dispensing, offersVersion,
                expectedTotal, pricedAt, billDiscount, orderedAt);
    }

    /** The same sale priced for offers as of the time each line was ordered (restaurant). */
    public PosSaleRequest withOrderTimes(List<java.time.Instant> times) {
        return new PosSaleRequest(sessionUid, customerId, agentId, currency, lines, tenders,
                tenderedAmount, notes, ageVerified, belowCostApproved, capturedAt, onAccount,
                creditAuthorisedByUid, billExtras, depositAmount, dispensing, 1, expectedTotal, pricedAt,
                billDiscount, times);
    }

    /** Back-compat: every field up to {@code capturedAt}, no sale on account (pre-G-44 callers). */
    public PosSaleRequest(String sessionUid, Long customerId, Long agentId, String currency,
                          List<LineItem> lines, List<PosTender> tenders,
                          BigDecimal tenderedAmount, String notes, Boolean ageVerified,
                          Boolean belowCostApproved, java.time.Instant capturedAt) {
        this(sessionUid, customerId, agentId, currency, lines, tenders, tenderedAmount, notes,
                ageVerified, belowCostApproved, capturedAt, null, null);
    }

    /** True when the till asked for the unpaid rest of this sale to go on the customer's account. */
    public boolean isOnAccount() {
        return Boolean.TRUE.equals(onAccount);
    }

    /** Backward-compatible constructor (no tenders, no ageVerified) — existing callers unaffected. */
    public PosSaleRequest(String sessionUid, Long customerId, Long agentId, String currency,
                          List<LineItem> lines, BigDecimal tenderedAmount, String notes) {
        this(sessionUid, customerId, agentId, currency, lines, null, tenderedAmount, notes,
                null, null, null);
    }

    /** Backward-compatible constructor (tenders, no ageVerified) — preserves ADR-0042 D-3 callers. */
    public PosSaleRequest(String sessionUid, Long customerId, Long agentId, String currency,
                          List<LineItem> lines, List<PosTender> tenders,
                          BigDecimal tenderedAmount, String notes) {
        this(sessionUid, customerId, agentId, currency, lines, tenders, tenderedAmount, notes,
                null, null, null);
    }

    /** Backward-compatible constructor (ageVerified, no below-cost approval) — ADR-0044 D-3a callers. */
    public PosSaleRequest(String sessionUid, Long customerId, Long agentId, String currency,
                          List<LineItem> lines, List<PosTender> tenders,
                          BigDecimal tenderedAmount, String notes, Boolean ageVerified) {
        this(sessionUid, customerId, agentId, currency, lines, tenders, tenderedAmount, notes,
                ageVerified, null, null);
    }

    /** Backward-compatible constructor (below-cost approval, no capturedAt) — V93 callers. */
    public PosSaleRequest(String sessionUid, Long customerId, Long agentId, String currency,
                          List<LineItem> lines, List<PosTender> tenders,
                          BigDecimal tenderedAmount, String notes, Boolean ageVerified,
                          Boolean belowCostApproved) {
        this(sessionUid, customerId, agentId, currency, lines, tenders, tenderedAmount, notes,
                ageVerified, belowCostApproved, null);
    }

    public record LineItem(
            @NotNull Long productId,
            @NotNull Long unitId,
            @NotNull @DecimalMin("0.0001") BigDecimal quantity,
            /**
             * Optional (ADR-0042 D-4). IGNORED — pricing is server-authoritative (resolved from the
             * product's price list); the submitted value has no effect. Express negotiated reductions
             * via {@code lineDiscountAmount}.
             */
            BigDecimal unitPrice,
            BigDecimal lineDiscountAmount,
            /**
             * Optional (K7). The {@code authoriserUid} from a successful manager step-up
             * ({@code POST /api/v1/auth/verify-authority}, permission {@code SALES.DISCOUNT.OVERRIDE}).
             * Per LINE, not per sale: a basket may contain one heavily discounted item and nine
             * ordinary ones, and a single sale-level flag would let the approval for the first wave
             * the rest through. Only consulted when the company's discount policy is APPROVE and the
             * line's discount exceeds the ceiling; the server re-verifies the named user's authority.
             * Existing clients omit it and are unaffected — the policy ships OFF.
             */
            @Size(max = 26) String discountAuthorisedByUid,
            /**
             * Optional (#487). The money the customer asked to spend on this line, VAT included; the
             * server works out the quantity from its own price. Older tills omit it.
             */
            BigDecimal saleAmount,
            /**
             * ADR-0078. For a product tracked by IMEI / serial number: one number per base unit. A
             * till too old to send it is refused with a message that says so. Any other product
             * omits it.
             */
            @Size(max = 500) List<String> serialNumbers,
            /** ADR-0083: the batches picked, in base units; null or empty = automatic. */
            @Valid @Size(max = 50) List<LineBatchRequest> batches,
            /** ADR-0083: the manager who allowed an expired batch, after a step-up. */
            @Size(max = 26) String expiredAuthorisedByUid
    ) {

        /** Back-compat: a till line with no batches named. */
        public LineItem(Long productId, Long unitId, BigDecimal quantity, BigDecimal unitPrice,
                        BigDecimal lineDiscountAmount, String discountAuthorisedByUid,
                        BigDecimal saleAmount, List<String> serialNumbers) {
            this(productId, unitId, quantity, unitPrice, lineDiscountAmount,
                    discountAuthorisedByUid, saleAmount, serialNumbers, null, null);
        }

        /** Back-compat: a till line with no IMEI / serial numbers. */
        public LineItem(Long productId, Long unitId, BigDecimal quantity, BigDecimal unitPrice,
                        BigDecimal lineDiscountAmount, String discountAuthorisedByUid,
                        BigDecimal saleAmount) {
            this(productId, unitId, quantity, unitPrice, lineDiscountAmount,
                    discountAuthorisedByUid, saleAmount, null);
        }

        /** Back-compat: a till line sold by quantity (pre-#487 callers). */
        public LineItem(Long productId, Long unitId, BigDecimal quantity, BigDecimal unitPrice,
                        BigDecimal lineDiscountAmount, String discountAuthorisedByUid) {
            this(productId, unitId, quantity, unitPrice, lineDiscountAmount,
                    discountAuthorisedByUid, null);
        }

        /** Back-compat: a till line with no manager authorisation attached. */
        public LineItem(Long productId, Long unitId, BigDecimal quantity,
                        BigDecimal unitPrice, BigDecimal lineDiscountAmount) {
            this(productId, unitId, quantity, unitPrice, lineDiscountAmount, null);
        }
    }

    /**
     * A single POS tender (ADR-0042 D-3). The optional instrument fields mirror
     * {@code AddPaymentRequest} (ADR-0041 D3) — populate the one relevant to the tender type.
     */
    public record PosTender(
            @NotNull TenderType tenderType,
            @NotNull @DecimalMin("0.0001") BigDecimal amount,
            String reference,
            Long cashBankAccountId,
            Long chequeId,
            String mobileMoneyRef,
            String cardRef,
            /** COMPLIMENTARY only: the manager's step-up {@code authoriserUid}. */
            @jakarta.validation.constraints.Size(max = 26) String authorisedByUid,
            /** VOUCHER only: the code the customer holds (ADR-0086). Never stored or logged. */
            @jakarta.validation.constraints.Size(max = 40) String voucherCode
    ) {

        /** Back-compat: a tender with no complimentary approval. */
        public PosTender(TenderType tenderType, BigDecimal amount, String reference,
                         Long cashBankAccountId, Long chequeId, String mobileMoneyRef,
                         String cardRef) {
            this(tenderType, amount, reference, cashBankAccountId, chequeId, mobileMoneyRef,
                    cardRef, null, null);
        }

        /** Back-compat: a tender that is not a voucher. */
        public PosTender(TenderType tenderType, BigDecimal amount, String reference,
                         Long cashBankAccountId, Long chequeId, String mobileMoneyRef,
                         String cardRef, String authorisedByUid) {
            this(tenderType, amount, reference, cashBankAccountId, chequeId, mobileMoneyRef,
                    cardRef, authorisedByUid, null);
        }

        /** A voucher code is as good as cash, so it never reaches a log. */
        @Override
        public String toString() {
            return "PosTender[tenderType=" + tenderType + ", amount=" + amount + "]";
        }
    }
}
