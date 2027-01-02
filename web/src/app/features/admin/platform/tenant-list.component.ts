import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';
import { AuthService } from '../../../core/auth/auth.service';
import { CreateTenantRequest, TenantSummary } from './tenant.model';
import { TenantService } from './tenant.service';
import { SetupCheckService, TenantHealth } from '../setup-check/setup-check.service';
import { SubscriptionService } from './subscription.service';
import { PlanCode, PlanDefinition, stageLabel, stageTagClass } from './subscription.model';
import { BrandThemeService } from '../../../core/theme/brand-theme.service';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { AppDatePipe } from '../../../shared/app-date.pipe';

type ConfirmAction = 'suspend' | 'resume';

/**
 * Platform console: every tenant on this instance, plus provisioning of a new one. Reachable only
 * with ORG.CREATE (the backend gate on both the list and the create endpoint); suspend/reactivate
 * additionally need ORG.SUSPEND. Server error strings are shown as given.
 */
@Component({
  selector: 'app-tenant-list',
  imports: [AppDatePipe, ModalComponent, FormsModule, RouterLink],
  templateUrl: './tenant-list.component.html',
  styleUrl: './tenant-list.component.scss',
})
export class TenantListComponent {
  private readonly service = inject(TenantService);
  private readonly session = inject(SessionStore);
  private readonly auth = inject(AuthService);
  private readonly subscriptions = inject(SubscriptionService);
  private readonly brand = inject(BrandThemeService);
  private readonly setupCheck = inject(SetupCheckService);
  readonly stageLabel = stageLabel;
  readonly stageTagClass = stageTagClass;

  readonly tenants = signal<TenantSummary[]>([]);
  readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  /** By tenant uid (ADR-0094). Read apart from the list, which does not wait for it. */
  readonly health = signal<Record<string, TenantHealth>>({});
  readonly healthFailed = signal(false);
  readonly canSuspend = computed(() => this.session.hasPermission('ORG.SUSPEND'));

  // ── Filter (client-side; the list is every tenant on the server) ──
  readonly searchText = signal('');
  readonly statusFilter = signal<'ALL' | 'ACTIVE' | 'INACTIVE'>('ALL');
  readonly filteredTenants = computed(() => {
    const q = this.searchText().trim().toLowerCase();
    const status = this.statusFilter();
    return this.tenants().filter(
      (t) =>
        (status === 'ALL' || t.status === status) &&
        (!q || t.name.toLowerCase().includes(q) || (t.alias ?? '').toLowerCase().includes(q)),
    );
  });
  readonly filterActive = computed(
    () => this.searchText().trim() !== '' || this.statusFilter() !== 'ALL',
  );

  clearFilter(): void {
    this.searchText.set('');
    this.statusFilter.set('ALL');
  }
  /** Root only: switching into another tenant is the platform operator's, read and write. */
  readonly canEnter = computed(() => this.session.user()?.isRoot === true);
  readonly entering = signal<string | null>(null);

  // ── Platform organisation (owner, 2026-11-07) ──
  /** True for the platform organisation's row: never entered, suspended or exported. */
  isPlatform(t: TenantSummary): boolean {
    return t.alias === 'platform';
  }
  /** Plan column text: the plan's display name, or the unrestricted note when none is assigned. */
  planName(t: TenantSummary): string {
    if (!t.planCode) return 'No plan (unrestricted)';
    return t.planCode.charAt(0) + t.planCode.slice(1).toLowerCase();
  }
  /** The organisation the operator is in, which the move would leave. */
  readonly homeTenant = computed(() => this.tenants().find((t) => t.current) ?? null);
  /** Offered to root, at home, while no platform organisation exists. */
  readonly canCreatePlatform = computed(
    () =>
      this.canEnter() &&
      this.state() === 'ready' &&
      this.session.platformTenant() === null &&
      !this.tenants().some((t) => t.alias === 'platform') &&
      this.homeTenant() !== null,
  );
  readonly platformDialogOpen = signal(false);
  readonly platformConfirm = signal('');
  readonly platformSaving = signal(false);
  readonly platformError = signal<string | null>(null);
  readonly enterError = signal<string | null>(null);

  // Suspend / reactivate confirm
  readonly confirmTarget = signal<TenantSummary | null>(null);
  readonly confirmAction = signal<ConfirmAction>('suspend');
  readonly acting = signal(false);
  readonly actionError = signal<string | null>(null);

  // Create form
  readonly showForm = signal(false);
  readonly submitted = signal(false);
  readonly saving = signal(false);
  readonly formError = signal<string | null>(null);
  /** Set after a successful create: the sign-in name to hand to the new administrator. */
  readonly created = signal<{ organisationName: string; signInName: string } | null>(null);

