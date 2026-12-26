package com.erp.modules.sales.service;

import com.erp.modules.sales.domain.dto.PosReturnedLineTotalsDto;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Pro-rating of a sold POS line for an item return (ADR-0072).
 *
 * <p>The sold line's own net, VAT and discount are what was charged, so a return gives back the same
 * proportion of each as the proportion of the quantity returned. Rounding is done on the
 * <em>cumulative</em> returned quantity and the amounts already given back are subtracted, so the
 * returns of one line always add up to the rounding of the total — and the return that takes the
 * line's last unit takes the exact remainder (sold amount minus everything returned before), so
 * partial returns can never drift from what the customer paid, by a cent or a shilling.
 *
 * <p>Gross is always {@code net + vat}, exactly as on the sold line. The gross (what the customer
 * paid) and the VAT are pro-rated, and net is their difference — so returning one of two items sold
 * at a whole-shilling VAT-inclusive price refunds exactly that price.
 */
final class PosReturnAmounts {

    /** Quantities carry six decimals ({@code NUMERIC(19,6)}). */
    static final int QTY_SCALE = 6;

    private PosReturnAmounts() {
    }

    /** The amounts and quantities one return gives back for one sold line. */
    record Slice(BigDecimal qty, BigDecimal qtyBase, BigDecimal net, BigDecimal discount,
                 BigDecimal vat) {
        BigDecimal gross() {
            return net.add(vat);
        }
    }

    /**
     * @param soldQty      the sold line's quantity, in its own unit (&gt; 0)
     * @param soldQtyBase  the same quantity in the product's base unit
     * @param soldNet      the sold line's net amount (after discount, before VAT)
     * @param soldDiscount the sold line's discount amount; null when none
     * @param soldVat      the sold line's VAT amount
     * @param qty          the quantity being returned now, in the sold line's unit
     * @param prior        everything already returned for this line; null when nothing was
     * @param scale        decimal places of the invoice currency's minor unit
     */
    static Slice slice(BigDecimal soldQty, BigDecimal soldQtyBase, BigDecimal soldNet,
                       BigDecimal soldDiscount, BigDecimal soldVat, BigDecimal qty,
                       PosReturnedLineTotalsDto prior, int scale) {
        BigDecimal priorQty  = prior == null ? BigDecimal.ZERO : prior.qtyReturned();
        BigDecimal priorBase = prior == null ? BigDecimal.ZERO : prior.qtyReturnedBase();
        BigDecimal priorNet  = prior == null ? BigDecimal.ZERO : prior.netAmount();
        BigDecimal priorDisc = prior == null ? BigDecimal.ZERO : prior.discountAmount();
        BigDecimal priorVat  = prior == null ? BigDecimal.ZERO : prior.vatAmount();

        BigDecimal cumulative = priorQty.add(qty);
        if (cumulative.compareTo(soldQty) > 0) {
            throw new IllegalArgumentException("Cannot return more than was sold.");
        }
        BigDecimal discount = soldDiscount == null ? BigDecimal.ZERO : soldDiscount;

        if (cumulative.compareTo(soldQty) == 0) {
            // The line's last unit: the exact remainder, so nothing is lost or invented.
            return new Slice(qty, soldQtyBase.subtract(priorBase), soldNet.subtract(priorNet),
                    discount.subtract(priorDisc), soldVat.subtract(priorVat));
        }
        // Gross first, then VAT; net is what is left. Rounding net and VAT independently made a
        // VAT-inclusive whole-shilling price come back a shilling off: 1 of 2 cups sold at 8,000
        // (line 13,559 net + 2,441 VAT) refunded 6,780 + 1,221 = 8,001, and the last cup 7,999.
        // Pro-rating the price the customer actually paid keeps each return at the shelf price.
        BigDecimal cumGross = share(soldNet.add(soldVat), cumulative, soldQty, scale);
        BigDecimal cumVat   = share(soldVat, cumulative, soldQty, scale);
        BigDecimal cumNet   = cumGross.subtract(cumVat);
        return new Slice(qty,
                share(soldQtyBase, cumulative, soldQty, QTY_SCALE).subtract(priorBase),
                cumNet.subtract(priorNet).max(BigDecimal.ZERO),
                share(discount, cumulative, soldQty, scale).subtract(priorDisc).max(BigDecimal.ZERO),
                cumVat.subtract(priorVat).max(BigDecimal.ZERO));
    }

    /**
     * {@link #slice} for a line sold by IMEI / serial number (ADR-0078). The count of numbers decides,
     * not the quantity sent: one phone out of a pack of three is 0.333333 pack, which is not a whole
     * number of phones. The return that takes the last unit still gives back the exact remainder.
     *
     * @param units how many units come back now, one per number
     */
    static Slice sliceUnits(BigDecimal soldQty, BigDecimal soldQtyBase, BigDecimal soldNet,
                            BigDecimal soldDiscount, BigDecimal soldVat, int units,
                            PosReturnedLineTotalsDto prior, int scale) {
        BigDecimal back = BigDecimal.valueOf(units);
        BigDecimal priorQty = prior == null ? BigDecimal.ZERO : prior.qtyReturned();
        PosReturnedLineTotalsDto priorUnits = prior == null ? null : new PosReturnedLineTotalsDto(
                prior.salesInvoiceLineId(), prior.qtyReturnedBase(), prior.qtyReturnedBase(),
                prior.netAmount(), prior.discountAmount(), prior.vatAmount(), prior.grossAmount());
        Slice s = slice(soldQtyBase, soldQtyBase, soldNet, soldDiscount, soldVat, back, priorUnits,
                scale);
        BigDecimal cumulative = back.add(prior == null ? BigDecimal.ZERO : prior.qtyReturnedBase());
        BigDecimal cumulativeQty = cumulative.compareTo(soldQtyBase) == 0 ? soldQty
                : share(soldQty, cumulative, soldQtyBase, QTY_SCALE);
        return new Slice(cumulativeQty.subtract(priorQty), back, s.net(), s.discount(), s.vat());
    }

    private static BigDecimal share(BigDecimal whole, BigDecimal part, BigDecimal of, int scale) {
        return whole.multiply(part).divide(of, scale, RoundingMode.HALF_UP);
    }
}
