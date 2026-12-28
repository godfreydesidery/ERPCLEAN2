package com.erp.modules.notifications.domain.enums;

/** Whose account a tenant's messages are sent through, per channel. */
public enum ChannelMode {
    OFF,
    /** The platform operator's account. */
    PLATFORM,
    /** The tenant's own account. */
    OWN
}
