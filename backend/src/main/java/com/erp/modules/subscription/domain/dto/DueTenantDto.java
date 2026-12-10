package com.erp.modules.subscription.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One line of the operator's due list (ADR-0075 D-5): a tenant due soon, in grace, read-only or
 * suspended. {@code problem} says why no invoice could be issued (a missing price), else null.
 */
public record DueTenantDto(
        String organisationUid,
        String organisationName,
        String planName,
        String stage,
        LocalDate dueDate,
        Integer daysToDue,
        LocalDate readOnlyFrom,
        LocalDate suspendedFrom,
        String openInvoiceUid,
        String openInvoiceNo,
        BigDecimal openInvoiceTotal,
        String openInvoiceCurrency,
        String problem) {
}
