package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.entity.SalesInvoice;
import com.erp.modules.sales.domain.entity.SalesInvoiceLine;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A discount on the whole bill (ADR-0086), shared over the goods by value and kept inside their
 * line discounts, so VAT, receipts, returns and reports need nothing new. Stated including VAT.
 */
final class BillDiscount {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** The last line's rounding is corrected at most this many times. */
    private static final int NUDGES = 3;

    private BillDiscount() {
    }

    /** What each line is given, including VAT, out of a discount of {@code percent} or {@code amount}. */
    static Map<SalesInvoiceLine, BigDecimal> shares(List<SalesInvoiceLine> goods, BigDecimal percent,
                                                    BigDecimal amount, int scale) {
        boolean byPercent = percent != null && percent.signum() > 0;
        boolean byAmount = amount != null && amount.signum() > 0;
        if (byPercent == byAmount) {
            throw new IllegalArgumentException(
                    "Give the discount as a percentage or as an amount, not both.");
        }
        if (byPercent && percent.compareTo(HUNDRED) > 0) {
            throw new IllegalArgumentException("A discount cannot be more than 100%.");
        }
        List<SalesInvoiceLine> valued =
                goods.stream().filter(line -> line.getGrossAmount().signum() > 0).toList();
        BigDecimal gross = valued.stream().map(SalesInvoiceLine::getGrossAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal target = byPercent
                ? gross.multiply(percent).divide(HUNDRED, scale, RoundingMode.HALF_UP)
                : amount.setScale(scale, RoundingMode.HALF_UP);
        if (target.compareTo(gross) > 0) {
            throw new IllegalArgumentException("The discount is larger than the bill.");
        }
        Map<SalesInvoiceLine, BigDecimal> shares = new LinkedHashMap<>();
        BigDecimal remaining = target;
        for (int i = 0; i < valued.size(); i++) {
            SalesInvoiceLine line = valued.get(i);
            BigDecimal share = i == valued.size() - 1
                    ? remaining
                    : target.multiply(line.getGrossAmount()).divide(gross, scale, RoundingMode.HALF_UP);
            share = share.min(remaining).min(line.getGrossAmount());
            shares.put(line, share);
            remaining = remaining.subtract(share);
        }
        return shares;
    }

    /**
     * Adds the shares to the line discounts and recomputes. Sets the invoice's bill discount to what
     * the bill actually came down by.
     */
    static void apply(SalesInvoice invoice, List<SalesInvoiceLine> lines,
                      Map<SalesInvoiceLine, BigDecimal> shares, InvoiceTotalsCalculator totals,
                      int scale) {
        BigDecimal before = invoice.getGrossTotalAmount();
        BigDecimal target = shares.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (target.signum() <= 0) {
            return;
        }
        SalesInvoiceLine lastLine = null;
        for (Map.Entry<SalesInvoiceLine, BigDecimal> share : shares.entrySet()) {
            SalesInvoiceLine line = share.getKey();
            BigDecimal basis = share.getValue();
            if (!line.isPriceInclusive()) {
                // The discount of an exclusive line is before VAT.
                BigDecimal raw = line.getNetAmount();
                basis = basis.multiply(raw)
                        .divide(line.getGrossAmount(), scale, RoundingMode.HALF_UP);
            }
            add(line, basis, scale);
            lastLine = line;
        }
        totals.recompute(invoice, lines);
        for (int i = 0; i < NUDGES && lastLine != null && !lastLine.isPriceInclusive(); i++) {
            BigDecimal miss = invoice.getGrossTotalAmount().subtract(before.subtract(target));
            BigDecimal step = miss.divide(
                    BigDecimal.ONE.add(lastLine.getVatRate()), scale, RoundingMode.HALF_UP);
            if (step.signum() == 0) {
                break;
            }
            add(lastLine, step, scale);
            totals.recompute(invoice, lines);
        }
        invoice.setBillDiscountAmount(before.subtract(invoice.getGrossTotalAmount()));
    }

    /** A percentage already on the line is turned into money, so both can stand together. */
    private static void add(SalesInvoiceLine line, BigDecimal basis, int scale) {
        BigDecimal value = line.getUnitPriceAmount().multiply(line.getQuantity());
        BigDecimal current = line.getLineDiscountAmount();
        if (current == null || current.signum() <= 0) {
            BigDecimal percent = line.getLineDiscountPercent();
            current = percent == null || percent.signum() <= 0
                    ? BigDecimal.ZERO
                    : value.multiply(percent).divide(HUNDRED, scale, RoundingMode.HALF_UP);
        }
        line.setLineDiscountAmount(current.add(basis).max(BigDecimal.ZERO).min(value));
    }
}
