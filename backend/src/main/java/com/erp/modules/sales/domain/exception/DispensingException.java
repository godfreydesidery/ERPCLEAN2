package com.erp.modules.sales.domain.exception;

import com.erp.platform.common.api.ConflictException;

/** A sale the pharmacy rules refuse (ADR-0087). The message is user-safe and names no patient. */
public class DispensingException extends ConflictException {

    public static final String PRESCRIPTION_REQUIRED = "PRESCRIPTION_REQUIRED";
    public static final String CONTROLLED_PRESCRIPTION_REQUIRED = "CONTROLLED_PRESCRIPTION_REQUIRED";
    public static final String OVERRIDE_NOT_ACCEPTED = "OVERRIDE_NOT_ACCEPTED";
    public static final String WITNESS_REQUIRED = "WITNESS_REQUIRED";
    public static final String PRESCRIPTION_NOT_VALID = "PRESCRIPTION_NOT_VALID";
    public static final String PRESCRIPTION_QUANTITY = "PRESCRIPTION_QUANTITY";
    public static final String REPEAT_TOO_SOON = "REPEAT_TOO_SOON";

    private final String code;

    public DispensingException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
