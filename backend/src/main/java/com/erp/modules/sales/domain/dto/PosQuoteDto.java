package com.erp.modules.sales.domain.dto;

import com.erp.modules.products.domain.enums.PriceSource;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * The server's price for a basket (ADR-0086). Nothing is recorded. Send {@code gross} back as
 * {@code expectedTotal}, with {@code pricedAt} and {@code offersVersion}.
 *
 * @param offerSaving        what offers take off, VAT included ("You saved")
 * @param billDiscountAmount what the bill discount takes off, VAT included
 */
public record PosQuoteDto(
        boolean offersEnabled, int offersVersion, Instant pricedAt, String currency,
        List<Line> lines, BigDecimal offerSaving, BigDecimal billDiscountAmount,
        BigDecimal net, BigDecimal vat, BigDecimal gross
) {
    /**
     * In request order. {@code unitPrice}, {@code offerDiscount} and {@code lineDiscount} are in
     * the price list's VAT basis ({@code priceInclusive}); {@code lineDiscount} is everything taken
     * off the line (typed + offer + bill share).
     */
    public record Line(
            int lineNo, Long productId, Long unitId, String productName, String unitName,
            BigDecimal quantity, BigDecimal unitPrice, boolean priceInclusive,
            PriceSource priceSource, Long offerId, String offerName, BigDecimal offerDiscount,
            BigDecimal lineDiscount, BigDecimal net, BigDecimal vat, BigDecimal gross
    ) {
    }
}
