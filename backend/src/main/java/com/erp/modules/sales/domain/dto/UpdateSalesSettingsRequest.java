package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.BelowCostAction;
import com.erp.modules.sales.domain.enums.DiscountApprovalAction;
import com.erp.modules.sales.domain.enums.ExpiredStockAction;
import com.erp.modules.sales.domain.enums.PosSessionLimitMode;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

/**
 * Upsert request for the per-company SO approval threshold configuration (deferred item D-4).
 * Mirrors {@code UpdatePurchaseSettingsRequest}.
 */
public record UpdateSalesSettingsRequest(
        @NotBlank String companyUid,
        boolean soApprovalEnabled,
        @PositiveOrZero BigDecimal soApprovalThresholdAmount,
        String currency,
        /** Configurable "block negative stock on sale" (owner decision 2026-07-05, V87). */
        boolean allowNegativeStock,
        /**
         * Configurable "sale at or below cost" policy (owner decision 2026-08-01, V93). Omitted /
         * {@code null} means "leave the stored stance alone" — see the note in
         * {@code SalesSettingsServiceImpl.update} for why absent must never mean OFF.
         */
        BelowCostAction belowCostAction,
        /**
         * Configurable "manager-authorised discount" stance (K7, V95). Omitted / {@code null} means
         * "leave the stored policy alone", and takes {@code maxDiscountPercent} with it: the stance
         * and its ceiling are ONE policy and are applied together, so a client that predates K7
         * (the Sales Settings screen before this field, or an integration) cannot half-write it.
         */
        DiscountApprovalAction discountApprovalAction,
        /**
         * The discount percent a cashier may apply unaided. Applied only when
         * {@code discountApprovalAction} is present — sending it alone is meaningless, since a
         * ceiling without a stance enforces nothing. {@code null} alongside a present stance is a
         * real value meaning "no ceiling configured", which the guard reads as ZERO: every discount
         * then needs a manager. Bounds mirror the V95 CHECK constraint exactly (0–100, NUMERIC(5,2)),
         * so a bad number is refused with a field error instead of a database violation.
         */
        @DecimalMin(value = "0", message = "The maximum discount must be between 0 and 100 percent.")
        @DecimalMax(value = "100", message = "The maximum discount must be between 0 and 100 percent.")
        @Digits(integer = 3, fraction = 2,
                message = "The maximum discount may have at most two decimal places.")
        BigDecimal maxDiscountPercent,
        /**
         * How this company limits the age of an open till session (V113). Omitted / {@code null}
         * means "leave the stored limit alone" and takes {@code posSessionMaxOpenHours} with it —
         * the same one-policy rule as the discount stance and its ceiling, so a client that
         * predates V113 can never reset a configured limit by not knowing the field.
         */
        PosSessionLimitMode posSessionLimitMode,
        /**
         * The limit in hours, 12–168. Required with {@link PosSessionLimitMode#HOURS} and ignored
         * with any other mode; checked in {@code SalesSettingsServiceImpl} because the rule depends
         * on the mode.
         */
        Integer posSessionMaxOpenHours,
        /**
         * Days after the sale a till may still take items back on a later shift, 0–365 (V128,
         * ADR-0080); {@code 0} switches it off. Omitted / {@code null} means "leave the stored value
         * alone", so a client that predates the field can never switch the rule off or on.
         */
        @Min(value = 0, message = RETURN_DAYS_MESSAGE)
        @Max(value = RETURN_DAYS_MAX, message = RETURN_DAYS_MESSAGE)
        Integer posReturnDays,
        /** ADR-0083: absent = leave alone, as for the two below. */
        ExpiredStockAction expiredStockAction,
        Boolean allowBatchChoice,
        @Min(value = 1, message = NEAR_EXPIRY_MESSAGE)
        @Max(value = NEAR_EXPIRY_MAX, message = NEAR_EXPIRY_MESSAGE)
        Integer nearExpiryDays,
        /** ADR-0084 A-11: absent = leave alone, as for the two below. */
        Boolean posCountByDenomination,
        @PositiveOrZero(message = VARIANCE_TOLERANCE_MESSAGE)
        @Digits(integer = 15, fraction = 4, message = VARIANCE_TOLERANCE_MESSAGE)
        BigDecimal posVarianceTolerance,
        Boolean posAllowSelfReconcile,
        /** ADR-0087: absent = leave alone, as for the next one. */
        com.erp.modules.sales.domain.enums.PrescriptionAction prescriptionAction,
        Boolean controlledSecondPerson,
        /** ADR-0086: absent = leave alone. */
        Boolean offersEnabled
) {
    /** Back-compatible form predating the pharmacy rules and offers, which are left unchanged. */
    public UpdateSalesSettingsRequest(String companyUid, boolean soApprovalEnabled,
                                      BigDecimal soApprovalThresholdAmount, String currency,
                                      boolean allowNegativeStock, BelowCostAction belowCostAction,
                                      DiscountApprovalAction discountApprovalAction,
                                      BigDecimal maxDiscountPercent,
                                      PosSessionLimitMode posSessionLimitMode,
                                      Integer posSessionMaxOpenHours, Integer posReturnDays,
                                      ExpiredStockAction expiredStockAction,
                                      Boolean allowBatchChoice, Integer nearExpiryDays,
                                      Boolean posCountByDenomination,
                                      BigDecimal posVarianceTolerance,
                                      Boolean posAllowSelfReconcile) {
        this(companyUid, soApprovalEnabled, soApprovalThresholdAmount, currency,
                allowNegativeStock, belowCostAction, discountApprovalAction, maxDiscountPercent,
                posSessionLimitMode, posSessionMaxOpenHours, posReturnDays, expiredStockAction,
                allowBatchChoice, nearExpiryDays, posCountByDenomination, posVarianceTolerance,
                posAllowSelfReconcile, null, null, null);
    }

    public static final String VARIANCE_TOLERANCE_MESSAGE =
            "Enter the allowed cash difference as an amount of zero or more.";

    /** Back-compatible form predating the till cash controls, which are left unchanged. */
    public UpdateSalesSettingsRequest(String companyUid, boolean soApprovalEnabled,
                                      BigDecimal soApprovalThresholdAmount, String currency,
                                      boolean allowNegativeStock, BelowCostAction belowCostAction,
                                      DiscountApprovalAction discountApprovalAction,
                                      BigDecimal maxDiscountPercent,
                                      PosSessionLimitMode posSessionLimitMode,
                                      Integer posSessionMaxOpenHours, Integer posReturnDays,
                                      ExpiredStockAction expiredStockAction,
                                      Boolean allowBatchChoice, Integer nearExpiryDays) {
        this(companyUid, soApprovalEnabled, soApprovalThresholdAmount, currency,
                allowNegativeStock, belowCostAction, discountApprovalAction, maxDiscountPercent,
                posSessionLimitMode, posSessionMaxOpenHours, posReturnDays, expiredStockAction,
                allowBatchChoice, nearExpiryDays, null, null, null);
    }

    public static final int NEAR_EXPIRY_MAX = 730;

    public static final String NEAR_EXPIRY_MESSAGE =
            "Enter the near-expiry warning as a whole number of days from 1 to 730.";

    /** Back-compatible form predating the batch rules, which are left unchanged. */
    public UpdateSalesSettingsRequest(String companyUid, boolean soApprovalEnabled,
                                      BigDecimal soApprovalThresholdAmount, String currency,
                                      boolean allowNegativeStock, BelowCostAction belowCostAction,
                                      DiscountApprovalAction discountApprovalAction,
                                      BigDecimal maxDiscountPercent,
                                      PosSessionLimitMode posSessionLimitMode,
                                      Integer posSessionMaxOpenHours, Integer posReturnDays) {
        this(companyUid, soApprovalEnabled, soApprovalThresholdAmount, currency,
                allowNegativeStock, belowCostAction, discountApprovalAction, maxDiscountPercent,
                posSessionLimitMode, posSessionMaxOpenHours, posReturnDays, null, null, null);
    }

    /** Largest number of days a till may take items back. Mirrors the V128 CHECK. */
    public static final int RETURN_DAYS_MAX = 365;

    /** Shown to the admin as-is. */
    public static final String RETURN_DAYS_MESSAGE =
            "Enter the number of days for till returns as a whole number from 0 to 365.";

    /** Smallest company till-session limit, in hours. Mirrors the V113 CHECK. */
    public static final int SESSION_HOURS_MIN = 12;
    /** Largest company till-session limit, in hours (one week). Mirrors the V113 CHECK. */
    public static final int SESSION_HOURS_MAX = 168;

    /** Shown to the admin as-is. */
    public static final String SESSION_HOURS_MESSAGE =
            "Enter a till session limit between 12 and 168 hours.";

    /** Back-compat: callers that predate later-shift returns (V128) leave the days untouched. */
    public UpdateSalesSettingsRequest(String companyUid, boolean soApprovalEnabled,
                                      BigDecimal soApprovalThresholdAmount, String currency,
                                      boolean allowNegativeStock, BelowCostAction belowCostAction,
                                      DiscountApprovalAction discountApprovalAction,
                                      BigDecimal maxDiscountPercent,
                                      PosSessionLimitMode posSessionLimitMode,
                                      Integer posSessionMaxOpenHours) {
        this(companyUid, soApprovalEnabled, soApprovalThresholdAmount, currency,
                allowNegativeStock, belowCostAction, discountApprovalAction, maxDiscountPercent,
                posSessionLimitMode, posSessionMaxOpenHours, null);
    }

    /** Back-compat: callers that predate the per-company session limit (V113) leave it untouched. */
    public UpdateSalesSettingsRequest(String companyUid, boolean soApprovalEnabled,
                                      BigDecimal soApprovalThresholdAmount, String currency,
                                      boolean allowNegativeStock, BelowCostAction belowCostAction,
                                      DiscountApprovalAction discountApprovalAction,
                                      BigDecimal maxDiscountPercent) {
        this(companyUid, soApprovalEnabled, soApprovalThresholdAmount, currency,
                allowNegativeStock, belowCostAction, discountApprovalAction, maxDiscountPercent,
                null, null);
    }

    /** Back-compat: callers that predate the below-cost policy (V93) leave it untouched. */
    public UpdateSalesSettingsRequest(String companyUid, boolean soApprovalEnabled,
                                      BigDecimal soApprovalThresholdAmount, String currency,
                                      boolean allowNegativeStock) {
        this(companyUid, soApprovalEnabled, soApprovalThresholdAmount, currency,
                allowNegativeStock, null);
    }

    /** Back-compat: callers that predate the discount policy (K7, V95) leave it untouched. */
    public UpdateSalesSettingsRequest(String companyUid, boolean soApprovalEnabled,
                                      BigDecimal soApprovalThresholdAmount, String currency,
                                      boolean allowNegativeStock, BelowCostAction belowCostAction) {
        this(companyUid, soApprovalEnabled, soApprovalThresholdAmount, currency,
                allowNegativeStock, belowCostAction, null, null);
    }
}
