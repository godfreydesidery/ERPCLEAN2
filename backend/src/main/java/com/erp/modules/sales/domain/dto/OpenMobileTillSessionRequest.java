package com.erp.modules.sales.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;

/**
 * Start (or resume) the caller's phone-till shift (ADR-0074 D-3). The body is optional; a missing
 * or null float means 0 — the attendant may type the cash already in the drawer, but need not.
 */
public record OpenMobileTillSessionRequest(@DecimalMin("0.00") BigDecimal openingFloatAmount) {
}
