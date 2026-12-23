package com.erp.api;

import com.erp.modules.iam.domain.dto.ChangeOwnPinRequest;
import com.erp.modules.iam.domain.dto.ConfirmOwnPasswordRequest;
import com.erp.modules.iam.domain.dto.ChangeOwnPasswordRequest;
import com.erp.modules.iam.domain.dto.LoginRequest;
import com.erp.modules.iam.domain.dto.MeResponse;
import com.erp.modules.iam.domain.dto.PinLoginRequest;
import com.erp.modules.iam.domain.dto.RefreshRequest;
import com.erp.modules.iam.domain.dto.TokenResponse;
import com.erp.modules.iam.domain.dto.UserBranchDto;
import com.erp.modules.iam.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authentication endpoints (ARCHITECTURE §4). login/refresh/logout are public (permitted in
 * SecurityConfig); {@code /me} requires a valid token. Responses are wrapped in the ApiResponse
 * envelope.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request,
                               HttpServletRequest httpRequest) {
        return auth.login(request.username(), request.password(), httpRequest.getRemoteAddr());
    }

    /**
     * POS sign-in with a waiter's 4-digit PIN (V111). Waiters only — a cashier or manager is told
     * to use their password. Wrong PINs count towards the same lockout as passwords.
     */
    @PostMapping("/pin-login")
    public TokenResponse pinLogin(@Valid @RequestBody PinLoginRequest request,
                                  HttpServletRequest httpRequest) {
        return auth.loginWithPin(request.username(), request.pin(), httpRequest.getRemoteAddr());
    }

    @PostMapping("/refresh")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return auth.refresh(request.refreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshRequest request) {
        auth.logout(request.refreshToken());
    }

    /**
     * "Sign out all devices" (G-33): ends every session the caller has, this one included, by
     * revoking all their refresh tokens. For a lost or shared phone. No permission beyond being
     * signed in: it only ever affects the caller's own sessions.
     */
    @PostMapping("/me/logout-all")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutAll() {
        auth.signOutEverywhere();
    }

    /** The current caller + their effective permissions for the active scope (drives the UI). */
    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public MeResponse me() {
        return auth.me();
    }

    /**
     * Self-service password change (ADM-02 / PAR-14): the current password is required, the new
     * one goes through the password policy, every other session is signed out, and a fresh
     * session is returned for this one.
     */
    @PostMapping("/me/password")
    @PreAuthorize("isAuthenticated()")
    public TokenResponse changeMyPassword(@Valid @RequestBody ChangeOwnPasswordRequest request,
                                          HttpServletRequest httpRequest) {
        return auth.changeOwnPassword(request.currentPassword(), request.newPassword(),
                httpRequest.getRemoteAddr());
    }

    /**
     * "It is me" at a shared till (ADR-0067 D-4): the signed-in user re-types their own password.
     * A wrong one counts towards lockout like a failed sign-in; nothing is issued.
     */
    @PostMapping("/me/confirm-password")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmMyPassword(@Valid @RequestBody ConfirmOwnPasswordRequest request,
                                  HttpServletRequest httpRequest) {
        auth.confirmOwnPassword(request.password(), httpRequest.getRemoteAddr());
    }

    /** A waiter sets or changes their own POS PIN, proving it with the current PIN or password. */
    @PostMapping("/me/pin")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeMyPin(@Valid @RequestBody ChangeOwnPinRequest request,
                            HttpServletRequest httpRequest) {
        auth.changeOwnPin(request.currentSecret(), request.newPin(), httpRequest.getRemoteAddr());
    }

    /** The caller's own switchable branches (ADR-0003 D-6) — self-scoped, no USER.VIEW required. */
    @GetMapping("/my-branches")
    @PreAuthorize("isAuthenticated()")
    public List<UserBranchDto> myBranches() {
        return auth.myBranches();
    }
}
