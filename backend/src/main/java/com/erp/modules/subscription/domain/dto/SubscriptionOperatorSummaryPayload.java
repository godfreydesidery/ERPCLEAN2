package com.erp.modules.subscription.domain.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * The platform operator's daily summary (ADR-0075 D-5), published by the nightly subscription run
 * for the notifications module to email. One plain line per tenant that needs attention.
 */
public record SubscriptionOperatorSummaryPayload(LocalDate day, List<String> lines) {
}
