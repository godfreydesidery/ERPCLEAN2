package com.erp.modules.sales.domain.exception;

import com.erp.platform.common.api.ConflictException;

/**
 * A sale refused because it would take an expired batch (ADR-0083). The code tells the till whether a
 * manager can approve it, so the till need not read the sentence.
 */
public class ExpiredStockException extends ConflictException {

    public static final String APPROVAL_REQUIRED = "EXPIRED_STOCK_APPROVAL_REQUIRED";
    public static final String BLOCKED = "EXPIRED_STOCK_BLOCKED";

    private final String code;

    public ExpiredStockException(String message, String code) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