  readonly organisationName = signal('');
  readonly timeZone = signal('');
  readonly companyCode = signal('');
  readonly companyName = signal('');
  readonly companyLegalName = signal('');
  readonly companyTaxId = signal('');
  readonly companyVrn = signal('');
  readonly branchCode = signal('');
  readonly branchName = signal('');
  readonly adminUsername = signal('');
  readonly adminDisplayName = signal('');
  readonly adminPassword = signal('');
  readonly priceListCode = signal('');
  readonly priceListName = signal('');
  /** 'yes' | 'no' | '' (unanswered). Required whenever a price list is named. */
  readonly priceListIncludesVat = signal<'yes' | 'no' | ''>('');
  readonly walkInCustomerName = signal('');
  readonly posTillName = signal('');
  readonly baseCurrency = signal('');
  readonly defaultCurrency = signal('');
  readonly enabledCurrencies = signal('');
  /** Required: the tenant starts a 14-day trial on this plan (ADR-0069). */
  readonly planCode = signal<PlanCode | ''>('');
  readonly addOnRestaurant = signal(false);
  readonly addOnOrbixHq = signal(false);
  readonly plans = signal<PlanDefinition[]>([]);
  readonly plansError = signal(false);

  /**
   * Guard for single-customer servers (owner, 2026-11-07). While this server holds only ONE
   * organisation, creating another turns a customer's own server into a shared one, which cannot
   * easily be undone. So the operator must type the current organisation's exact name first. On a
   * real shared server this only applies to the very first customer.
   */
  readonly sharedConfirm = signal('');
  readonly onlyOrganisation = computed<TenantSummary | null>(() =>
    this.state() === 'ready' && this.tenants().length === 1 ? this.tenants()[0] : null,
  );
  readonly sharedConfirmError = computed<string | null>(() => {
    // Fail closed: without the list we cannot tell how many organisations exist.
    if (this.state() !== 'ready') return 'The tenant list must load before a new organisation can be created.';
    const only = this.onlyOrganisation();
    if (!only) return null;
    return this.sharedConfirm().trim() === only.name ? null : `Type "${only.name}" exactly to confirm.`;
  });

  readonly priceListNamed = computed(
    () => this.priceListCode().trim() !== '' || this.priceListName().trim() !== '',
  );

  readonly usernameError = computed(() => {
    const u = this.adminUsername().trim();
    if (!u) return 'Enter a username for the administrator.';
    if (u.includes('@')) {
      return "Enter only the first part of the username, without '@'. The organisation's sign-in alias is added automatically.";
    }
    return null;
  });
  readonly passwordError = computed(() =>
    this.adminPassword().length < 12 ? 'The password must be at least 12 characters.' : null,
  );
  readonly priceListVatError = computed(() =>
    this.priceListNamed() && this.priceListIncludesVat() === ''
      ? 'Say whether the prices on this list include VAT.'
      : null,
  );
  readonly priceListPairError = computed(() => {
    const code = this.priceListCode().trim();
    const name = this.priceListName().trim();
    if ((code && !name) || (!code && name)) {
      return 'Enter both a price list code and a price list name, or leave both empty.';
    }
    return null;
  });

  constructor() {
    this.load();
  }

  load(): void {
    this.state.set('loading');
    this.service.list().subscribe({
      next: (rows) => {
        this.tenants.set(rows);
        this.state.set('ready');
        this.loadHealth();
      },
      error: () => this.state.set('error'),
    });
  }

  private loadHealth(): void {
    this.healthFailed.set(false);
    this.setupCheck.tenants().subscribe({
      next: (rows) => this.health.set(Object.fromEntries(rows.map((h) => [h.organisationUid, h]))),
      error: () => this.healthFailed.set(true),
    });
  }

  /** Full reload, so every cached list and permission set is rebuilt. A seam for specs. */
  protected navigate(url: string): void {
    window.location.assign(url);
  }

  // ── Create the platform organisation (owner, 2026-11-07) ─────────────────

  openPlatformDialog(): void {
    this.platformConfirm.set('');
    this.platformError.set(null);
    this.platformDialogOpen.set(true);
    setTimeout(() => document.getElementById('platformConfirm')?.focus(), 0);
  }

  closePlatformDialog(): void {
    if (this.platformSaving()) return;
    this.platformDialogOpen.set(false);
  }

  readonly platformConfirmOk = computed(
    () => this.homeTenant() !== null && this.platformConfirm().trim() === this.homeTenant()!.name,
  );

