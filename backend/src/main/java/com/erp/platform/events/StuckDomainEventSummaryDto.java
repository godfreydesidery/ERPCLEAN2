package com.erp.platform.events;

/** How many of a company's events need attention (INT-G01): parked FAILED, and still retrying. */
public record StuckDomainEventSummaryDto(long failed, long retrying) {}
