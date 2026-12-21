package com.erp.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PlatformOrganisationWriteGuardTest {

    @Test
    @DisplayName("the operator may run the subscription desk from the platform organisation")
    void subscriptionOperatorWritesAllowed() {
        assertThat(PlatformOrganisationWriteGuard.isAllowed("/api/v1/subscription-prices")).isTrue();
        assertThat(PlatformOrganisationWriteGuard.isAllowed(
                "/api/v1/subscription-invoices/uid/01ABC/void")).isTrue();
        assertThat(PlatformOrganisationWriteGuard.isAllowed(
                "/api/v1/subscriptions/upgrade-requests/uid/01ABC")).isTrue();
        assertThat(PlatformOrganisationWriteGuard.isAllowed(
                "/api/v1/organisations/uid/01ABC/subscription/invoices")).isTrue();
    }

    @Test
    @DisplayName("tenant-only and business writes stay refused at home")
    void businessWritesRefused() {
        assertThat(PlatformOrganisationWriteGuard.isAllowed("/api/v1/my-subscription/upgrade-requests"))
                .isFalse();
        assertThat(PlatformOrganisationWriteGuard.isAllowed("/api/v1/products")).isFalse();
        assertThat(PlatformOrganisationWriteGuard.isAllowed("/api/v1/subscriptionsx")).isFalse();
    }
}
