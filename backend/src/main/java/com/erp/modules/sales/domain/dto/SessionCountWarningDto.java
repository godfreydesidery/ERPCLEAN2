package com.erp.modules.sales.domain.dto;

import com.erp.modules.sales.domain.enums.TenderType;
import java.math.BigDecimal;
import java.util.List;

/**
 * Something that looks wrong in a shift's cash count (ADR-0092). It warns; it never refuses.
 *
 * @param tenderTypes the payment types it is about; empty when it is about cash only
 * @param amount      the amount that matched; null when there is none to name
 * @param message     plain English for a client without its own words for {@code code}
 */
public record SessionCountWarningDto(
        Code code,
        List<TenderType> tenderTypes,
        BigDecimal amount,
        String message
) {
    public enum Code {
        /** The cash is over by exactly what was paid another way. Only for someone who may reconcile. */
        OTHER_MONEY_IN_CASH,
        /** The cash and another payment type were counted as the same amount. */
        SAME_AS_OTHER_COUNT,
        /** The cash is what the shift before counted on this till, and is not in the opening float. */
        LAST_COUNT_IN_CASH,
        /** The shift took this kind of money and no total was entered for it. */
        OTHER_MONEY_NOT_COUNTED
    }
}
