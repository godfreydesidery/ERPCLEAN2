package com.erp.modules.sales.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * Takes payment for an order (ADR-0065 D-8): the order becomes an ordinary POS sale on
 * {@code sessionUid}, in one transaction. Fields mirror {@link PosSaleRequest} and mean the same.
 *
 * <p>{@code expectedTotal} is the total the customer was shown. If the server's price now differs
 * the payment is refused ({@code PRICE_CHANGED}) and nothing is posted — print the bill again.
 * Null compares against the last printed bill instead (no check when none was printed).
 *
 * <p>Optional order discount: {@code discountPercent} or {@code discountAmount}, applied as line
 * discounts under the company's discount ceiling; quote first and send the quoted gross.
 */
public record PayRestaurantOrderRequest(
        @NotBlank String sessionUid,
        Long customerId,
        @NotBlank @Size(max = 3) String currency,
        @Valid List<PosSaleRequest.PosTender> tenders,
        BigDecimal tenderedAmount,
        BigDecimal expectedTotal,
        Boolean ageVerified,
        Boolean belowCostApproved,
        @DecimalMin("0") @DecimalMax("100") BigDecimal discountPercent,
        @DecimalMin("0") BigDecimal discountAmount,
        @Size(max = 26) String discountAuthorisedByUid,
        /**
         * G-44 — charge the unpaid rest of the bill to the customer's account. Same meaning and same
         * rules as {@link PosSaleRequest#onAccount()}: a named credit-account customer not on hold,
         * online only, within the credit limit unless {@code creditAuthorisedByUid} carries a
         * manager's approval.
         */
        Boolean onAccount,
        /** G-44 — manager step-up for {@code SALES.CREDIT.OVERRIDE}; see {@link PosSaleRequest}. */
        @Size(max = 26) String creditAuthorisedByUid,
        /** ADR-0083 — manager who allows the expired items on this bill ({@code SALES.EXPIRED.OVERRIDE}). */
        @Size(max = 26) String expiredAuthorisedByUid,
        /**
         * ADR-0085 A-5 — tips for the waiter, on top of the bill. Never include them in
         * {@code tenders} or {@code tenderedAmount}: change is worked out on the bill alone.
         */
        @Valid List<RestaurantTipRequest> tips,
        /**
         * ADR-0085 C-2 — true puts the deposit of the order's booking on the bill, as much as the
         * bill needs. {@code tenders} then cover only the rest: an empty list says nothing more was
         * paid, and none at all means the rest in exact cash.
         */
        Boolean useDeposit
) {

    /** Back-compat: a payment that uses no deposit. */
    public PayRestaurantOrderRequest(String sessionUid, Long customerId, String currency,
                                     List<PosSaleRequest.PosTender> tenders, BigDecimal tenderedAmount,
                                     BigDecimal expectedTotal, Boolean ageVerified,
                                     Boolean belowCostApproved, BigDecimal discountPercent,
                                     BigDecimal discountAmount, String discountAuthorisedByUid,
                                     Boolean onAccount, String creditAuthorisedByUid,
                                     String expiredAuthorisedByUid, List<RestaurantTipRequest> tips) {
        this(sessionUid, customerId, currency, tenders, tenderedAmount, expectedTotal, ageVerified,
                belowCostApproved, discountPercent, discountAmount, discountAuthorisedByUid,
                onAccount, creditAuthorisedByUid, expiredAuthorisedByUid, tips, null);
    }

    /** Back-compat: a payment with no tips. */
    public PayRestaurantOrderRequest(String sessionUid, Long customerId, String currency,
                                     List<PosSaleRequest.PosTender> tenders, BigDecimal tenderedAmount,
                                     BigDecimal expectedTotal, Boolean ageVerified,
                                     Boolean belowCostApproved, BigDecimal discountPercent,
                                     BigDecimal discountAmount, String discountAuthorisedByUid,
                                     Boolean onAccount, String creditAuthorisedByUid,
                                     String expiredAuthorisedByUid) {
        this(sessionUid, customerId, currency, tenders, tenderedAmount, expectedTotal, ageVerified,
                belowCostApproved, discountPercent, discountAmount, discountAuthorisedByUid,
                onAccount, creditAuthorisedByUid, expiredAuthorisedByUid, null, null);
    }

    /** Back-compat: a payment predating batches. */
    public PayRestaurantOrderRequest(String sessionUid, Long customerId, String currency,
                                     List<PosSaleRequest.PosTender> tenders, BigDecimal tenderedAmount,
                                     BigDecimal expectedTotal, Boolean ageVerified,
                                     Boolean belowCostApproved, BigDecimal discountPercent,
                                     BigDecimal discountAmount, String discountAuthorisedByUid,
                                     Boolean onAccount, String creditAuthorisedByUid) {
        this(sessionUid, customerId, currency, tenders, tenderedAmount, expectedTotal, ageVerified,
                belowCostApproved, discountPercent, discountAmount, discountAuthorisedByUid,
                onAccount, creditAuthorisedByUid, null);
    }

    /** Back-compat: a payment with an order discount but nothing on account (pre-G-44). */
    public PayRestaurantOrderRequest(String sessionUid, Long customerId, String currency,
                                     List<PosSaleRequest.PosTender> tenders, BigDecimal tenderedAmount,
                                     BigDecimal expectedTotal, Boolean ageVerified,
                                     Boolean belowCostApproved, BigDecimal discountPercent,
                                     BigDecimal discountAmount, String discountAuthorisedByUid) {
        this(sessionUid, customerId, currency, tenders, tenderedAmount, expectedTotal, ageVerified,
                belowCostApproved, discountPercent, discountAmount, discountAuthorisedByUid,
                null, null);
    }

    /** Back-compat: a payment with no order discount. */
    public PayRestaurantOrderRequest(String sessionUid, Long customerId, String currency,
                                     List<PosSaleRequest.PosTender> tenders, BigDecimal tenderedAmount,
                                     BigDecimal expectedTotal, Boolean ageVerified,
                                     Boolean belowCostApproved) {
        this(sessionUid, customerId, currency, tenders, tenderedAmount, expectedTotal, ageVerified,
                belowCostApproved, null, null, null);
    }
}
