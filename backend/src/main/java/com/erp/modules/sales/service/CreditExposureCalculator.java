package com.erp.modules.sales.service;

import com.erp.modules.ar.domain.dto.ArBalanceDto;
import com.erp.modules.ar.domain.dto.ArUnconvertedAmountDto;
import com.erp.modules.ar.service.ArBalanceService;
import com.erp.platform.common.money.CurrencyCode;
import com.erp.platform.common.money.CurrencyConversionService;
import com.erp.platform.common.money.FxRateNotFoundException;
import com.erp.platform.common.money.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.springframework.stereotype.Component;

/**
 * Credit-limit exposure in the company BASE currency (ADR-0014 D-9, ADR-0040 D-5; owner ruling
 * 2026-10-02 "per currency, convert only reliable rows").
 *
 * <pre>
 * exposure = AR base balance            (base rows + reliable foreign rows at their STORED rate)
 *          + Σ unconverted foreign AR    (V62-filled rows, converted at TODAY's rate)
 *          + open orders and invoices not in AR yet  ({@link OpenCreditDocumentsQuery}, today's rate)
 *          + the new document's gross    (converted at today's rate when foreign)
 * breached = a needed rate is missing   (fail closed — see below)
 *         OR exposure &gt; credit limit (the limit converted at today's rate when not in base)
 * </pre>
 *
 * <p><b>Fail closed.</b> When any amount the decision needs is in a currency with no exchange
 * rate on or before today, the exposure cannot be known. The check never drops that amount (that
 * would understate the exposure) and never counts it at par; it reports the currency in
 * {@link Assessment#missingRateCurrencies()} and marks the limit as breached, so the caller's
 * normal over-limit path runs: blocked without {@code SALES.CREDIT.OVERRIDE}, allowed and audited
 * with it. The callers tell the user which currency needs a rate.
 *
 * <p>Rates are read through the platform {@link CurrencyConversionService} (the FX rate table's
 * cross-module seam), never another module's entity or service.
 */
@Component
public class CreditExposureCalculator {

    private final ArBalanceService arBalance;
    private final CurrencyConversionService fx;
    private final OpenCreditDocumentsQuery openDocuments;

    public CreditExposureCalculator(ArBalanceService arBalance, CurrencyConversionService fx,
                                    OpenCreditDocumentsQuery openDocuments) {
        this.arBalance = arBalance;
        this.openDocuments = openDocuments;
        this.fx = fx;
    }

    /**
     * @param exposure              base-currency exposure; when rates are missing it covers only
     *                              the amounts that could be converted
     * @param creditLimitBase       the credit limit in base, or {@code null} if its rate is missing
     * @param baseCurrency          company base currency
     * @param missingRateCurrencies currencies with no rate on or before today (sorted)
     * @param breached              {@code true} when over the limit OR any rate is missing
     * @param openDocuments         the part of the exposure that is not in receivables yet, without
     *                              the new document
     */
    public record Assessment(BigDecimal exposure, BigDecimal creditLimitBase, String baseCurrency,
                             List<String> missingRateCurrencies, boolean breached,
                             BigDecimal openDocuments) {
        public Assessment(BigDecimal exposure, BigDecimal creditLimitBase, String baseCurrency,
                          List<String> missingRateCurrencies, boolean breached) {
            this(exposure, creditLimitBase, baseCurrency, missingRateCurrencies, breached,
                    BigDecimal.ZERO);
        }

        public boolean rateMissing() {
            return !missingRateCurrencies.isEmpty();
        }
    }

    /** For an amount that is not on a stored document. */
    public Assessment assess(Long companyId, Long customerId, BigDecimal newDocAmount,
                             String newDocCurrency, Money creditLimit, LocalDate today) {
        return assess(companyId, customerId, newDocAmount, newDocCurrency, creditLimit, today,
                null, null);
    }

