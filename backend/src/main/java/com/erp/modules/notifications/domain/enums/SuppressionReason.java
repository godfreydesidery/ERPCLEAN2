package com.erp.modules.notifications.domain.enums;

/**
 * Why a delivery was suppressed (ADR-0024 D-3).
 * Answers "why didn't I get it?" from the delivery log.
 */
public enum SuppressionReason {
    MUTED,
    CHANNEL_DISABLED,
    NO_EMAIL,
    /** No mobile number that can get an SMS is saved for this person. */
    NO_PHONE,
    COMPANY_TYPE_OFF,
    NO_AUDIENCE,
    /** The tenant has the channel turned off. */
    CHANNEL_OFF,
    /** No sending account is turned on for the channel. */
    NO_ACCOUNT,
    /** This alert is not sent by email one by one; it waits for the daily summary. */
    AWAITING_SUMMARY,
    /** The platform operator stopped sending, for everyone or for this tenant. */
    PLATFORM_STOPPED,
    /** The tenant used up its messages for the day on the platform's account. */
    DAILY_LIMIT,
    /** The tenant has no prepaid messages left for the platform's account (ADR-0090). */
    NO_CREDIT
}
