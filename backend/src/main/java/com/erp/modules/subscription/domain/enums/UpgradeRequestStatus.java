package com.erp.modules.subscription.domain.enums;

/** An upgrade request from a tenant admin (ADR-0075): open until the operator handles it. */
public enum UpgradeRequestStatus {
    OPEN,
    DONE,
    DECLINED
}
