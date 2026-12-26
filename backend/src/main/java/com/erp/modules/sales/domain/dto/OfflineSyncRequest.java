package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.OfflinePeriodReason;
import com.erp.modules.sales.domain.enums.RestaurantOrderType;
import com.erp.modules.sales.domain.enums.TenderType;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * What a till uploads when it reaches the server after selling offline (ADR-0068 D-5). One batch
 * per call: the shifts it opened offline, the sales it rang, and its offline periods. Every item
 * carries the till's own key, so sending the same batch twice changes nothing.
 */
public record OfflineSyncRequest(
        @NotBlank String tillUid,
        @Valid @Size(max = 20) List<OfflineSession> sessions,
        @Valid @Size(max = 200) List<OfflineSale> sales,
        @Valid @Size(max = 50) List<OfflinePeriod> periods,
        /** ADR-0085 D-6: restaurant orders the main till took or added to; absent on older tills. */
        @Valid @Size(max = 200) List<OfflineRestaurantOrder> restaurantOrders
) {

    /** Back-compat: a till with no restaurant orders. */
    public OfflineSyncRequest(String tillUid, List<OfflineSession> sessions,
                              List<OfflineSale> sales, List<OfflinePeriod> periods) {
        this(tillUid, sessions, sales, periods, null);
    }

    /** A shift the till opened while offline (D-4). */
    public record OfflineSession(
            @NotBlank @Size(max = 64) String clientKey,
            @NotNull Instant openedAt,
            @NotNull @PositiveOrZero BigDecimal openingFloatAmount
    ) {}

    /**
     * One offline sale exactly as the till rang it. It belongs to an existing shift
     * ({@code sessionUid}) or to a shift opened offline in this batch or an earlier one
     * ({@code sessionClientKey}) — exactly one of the two.
     */
    public record OfflineSale(
            @NotBlank @Size(max = 80) String idempotencyKey,
            @NotBlank @Size(max = 40) String offlineNumber,
            @NotNull Instant soldAt,
            @Size(max = 26) String sessionUid,
            @Size(max = 64) String sessionClientKey,
            @NotNull Long customerId,
            @NotBlank String currency,
            @NotEmpty @Valid List<Line> lines,
            @NotEmpty @Valid List<Tender> tenders,
            /** The total the till showed the customer; compared, never trusted, at sync. */
            @NotNull BigDecimal grossTotal,
            Boolean ageVerified,
            @Size(max = 500) String notes,
            /**
             * Who rang the sale on the till (offline sign-in, D-7). Recorded in the audit trail; the
             * invoice itself is created by the user who syncs. Optional — absent on older tills.
             */
            @Size(max = 26) String rungByUid,
            /** ADR-0085 D-6: set when the sale pays a restaurant order. */
            @JsonInclude(JsonInclude.Include.NON_NULL)
            @Valid OfflineRestaurant restaurant,
            // ADR-0087: a prescription typed at the till; unvalidated, a sale is never refused.
            @JsonInclude(JsonInclude.Include.NON_NULL)
            OfflinePrescriptionDto prescription
    ) {
        public OfflineSale(String idempotencyKey, String offlineNumber, Instant soldAt,
                           String sessionUid, String sessionClientKey, Long customerId,
                           String currency, List<Line> lines, List<Tender> tenders,
                           BigDecimal grossTotal, Boolean ageVerified, String notes,
                           String rungByUid, OfflineRestaurant restaurant) {
            this(idempotencyKey, offlineNumber, soldAt, sessionUid, sessionClientKey, customerId,
                    currency, lines, tenders, grossTotal, ageVerified, notes, rungByUid,
                    restaurant, null);
        }

        /** Back-compat: a shop sale. */
        public OfflineSale(String idempotencyKey, String offlineNumber, Instant soldAt,
                           String sessionUid, String sessionClientKey, Long customerId,
                           String currency, List<Line> lines, List<Tender> tenders,
                           BigDecimal grossTotal, Boolean ageVerified, String notes,
                           String rungByUid) {
            this(idempotencyKey, offlineNumber, soldAt, sessionUid, sessionClientKey, customerId,
                    currency, lines, tenders, grossTotal, ageVerified, notes, rungByUid, null);
        }

        /** Back-compat: a till that does not send who rang the sale. */
        public OfflineSale(String idempotencyKey, String offlineNumber, Instant soldAt,
                           String sessionUid, String sessionClientKey, Long customerId,
                           String currency, List<Line> lines, List<Tender> tenders,
                           BigDecimal grossTotal, Boolean ageVerified, String notes) {
            this(idempotencyKey, offlineNumber, soldAt, sessionUid, sessionClientKey, customerId,
                    currency, lines, tenders, grossTotal, ageVerified, notes, null, null);
        }

        /** This sale with its lines replaced (a manager entered IMEI / serial numbers). */
        public OfflineSale withLines(List<Line> replaced) {
            return new OfflineSale(idempotencyKey, offlineNumber, soldAt, sessionUid,
                    sessionClientKey, customerId, currency, replaced, tenders, grossTotal,
                    ageVerified, notes, rungByUid, restaurant, prescription);
        }
    }

    /**
     * The restaurant part of a sale (ADR-0085 D-6). The sale's {@code lines} are the food only, its
     * {@code grossTotal} includes the service charge, and tips are outside its {@code tenders}.
     *
     * @param lines what the guest was billed for, by order line
     */
    public record OfflineRestaurant(
            @NotBlank @Size(max = 64) String clientKey,
            @Size(max = 26) String orderUid,
            @Valid @Size(max = 500) List<BilledLine> lines,
            @PositiveOrZero BigDecimal serviceChargePercent,
            @PositiveOrZero BigDecimal serviceChargeAmount,
            @Valid @Size(max = 10) List<OfflineTip> tips
    ) {}

    /** How much of one order line was on the bill. */
    public record BilledLine(
            @NotBlank @Size(max = 26) String uid,
            @NotNull @DecimalMin("0.0001") BigDecimal quantity
    ) {}

    public record OfflineTip(
            @NotNull TenderType tenderType,
            @NotNull @DecimalMin("0.01") @Digits(integer = 15, fraction = 2) BigDecimal amount,
            @Size(max = 80) String reference
    ) {}

    /** A restaurant order opened, or added to, without internet (ADR-0085 D-6). */
    public record OfflineRestaurantOrder(
            @NotBlank @Size(max = 64) String clientKey,
            /** Set when the order was already on the server before the outage. */
            @Size(max = 26) String orderUid,
            @Size(max = 40) String offlineNumber,
            RestaurantOrderType orderType,
            @Size(max = 26) String tableUid,
            @Positive Short guestCount,
            @Size(max = 120) String customerName,
            @Size(max = 500) String notes,
            @NotNull Instant openedAt,
            @Size(max = 26) String waiterUid,
            Boolean waiterUnconfirmed,
            Instant billedAt,
            BigDecimal billedTotal,
            @Valid @Size(max = 500) List<OfflineOrderLine> lines
    ) {}

    /** One item added without internet. {@code sentAt} set = the till printed its slip itself. */
    public record OfflineOrderLine(
            @NotBlank @Pattern(regexp = "[0-9A-Za-z]{26}") String uid,
            @Size(max = 26) String parentUid,
            @NotNull Long productId,
            @NotNull Long unitId,
            @NotNull @DecimalMin("0.0001") BigDecimal quantity,
            @Size(max = 200) String note,
            @Positive Short course,
            Boolean held,
            @NotNull Instant addedAt,
            Instant sentAt,
            Short round,
            @Size(max = 26) String sentByUid
    ) {}

    /** A line at the price the till charged and that price's VAT stance. */
    public record Line(
            @NotNull Long productId,
            @NotNull Long unitId,
            @NotNull @DecimalMin("0.0001") BigDecimal quantity,
            @NotNull @DecimalMin("0.0001") BigDecimal unitPrice,
            @NotNull Boolean priceInclusive,
            /** Optional (#487): the money asked for, VAT included, when the line was sold by amount. */
            BigDecimal saleAmount,
            /**
             * ADR-0078: the IMEI / serial numbers a manager enters when posting a held sale. Tills
             * never send them: a tracked item cannot be sold offline.
             */
            @JsonInclude(JsonInclude.Include.NON_EMPTY)
            @Size(max = 500) List<String> serialNumbers,
            /** ADR-0086: the single-item offer the till applied; {@code unitPrice} stays the list price. */
            @JsonInclude(JsonInclude.Include.NON_NULL)
            @Size(max = 26) String offerUid,
            /** ADR-0086: what that offer took off this line, in the price's VAT basis. */
            @JsonInclude(JsonInclude.Include.NON_NULL)
            @PositiveOrZero BigDecimal offerDiscount
    ) {

        /** Back-compat: a line with no offer. */
        public Line(Long productId, Long unitId, BigDecimal quantity, BigDecimal unitPrice,
                    Boolean priceInclusive, BigDecimal saleAmount, List<String> serialNumbers) {
            this(productId, unitId, quantity, unitPrice, priceInclusive, saleAmount, serialNumbers,
                    null, null);
        }

        /** Back-compat: a line as every till sends it. */
        public Line(Long productId, Long unitId, BigDecimal quantity, BigDecimal unitPrice,
                    Boolean priceInclusive, BigDecimal saleAmount) {
            this(productId, unitId, quantity, unitPrice, priceInclusive, saleAmount, null);
        }

        /** This line with the numbers a manager entered. */
        public Line withSerialNumbers(List<String> numbers) {
            return new Line(productId, unitId, quantity, unitPrice, priceInclusive, saleAmount,
                    numbers, offerUid, offerDiscount);
        }

        /** Back-compat: a line sold by quantity. */
        public Line(Long productId, Long unitId, BigDecimal quantity, BigDecimal unitPrice,
                    Boolean priceInclusive) {
            this(productId, unitId, quantity, unitPrice, priceInclusive, null);
        }
    }

    /** Cash, mobile money or card only (D-3); mobile money and card need their reference. */
    public record Tender(
            @NotNull TenderType tenderType,
            @NotNull @DecimalMin("0.0001") BigDecimal amount,
            @Size(max = 80) String reference
    ) {}

    /** A stretch of time the till sold offline (D-1, D-8). */
    public record OfflinePeriod(
            @NotBlank @Size(max = 64) String clientKey,
            @NotNull OfflinePeriodReason reason,
            /** Who switched: the manager for MANUAL; absent means the signed-in user (UNREACHABLE). */
            @Size(max = 26) String switchedByUid,
            @NotNull Instant startedAt,
            Instant endedAt,
            @PositiveOrZero int salesCount,
            @Size(max = 26) String sessionUid,
            @Size(max = 64) String sessionClientKey
    ) {}
}
