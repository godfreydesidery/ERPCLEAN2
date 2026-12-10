package com.erp.modules.subscription.domain.dto;

import java.time.LocalDate;

/**
 * Issue the next invoice now (ADR-0075 D-2). {@code periodEnd} is needed only for a custom billing
 * cycle; for the others it overrides the cycle's length when given.
 */
public record IssueInvoiceRequest(LocalDate periodEnd) {
}