  /**
   * One click: the server creates Platform and moves this account into it, then signs it out
   * everywhere. Sign out here too, so the next sign-in lands in Platform.
   */
  createPlatform(): void {
    if (this.platformSaving() || !this.platformConfirmOk()) return;
    this.platformSaving.set(true);
    this.platformError.set(null);
    this.service.createPlatform(this.platformConfirm().trim()).subscribe({
      next: () => {
        this.auth.logout().subscribe({
          next: () => this.navigate('/login'),
          error: () => this.navigate('/login'),
        });
      },
      error: (err) => {
        this.platformSaving.set(false);
        this.platformError.set(this.messageFrom(err, 'Could not create the platform organisation.'));
      },
    });
  }

  // ── Enter a tenant (owner, 2026-11-07) ────────────────────────────────────

  /**
   * Switches into the tenant's default branch and reloads the app, so every screen, cached list
   * and permission set is rebuilt for that tenant. Everything done inside is recorded on the
   * tenant's own audit trail by the server.
   */
  enter(t: TenantSummary): void {
    if (this.entering()) return;
    this.enterError.set(null);
    this.entering.set(t.uid);
    this.service.entry(t.uid).subscribe({
      next: (e) => {
        this.session.setPlatformTenant({
          organisationUid: e.organisationUid,
          organisationName: e.organisationName,
          branchUid: e.branchUid,
          branchName: e.branchName,
          branchCode: e.branchCode,
        });
        this.session.setActiveBranchUid(e.branchUid);
        this.navigate('/admin/home');
      },
      error: (err) => {
        this.entering.set(null);
        this.enterError.set(this.messageFrom(err, 'Could not open this organisation.'));
      },
    });
  }

  // ── Suspend / reactivate ──────────────────────────────────────────────────

  askConfirm(t: TenantSummary, action: ConfirmAction): void {
    this.actionError.set(null);
    this.confirmAction.set(action);
    this.confirmTarget.set(t);
    setTimeout(() => document.getElementById('tenantConfirmCancel')?.focus(), 0);
  }

  cancelConfirm(): void {
    if (this.acting()) return;
    this.confirmTarget.set(null);
    this.actionError.set(null);
  }

  confirm(): void {
    const t = this.confirmTarget();
    if (!t || this.acting()) return;
    this.acting.set(true);
    this.actionError.set(null);
    const call =
      this.confirmAction() === 'suspend' ? this.service.suspend(t.uid) : this.service.resume(t.uid);
    call.subscribe({
      next: () => {
        this.acting.set(false);
        this.confirmTarget.set(null);
        this.load();
      },
      error: (err) => {
        this.acting.set(false);
        this.actionError.set(this.messageFrom(err, 'Could not change the status of this organisation.'));
      },
    });
  }

  // ── Brand colour (V118; owner 2026-12-02: Orbix sets each client's colour) ──

