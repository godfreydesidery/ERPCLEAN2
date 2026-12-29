package com.erp.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erp.modules.subscription.domain.enums.PlanCode;
import com.erp.modules.subscription.domain.enums.SubscriptionStage;
import com.erp.modules.subscription.service.Entitlement;
import com.erp.modules.subscription.service.SubscriptionGate;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@DisplayName("SubscriptionAccessGuard (ADR-0069 D-6, D-9)")
class SubscriptionAccessGuardTest {

    private static final long ORG = 7L;
    private final SubscriptionGate gate = mock(SubscriptionGate.class);
    private final SubscriptionAccessGuard guard = new SubscriptionAccessGuard(provider(gate));

    @AfterEach
    void clear() {
        RequestContext.clear();
    }

    @Test
    void readOnlyRefusesWritesIncludingThePos() {
        tenantUser(SubscriptionStage.READ_ONLY);
        assertThatThrownBy(() -> pass("POST", "/api/v1/pos/sales"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("read-only");
        assertThatThrownBy(() -> pass("PUT", "/api/v1/products/uid/X"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void readOnlyStillAllowsReadsSessionReprintsAndOfflineSync() {
        tenantUser(SubscriptionStage.READ_ONLY);
        assertThat(pass("GET", "/api/v1/reports/sales")).isTrue();
        assertThat(pass("POST", "/api/v1/auth/logout")).isTrue();
        assertThat(pass("POST", "/api/v1/documents/render")).isTrue();
        assertThat(pass("POST", "/api/v1/pos/offline-sync")).isTrue();
    }

    @Test
    void suspendedRefusesEvenReadsButNotTheSessionCalls() {
        tenantUser(SubscriptionStage.SUSPENDED);
        assertThatThrownBy(() -> pass("GET", "/api/v1/reports/sales"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("suspended");
        assertThat(pass("GET", "/api/v1/auth/me")).isTrue();
    }

    @Test
    void graceAndActiveAreUntouched() {
        tenantUser(SubscriptionStage.GRACE);
        assertThat(pass("POST", "/api/v1/pos/sales")).isTrue();
    }

    @Test
    void thePlatformOperatorIsNeverBlocked() {
        when(gate.stageOf(any())).thenReturn(SubscriptionStage.SUSPENDED);
        RequestContext.set(new RequestContext.Principal(1L, "root", true, 10L, 20L, null, ORG));
        assertThat(pass("POST", "/api/v1/pos/sales")).isTrue();
    }

    @Test
    void orbixHqIsRefusedWithoutTheAddOnAndOnlyWhenTheAppSaysItIsOrbixHq() {
        tenantUser(SubscriptionStage.ACTIVE);
        when(gate.entitlementOf(ORG)).thenReturn(Optional.of(entitlement(false)));
        MockHttpServletRequest fromApp = request("GET", "/api/v1/reports/sales");
        fromApp.addHeader("X-Client-App", "orbixhq");
        assertThatThrownBy(() -> guard.preHandle(fromApp, new MockHttpServletResponse(), null))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("OrbixHQ");
        assertThat(pass("GET", "/api/v1/reports/sales")).isTrue();

        when(gate.entitlementOf(ORG)).thenReturn(Optional.of(entitlement(true)));
        assertThat(guard.preHandle(fromApp, new MockHttpServletResponse(), null)).isTrue();
    }

    @Test
    void aTenantWithoutAPlanIsUntouched() {
        tenantUser(SubscriptionStage.UNRESTRICTED);
        MockHttpServletRequest fromApp = request("POST", "/api/v1/pos/sales");
        fromApp.addHeader("X-Client-App", "orbixhq");
        when(gate.entitlementOf(ORG)).thenReturn(Optional.empty());
        assertThat(guard.preHandle(fromApp, new MockHttpServletResponse(), null)).isTrue();
    }

    @Test
    @DisplayName("read-only: closing a shift, its cash count and X/Z reports still work (ruling C)")
    void readOnlyAllowsShiftClose() {
        tenantUser(SubscriptionStage.READ_ONLY);
        String s = "/api/v1/pos/sessions/uid/01ARZ3NDEKTSV4RRFFQ69G5FAV";
        assertThat(pass("POST", s + "/close")).isTrue();
        assertThat(pass("POST", s + "/reconcile")).isTrue();
        assertThat(pass("POST", s + "/x-read/authorised")).isTrue();
        assertThat(pass("POST", s + "/z-read/authorised")).isTrue();
        assertThat(pass("POST", "/api/v1/my-subscription/upgrade-requests")).isTrue();
        assertThat(pass("PUT", "/api/v1/my-subscription/billing-email")).isTrue();
        assertThatThrownBy(() -> pass("POST", s + "/payouts"))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> pass("POST", "/api/v1/pos/sessions"))
                .as("opening a shift is not closing one").isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("suspended: an administrator may read, render and ask for an upgrade; not write")
    void suspendedAdministratorReads() {
        PermissionResolver resolver = mock(PermissionResolver.class);
        when(resolver.resolve(any(), any(), any(), org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(java.util.Set.of("COMPANY.MANAGE"));
        SubscriptionAccessGuard withAdmin = new SubscriptionAccessGuard(provider(gate),
                resolverProvider(resolver), false, "1.4.2");
        tenantUser(SubscriptionStage.SUSPENDED);
        assertThat(withAdmin.preHandle(request("GET", "/api/v1/reports/sales"),
                new MockHttpServletResponse(), null)).isTrue();
        assertThat(withAdmin.preHandle(request("POST", "/api/v1/documents/render"),
                new MockHttpServletResponse(), null)).isTrue();
        assertThat(withAdmin.preHandle(request("POST", "/api/v1/my-subscription/upgrade-requests"),
                new MockHttpServletResponse(), null)).isTrue();
        assertThat(withAdmin.preHandle(request("PUT", "/api/v1/my-subscription/billing-email"),
                new MockHttpServletResponse(), null)).isTrue();
        assertThatThrownBy(() -> withAdmin.preHandle(request("POST", "/api/v1/customers"),
                new MockHttpServletResponse(), null)).isInstanceOf(ForbiddenException.class);

        when(resolver.resolve(any(), any(), any(), org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(java.util.Set.of("POS.SALE.CREATE"));
        assertThatThrownBy(() -> withAdmin.preHandle(request("GET", "/api/v1/reports/sales"),
                new MockHttpServletResponse(), null)).as("staff stay out")
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("client identity: logged only by default; refused when required (ruling H)")
    void clientIdentity() {
        when(gate.entitlementOf(ORG)).thenReturn(Optional.of(entitlement(true)));
        tenantUser(SubscriptionStage.ACTIVE);
        assertThat(pass("GET", "/api/v1/products")).as("off by default").isTrue();

        SubscriptionAccessGuard strict = new SubscriptionAccessGuard(provider(gate),
                resolverProvider(mock(PermissionResolver.class)), true, "1.4.2");
        assertThatThrownBy(() -> strict.preHandle(request("GET", "/api/v1/products"),
                new MockHttpServletResponse(), null)).isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("out of date");
        MockHttpServletRequest web = request("GET", "/api/v1/products");
        web.addHeader("X-Client-App", "web");
        assertThat(strict.preHandle(web, new MockHttpServletResponse(), null)).isTrue();
        MockHttpServletRequest oldHq = request("GET", "/api/v1/products");
        oldHq.addHeader("X-Client-App", "orbixhq");
        oldHq.addHeader("X-Client-Version", "1.4.1+9");
        assertThatThrownBy(() -> strict.preHandle(oldHq, new MockHttpServletResponse(), null))
                .isInstanceOf(ForbiddenException.class);
        MockHttpServletRequest newHq = request("GET", "/api/v1/products");
        newHq.addHeader("X-Client-App", "orbixhq");
        newHq.addHeader("X-Client-Version", "1.6.1+15");
        assertThat(strict.preHandle(newHq, new MockHttpServletResponse(), null)).isTrue();
    }

    @Test
    void versionsCompareNumerically() {
        assertThat(SubscriptionAccessGuard.compare(SubscriptionAccessGuard.parseVersion("1.10.0"),
                SubscriptionAccessGuard.parseVersion("1.4.2"))).isPositive();
        assertThat(SubscriptionAccessGuard.compare(SubscriptionAccessGuard.parseVersion("1.4.2+12"),
                SubscriptionAccessGuard.parseVersion("1.4.2"))).isZero();
        assertThat(SubscriptionAccessGuard.compare(SubscriptionAccessGuard.parseVersion("junk"),
                SubscriptionAccessGuard.parseVersion("1.0"))).isNegative();
    }

    // -------------------------------------------------------------------------

    private void tenantUser(SubscriptionStage stage) {
        when(gate.stageOf(ORG)).thenReturn(stage);
        RequestContext.set(new RequestContext.Principal(5L, "asha@duka", false, 10L, 20L, null, ORG));
    }

    private boolean pass(String method, String path) {
        return guard.preHandle(request(method, path), new MockHttpServletResponse(), null);
    }

    private static MockHttpServletRequest request(String method, String path) {
        return new MockHttpServletRequest(method, path);
    }

    private static Entitlement entitlement(boolean orbixHq) {
        return new Entitlement(PlanCode.BASIC, false, orbixHq, false, null, null, null, null, null, null,
                7, 7, ZoneId.of("Africa/Dar_es_Salaam"));
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<PermissionResolver> resolverProvider(PermissionResolver r) {
        ObjectProvider<PermissionResolver> p = mock(ObjectProvider.class);
        when(p.getIfAvailable()).thenReturn(r);
        return p;
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<SubscriptionGate> provider(SubscriptionGate gate) {
        ObjectProvider<SubscriptionGate> p = mock(ObjectProvider.class);
        when(p.getIfAvailable()).thenReturn(gate);
        return p;
    }
}