    /**
     * @param newDocAmount   gross of the invoice/order being finalised/confirmed
     * @param newDocCurrency its currency
     * @param creditLimit    the customer's (present, positive) credit limit
     * @param orderId        the order being confirmed, so it is not counted twice; else null
     * @param invoiceId      the invoice being finalised, likewise
     */
    public Assessment assess(Long companyId, Long customerId, BigDecimal newDocAmount,
                             String newDocCurrency, Money creditLimit, LocalDate today,
                             Long orderId, Long invoiceId) {
        ArBalanceDto balance = arBalance.currentBalance(companyId, customerId);
        String base = balance.currency();
        TreeSet<String> missing = new TreeSet<>();

        BigDecimal exposure = balance.balance() != null ? balance.balance() : BigDecimal.ZERO;
        for (ArUnconvertedAmountDto u : balance.unconverted()) {
            exposure = exposure.add(orZero(toBase(u.amount(), u.currency(), base, companyId,
                    today, missing)));
        }
        BigDecimal open = BigDecimal.ZERO;
        for (var d : openDocuments.byCurrency(companyId, customerId, orderId, invoiceId).entrySet()) {
            open = open.add(orZero(toBase(d.getValue(), d.getKey(), base, companyId, today,
                    missing)));
        }
        exposure = exposure.add(open);
        if (newDocAmount != null) {
            exposure = exposure.add(orZero(toBase(newDocAmount, newDocCurrency, base, companyId,
                    today, missing)));
        }

        String limitCurrency = creditLimit.getCurrency() != null
                ? CurrencyCode.value(creditLimit.getCurrency()) : base;
        BigDecimal limitBase = toBase(creditLimit.getAmount(), limitCurrency, base, companyId,
                today, missing);

        boolean breached = !missing.isEmpty()
                || (limitBase != null && exposure.compareTo(limitBase) > 0);
        return new Assessment(exposure, limitBase, base, new ArrayList<>(missing), breached,
                open);
    }

    /** Converts at today's rate; a missing rate is recorded and returns {@code null}. */
    private BigDecimal toBase(BigDecimal amount, String currency, String base, Long companyId,
                              LocalDate today, TreeSet<String> missing) {
        if (amount == null || amount.signum() == 0) {
            return BigDecimal.ZERO;
        }
        if (currency == null || currency.equals(base)) {
            return amount;
        }
        try {
            return fx.toBase(amount, currency, companyId, today).baseAmount();
        } catch (FxRateNotFoundException e) {
            missing.add(currency);
            return null;
        }
    }

    private static BigDecimal orZero(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    /**
     * ARC-21: the figures a cashier needs to tell the customer how much to pay before the sale can
     * go through — the limit, what they would owe with this document, and the shortfall. All in
     * the company base currency. Falls back to a figure-free sentence when the limit could not be
     * converted (a missing rate is reported by {@link #missingRateSentence} instead).
     */
    public static String breachSentence(Assessment a) {
        if (a == null || a.creditLimitBase() == null || a.exposure() == null) {
            return "This customer's credit limit has been reached. The outstanding balance would"
                    + " exceed the allowed limit if this invoice is finalised.";
        }
        String ccy = a.baseCurrency() != null ? a.baseCurrency() + " " : "";
        BigDecimal shortfall = a.exposure().subtract(a.creditLimitBase()).max(BigDecimal.ZERO);
        return "This customer's credit limit is " + ccy + money(a.creditLimitBase())
                + ". With this invoice they would owe " + ccy + money(a.exposure())
                + (a.openDocuments().signum() > 0 ? " (" + ccy + money(a.openDocuments())
                        + " of it on open orders and invoices)" : "")
                + ", which is " + ccy + money(shortfall) + " over the limit. Take a payment of at"
                + " least " + ccy + money(shortfall) + " first, or ask someone allowed to override"
                + " the credit limit.";
    }

    private static String money(BigDecimal v) {
        // DecimalFormat is not thread-safe; a fresh instance per call.
        return new java.text.DecimalFormat("#,##0.00").format(v);
    }

    /** Friendly sentence naming the currencies that need a rate (no internal detail). */
    public static String missingRateSentence(List<String> currencies) {
        String list = String.join(", ", currencies);
        return "The credit limit could not be checked because there is no exchange rate for "
                + list + ". Add " + (currencies.size() == 1 ? "a " + list + " rate" : "these rates")
                + " under Currency rates and try again.";
    }
}