  /** The product default, shown in the picker when a tenant has no colour of its own. */
  readonly defaultBrandColor = '#2563eb';
  readonly brandTarget = signal<TenantSummary | null>(null);
  readonly brandValue = signal(this.defaultBrandColor);
  readonly brandSaving = signal(false);
  readonly brandError = signal<string | null>(null);
  readonly brandValid = computed(() => /^#[0-9a-fA-F]{6}$/.test(this.brandValue().trim()));

  openBrand(t: TenantSummary): void {
    this.brandError.set(null);
    this.brandValue.set(t.brandColor ?? this.defaultBrandColor);
    this.brandTarget.set(t);
    setTimeout(() => document.getElementById('tenantBrandHex')?.focus(), 0);
  }

  cancelBrand(): void {
    if (this.brandSaving()) return;
    this.brandTarget.set(null);
    this.brandError.set(null);
  }

  /** Saves the picked colour, or with `clear` returns the tenant to the product default. */
  saveBrand(clear = false): void {
    const t = this.brandTarget();
    if (!t || this.brandSaving()) return;
    if (!clear && !this.brandValid()) {
      this.brandError.set('Enter # followed by six hex digits, for example #2563eb.');
      return;
    }
    this.brandSaving.set(true);
    this.brandError.set(null);
    this.service.setBrandColor(t.uid, clear ? null : this.brandValue().trim()).subscribe({
      next: (org) => {
        this.brandSaving.set(false);
        this.brandTarget.set(null);
        // The organisation being worked in right now repaints at once; others on their next load.
        if (t.current) this.brand.apply(org.brandColor ?? null);
        this.load();
      },
      error: (err) => {
        this.brandSaving.set(false);
        this.brandError.set(this.messageFrom(err, 'Could not save the brand colour.'));
      },
    });
  }

  // ── Create ────────────────────────────────────────────────────────────────

  openForm(): void {
    this.created.set(null);
    this.formError.set(null);
    this.submitted.set(false);
    this.sharedConfirm.set('');
    this.showForm.set(true);
    this.loadPlans();
  }

  /** The plan catalogue for the Plan select; fetched when the form opens. */
  loadPlans(): void {
    this.plansError.set(false);
    this.subscriptions.catalogue().subscribe({
      next: (c) => this.plans.set([...c.plans].sort((a, b) => a.rank - b.rank)),
      error: () => this.plansError.set(true),
    });
  }

  closeForm(): void {
    if (this.saving()) return;
    this.showForm.set(false);
  }

  /** Builds the request, omitting blank optional fields. */
  buildRequest(): CreateTenantRequest {
    const opt = (s: string): string | undefined => s.trim() || undefined;
    const currencies = this.enabledCurrencies()
      .split(/[\s,]+/)
      .map((c) => c.trim().toUpperCase())
      .filter((c) => c.length > 0);
    return {
      organisationName: this.organisationName().trim(),
      timeZone: opt(this.timeZone()),
      companyCode: this.companyCode().trim(),
      companyName: this.companyName().trim(),
      companyLegalName: opt(this.companyLegalName()),
      companyTaxId: opt(this.companyTaxId()),
      companyVrn: opt(this.companyVrn()),
      branchCode: this.branchCode().trim(),
      branchName: this.branchName().trim(),
      adminUsername: this.adminUsername().trim(),
      adminPassword: this.adminPassword(),
      adminDisplayName: opt(this.adminDisplayName()),
      baseCurrency: opt(this.baseCurrency())?.toUpperCase(),
      defaultCurrency: opt(this.defaultCurrency())?.toUpperCase(),
      enabledCurrencies: currencies.length > 0 ? currencies : undefined,
      priceListCode: opt(this.priceListCode()),
      priceListName: opt(this.priceListName()),
      priceListIncludesVat: this.priceListNamed() ? this.priceListIncludesVat() === 'yes' : undefined,
      walkInCustomerName: opt(this.walkInCustomerName()),
      posTillName: opt(this.posTillName()),
      planCode: this.planCode() || undefined,
      addOnRestaurant: this.addOnRestaurant(),
      addOnOrbixHq: this.addOnOrbixHq(),
    };
  }

  requiredMissing(): boolean {
    return [
      this.organisationName(),
      this.companyCode(),
      this.companyName(),
      this.branchCode(),
      this.branchName(),
      this.planCode(),
    ].some((v) => !v.trim());
  }

  hasErrors(): boolean {
    return (
      this.requiredMissing() ||
      this.usernameError() !== null ||
      this.passwordError() !== null ||
      this.priceListPairError() !== null ||
      this.priceListVatError() !== null ||
      this.sharedConfirmError() !== null
    );
  }

  create(): void {
    this.submitted.set(true);
    this.formError.set(null);
    if (this.saving()) return;
    if (this.hasErrors()) {
      this.formError.set('Please correct the fields marked below.');
      return;
    }
    this.saving.set(true);
    const request = this.buildRequest();
    this.service.create(request).subscribe({
      next: (org) => {
        this.saving.set(false);
        this.created.set({
          organisationName: org.name,
          signInName: org.alias ? `${request.adminUsername}@${org.alias}` : request.adminUsername,
        });
        this.resetForm();
        this.showForm.set(false);
        this.load();
      },
      error: (err) => {
        this.saving.set(false);
        this.formError.set(this.messageFrom(err, 'Could not create the organisation.'));
      },
    });
  }

  private resetForm(): void {
    [
      this.organisationName, this.timeZone, this.companyCode, this.companyName, this.companyLegalName,
      this.companyTaxId, this.companyVrn, this.branchCode, this.branchName, this.adminUsername,
      this.adminDisplayName, this.adminPassword, this.priceListCode, this.priceListName,
      this.walkInCustomerName, this.posTillName, this.baseCurrency, this.defaultCurrency,
      this.enabledCurrencies,
    ].forEach((s) => s.set(''));
    this.priceListIncludesVat.set('');
    this.planCode.set('');
    this.addOnRestaurant.set(false);
    this.addOnOrbixHq.set(false);
    this.sharedConfirm.set('');
    this.submitted.set(false);
  }

  private messageFrom(err: unknown, fallback: string): string {
    const errors = (err as { error?: { errors?: string[] } })?.error?.errors;
    return errors?.length ? errors.join(' ') : fallback;
  }
}
