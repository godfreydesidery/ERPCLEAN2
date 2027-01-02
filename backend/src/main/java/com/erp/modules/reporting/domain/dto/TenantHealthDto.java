package com.erp.modules.reporting.domain.dto;

import java.time.Instant;
import java.util.List;

/**
 * How one tenant is doing, for the platform operator (ADR-0094). As on the tenant list, no figures
 * and no user names: when it last sold and signed in, and how many set-up items are open.
 *
 * @param abandoned         signed up, never sold, and nobody has signed in for two weeks
 * @param possibleDuplicates names of other tenants with the same name or TIN
 */
public record TenantHealthDto(String organisationUid, int openItems, Instant lastSaleAt,
                              Instant lastSignInAt, boolean abandoned,
                              List<String> possibleDuplicates) {
}
