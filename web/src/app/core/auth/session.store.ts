import { Injectable, computed, signal } from '@angular/core';
import { AuthUser } from './auth.model';
import { SubscriptionSummary } from '../../features/admin/platform/subscription.model';

/**
 * Holds the authenticated session: access token, refresh token, the active branch uid (sent as the
 * X-Branch-Uid override header per ARCHITECTURE §5), the user profile, and the effective permission
 * codes hydrated from GET /auth/me after login (Slice 3). Persisted to sessionStorage so a page
 * refresh keeps the session. The branch selector that switches `activeBranchUid` lands in Slice 5.
 */
@Injectable({ providedIn: 'root' })
export class SessionStore {
  private readonly accessTokenSig = signal<string | null>(
    sessionStorage.getItem('erp.accessToken'),
  );
  private readonly refreshTokenSig = signal<string | null>(
    sessionStorage.getItem('erp.refreshToken'),
  );
  private readonly activeBranchUidSig = signal<string | null>(
    sessionStorage.getItem('erp.activeBranchUid'),
  );
  private readonly userSig = signal<AuthUser | null>(this.readUser());
  /**
   * The tenant the platform operator has ENTERED (owner, 2026-11-07), or null at home. Kept beside
   * activeBranchUid: the entered branch is not one of the operator's own assignments, so the shell
   * cannot name it from /auth/my-branches, and the banner must survive a page refresh.
   */
  private readonly platformTenantSig = signal<EnteredTenant | null>(this.readPlatformTenant());
  readonly platformTenant = this.platformTenantSig.asReadonly();
  private readonly permissionsSig = signal<string[]>(this.readPermissions());

  /** ADR-0069: the tenant's plan summary from /auth/me; null when unrestricted or the platform operator. */
  // Persisted like the permissions: a reload or a typed URL runs the route guards before
  // GET /auth/me returns, and the guards need lockedModules to send a user to "Not in your plan".
  private readonly subscriptionSig = signal<SubscriptionSummary | null>(this.readSubscription());
  readonly subscription = this.subscriptionSig.asReadonly();

  readonly accessToken = this.accessTokenSig.asReadonly();
  readonly refreshToken = this.refreshTokenSig.asReadonly();
  readonly activeBranchUid = this.activeBranchUidSig.asReadonly();
  readonly user = this.userSig.asReadonly();
  readonly permissions = this.permissionsSig.asReadonly();
  readonly isAuthenticated = computed(() => this.accessTokenSig() !== null);
  /** ADM-02: the signed-in user must replace an administrator-set password before working. */
  readonly mustChangePassword = computed(() => this.userSig()?.mustChangePassword === true);

  /**
   * True when the session user is root (root bypasses all permission checks) OR the user holds the
   * given permission code in their effective permission set. Returns false when not authenticated.
   */
  hasPermission(code: string): boolean {
    return this.user()?.isRoot === true || this.permissionsSig().includes(code);
  }

  /** Store a full session after login/refresh. */
  setSession(accessToken: string, refreshToken: string, user: AuthUser): void {
    // P6-3 (ADR-0062). The sessionStorage keys are fixed strings, so anything left by a PREVIOUS
    // session in this tab survives into the next one. The sharp case is `erp.activeBranchUid`: sign
    // in as someone from another tenant without a clean logout — expiry, a crash, a closed dialog —
    // and the stale branch uid is sent as X-Branch-Uid on the new session's very first request.
    // Since P3-1 that is refused rather than leaked, but a 403 on every screen reads to the user as
    // a broken product, not as a boundary.
    //
    // Keyed on the session OWNER rather than on the tenant: the uid is already here at this point,
    // whereas the organisation is not on AuthUser, and a different user is the superset of the case
    // we care about — it catches a tenant switch AND a colleague signing in at the same terminal.
    const previousOwner = sessionStorage.getItem('erp.sessionOwner');
    if (previousOwner && previousOwner !== user.uid) {
      this.clear();
    }
    sessionStorage.setItem('erp.sessionOwner', user.uid);

    this.setAccessToken(accessToken);
    this.setItem('erp.refreshToken', refreshToken, this.refreshTokenSig);
    this.userSig.set(user);
    sessionStorage.setItem('erp.user', JSON.stringify(user));
    this.setActiveBranchUid(user.activeBranchUid);
  }

  /** Store the effective permission codes returned by GET /auth/me. */
  setPermissions(codes: string[]): void {
    this.permissionsSig.set(codes);
    sessionStorage.setItem('erp.permissions', JSON.stringify(codes));
  }

  setSubscription(summary: SubscriptionSummary | null): void {
    this.subscriptionSig.set(summary);
    if (summary) {
      sessionStorage.setItem('erp.subscription', JSON.stringify(summary));
    } else {
      sessionStorage.removeItem('erp.subscription');
    }
  }

  setAccessToken(token: string | null): void {
    this.setItem('erp.accessToken', token, this.accessTokenSig);
  }

  setPlatformTenant(t: EnteredTenant | null): void {
    this.platformTenantSig.set(t);
    if (t) {
      sessionStorage.setItem('erp.platformTenant', JSON.stringify(t));
    } else {
      sessionStorage.removeItem('erp.platformTenant');
    }
  }

  setActiveBranchUid(uid: string | null): void {
    this.setItem('erp.activeBranchUid', uid, this.activeBranchUidSig);
  }

  clear(): void {
    this.accessTokenSig.set(null);
    this.refreshTokenSig.set(null);
    this.activeBranchUidSig.set(null);
    this.userSig.set(null);
    this.permissionsSig.set([]);
    this.platformTenantSig.set(null);
    this.subscriptionSig.set(null);
    [
      'erp.accessToken',
      'erp.refreshToken',
      'erp.activeBranchUid',
      'erp.user',
      'erp.permissions',
      'erp.subscription',
      'erp.sessionOwner',
      'erp.platformTenant',
    ].forEach((k) => sessionStorage.removeItem(k));
  }

  private setItem(
    key: string,
    value: string | null,
    sig: { set: (v: string | null) => void },
  ): void {
    sig.set(value);
    if (value) {
      sessionStorage.setItem(key, value);
    } else {
      sessionStorage.removeItem(key);
    }
  }

  private readPlatformTenant(): EnteredTenant | null {
    const raw = sessionStorage.getItem('erp.platformTenant');
    if (!raw) return null;
    try {
      return JSON.parse(raw) as EnteredTenant;
    } catch {
      return null;
    }
  }

  private readUser(): AuthUser | null {
    const raw = sessionStorage.getItem('erp.user');
    return raw ? (JSON.parse(raw) as AuthUser) : null;
  }

  private readSubscription(): SubscriptionSummary | null {
    const raw = sessionStorage.getItem('erp.subscription');
    if (!raw) return null;
    try {
      return JSON.parse(raw) as SubscriptionSummary;
    } catch {
      return null;
    }
  }

  private readPermissions(): string[] {
    const raw = sessionStorage.getItem('erp.permissions');
    return raw ? (JSON.parse(raw) as string[]) : [];
  }
}

/** A tenant the platform operator has entered (owner, 2026-11-07). */
export interface EnteredTenant {
  organisationUid: string;
  organisationName: string;
  branchUid: string;
  branchName: string;
  branchCode: string;
}
