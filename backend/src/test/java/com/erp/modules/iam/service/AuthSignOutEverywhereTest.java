package com.erp.modules.iam.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.iam.repository.RefreshTokenRepository;
import com.erp.modules.iam.repository.UserBranchRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.security.PermissionResolver;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.auth.AuthenticationException;
import com.erp.platform.security.config.JwtProperties;
import com.erp.platform.security.jwt.JwtService;
import com.erp.platform.security.password.PasswordPolicy;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/** G-33: "sign out all devices" revokes every refresh token of the caller, and only theirs. */
class AuthSignOutEverywhereTest {

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final RefreshTokenRepository refreshTokens = mock(RefreshTokenRepository.class);
    private final AuditService audit = mock(AuditService.class);

    private AuthServiceImpl auth;

    @BeforeEach
    void setUp() {
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(encoder.encode(org.mockito.ArgumentMatchers.anyString())).thenReturn("HASH");
        auth = new AuthServiceImpl(users, refreshTokens, mock(BranchRepository.class),
                mock(CompanyRepository.class), mock(UserBranchRepository.class), encoder,
                mock(JwtService.class), mock(JwtProperties.class), mock(LoginAttemptService.class),
                mock(PermissionResolver.class), mock(OrganisationRepository.class),
                mock(PasswordPolicy.class), audit,
                mock(com.erp.modules.subscription.service.SubscriptionGate.class),
                mock(com.erp.modules.subscription.service.SubscriptionService.class));
    }

    @AfterEach
    void tearDown() {
        RequestContext.clear();
    }

    @Test
    void revokesEveryTokenOfTheCaller_andAudits() {
        AppUser user = new AppUser("owner@duka", "HASH", "Owner");
        ReflectionTestUtils.setField(user, "id", 7L);
        when(users.findScopedById(7L)).thenReturn(Optional.of(user));
        when(refreshTokens.revokeAllForUser(eq(7L), any())).thenReturn(3);
        RequestContext.set(new RequestContext.Principal(7L, "owner@duka", false, null, null, null));

        auth.signOutEverywhere();

        verify(refreshTokens).revokeAllForUser(eq(7L), any());
        ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
        verify(audit).record(event.capture());
        assertThat(event.getValue().action()).isEqualTo(AuditActions.AUTH_SIGN_OUT_ALL);
    }

    @Test
    void withoutASignedInCaller_nothingIsRevoked() {
        assertThatThrownBy(() -> auth.signOutEverywhere())
                .isInstanceOf(AuthenticationException.class);
        verify(refreshTokens, never()).revokeAllForUser(anyLong(), any());
    }
}
