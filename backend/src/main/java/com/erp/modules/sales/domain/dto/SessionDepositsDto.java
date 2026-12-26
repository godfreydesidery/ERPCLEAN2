package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.TenderType;
import java.math.BigDecimal;
import java.util.List;

/**
 * Booking deposits of one shift (ADR-0085 C-2). {@code taken} is money received besides the sales,
 * by payment type; its cash is in the expected cash. {@code used} went on this shift's sales and is
 * also their DEPOSIT payment type. What was given back is the DEPOSIT_REFUND payout.
 */
public record SessionDepositsDto(List<TenderSubtotalDto> taken, BigDecimal used) {

    public static final SessionDepositsDto NONE = new SessionDepositsDto(List.of(), BigDecimal.ZERO);

    public BigDecimal takenBy(TenderType tender) {
        return taken.stream().filter(t -> t.tenderType() == tender).map(TenderSubtotalDto::amount)
                .findFirst().orElse(BigDecimal.ZERO);
    }
}
