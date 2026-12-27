package com.erp.modules.sales.domain.exception;

import com.erp.platform.common.api.ConflictException;

/** The total the customer was shown no longer stands (ADR-0086). The till asks for a new quote. */
public class PriceChangedException extends ConflictException {

    public static final String CODE = "PRICE_CHANGED";

    public PriceChangedException(String message) {
        super(message);
    }
}
