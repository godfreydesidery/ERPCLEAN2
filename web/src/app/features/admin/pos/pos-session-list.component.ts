import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { catchError, debounceTime, distinctUntilChanged, map, merge, of, skip, Subject, switchMap } from 'rxjs';
import { PageMeta } from '../../../core/api/api-response.model';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { Company } from '../models/company.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { BranchService } from '../branch/branch.service';
import { Branch } from '../models/branch.model';
import { UidPickerComponent, UidOption } from '../../../shared/uid-picker/uid-picker.component';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';
import { UserService } from '../user/user.service';
import { PosService } from './pos.service';
import type { PosSessionPage } from './pos.service';
import { LastTillCountDto, OpenSessionRequest, PosSessionDto, PosSessionStatus, PosTillDto } from './models/pos.model';
import { AppDatePipe } from '../../../shared/app-date.pipe';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';
const DEFAULT_SIZE = 20;

/** A shift open longer than this was forgotten. The server's alert uses the same figure. */
const LEFT_OPEN_HOURS = 24;

/** A closed shift nobody has reconciled for this many days is marked. */
const WAITING_DAYS = 2;

/** '' = every status. */
type StatusFilter = PosSessionStatus | '';

interface LoadTrigger { page: number }

/**
 * POS Session list screen. Company scope, paged.
 * Inline "Open session" form: till picker + opening float.
 * Row actions: view/x-read, close, reconcile — gated by status + perms.
 * Gated: POS.SESSION.VIEW / POS.SESSION.OPEN / POS.SESSION.CLOSE / POS.SESSION.RECONCILE.
 */
@Component({
  selector: 'app-pos-session-list',
  imports: [RequiredFieldsDirective, EnumLabelPipe, AppDatePipe, FormsModule, RouterLink, DecimalPipe, PaginatorComponent, UidPickerComponent],
  templateUrl: './pos-session-list.component.html',
  styleUrl: './pos-session-list.component.scss',
})
export class PosSessionListComponent {
  private readonly posService = inject(PosService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly branchService = inject(BranchService);
  private readonly userService = inject(UserService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  // ── Company context ────────────────────────────────────────────────────────
  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  // ── Branch context (needed for listTills which requires branchId) ──────────
  readonly branches = signal<Branch[]>([]);
  readonly activeBranchId = signal<string | undefined>(undefined);
  /** Branch chosen on-screen — drives which branch's tills are offered when opening a session. */
  readonly selectedBranchId = signal<string>('');
  /** True when branches could not be loaded (e.g. missing BRANCH.VIEW) — shown as a calm note. */
  readonly branchesError = signal(false);

  // ── List state ─────────────────────────────────────────────────────────────
  readonly rows = signal<PosSessionDto[]>([]);
  readonly meta = signal<PageMeta>({ page: 0, size: DEFAULT_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('idle');
  readonly currentPage = signal(0);

  /**
   * Status filter, defaulted to OPEN. A supervisor comes to this screen because
   * a till is stuck, and the only rows that matter then are the ones still open —
   * unfiltered they sit behind every session the company has ever run.
   */
  readonly statusFilter = signal<StatusFilter>('OPEN');

  /**
   * Cashier display names by user id, so a stranded session can be traced to a
   * person. Best-effort: without USER.VIEW the column falls back to a dash — a
   * raw internal id is no use to anyone.
   */
  readonly cashierNames = signal<Record<string, string>>({});

  // ── Tills for picker ───────────────────────────────────────────────────────
  readonly tills = signal<PosTillDto[]>([]);
  readonly tillOptions = computed<UidOption[]>(() =>
    // Phone tills (ADR-0074) open only for their own user, from the OrbixHQ app.
    this.tills().filter((t) => t.status === 'ACTIVE' && !t.mobileUserId)
      .map((t) => ({ uid: t.uid, label: t.name })),
  );

  // ── Open-session form ──────────────────────────────────────────────────────
  readonly showOpenForm = signal(false);
  readonly newTillUid = signal('');
  readonly newOpeningFloat = signal('0.00');
  readonly opening = signal(false);
  readonly openError = signal<string | null>(null);
  /** ADR-0092: cash the last shift left on the chosen till, offered as the opening float. */
  readonly lastCount = signal<LastTillCountDto | null>(null);

  /** uid → how long, for the shifts on this page that were left open. */
  readonly leftOpen = computed<Record<string, string>>(() => {
    const now = Date.now();
    const out: Record<string, string> = {};
    for (const s of this.rows()) {
      const hours = s.status === 'OPEN' && s.openedAt ? Math.floor((now - Date.parse(s.openedAt)) / 3_600_000) : 0;
      if (hours >= LEFT_OPEN_HOURS) {
        out[s.uid] = hours < 48 ? `${hours} hours` : `${Math.floor(hours / 24)} days`;
      }
    }
    return out;
  });
  /** uid → how long, for the closed shifts on this page still waiting to be reconciled. */
  readonly waiting = computed<Record<string, string>>(() => {
    const now = Date.now();
    const out: Record<string, string> = {};
    for (const s of this.rows()) {
      const days = s.status === 'CLOSED' && s.closedAt ? Math.floor((now - Date.parse(s.closedAt)) / 86_400_000) : 0;
      if (days >= WAITING_DAYS) out[s.uid] = `${days} days`;
    }
    return out;
  });
  readonly leftOpenCount = computed(() => Object.keys(this.leftOpen()).length);

  // ── Row busy (close / reconcile) ───────────────────────────────────────────
  readonly rowBusyUid = signal<string | null>(null);

  private readonly immediateTrigger$ = new Subject<LoadTrigger>();

  readonly canOpen = computed(() => this.session.hasPermission('POS.SESSION.OPEN'));
  readonly canClose = computed(() => this.session.hasPermission('POS.SESSION.CLOSE'));
  readonly canReconcile = computed(() => this.session.hasPermission('POS.SESSION.RECONCILE'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.rows().length === 0);

  constructor() {
    const companyTrigger$ = toObservable(this.selectedCompanyId).pipe(
      skip(1),
      debounceTime(50),
      distinctUntilChanged(),
      map((): LoadTrigger => ({ page: 0 })),
    );

    const statusTrigger$ = toObservable(this.statusFilter).pipe(
      skip(1),
      distinctUntilChanged(),
      map((): LoadTrigger => ({ page: 0 })),
    );

    merge(companyTrigger$, statusTrigger$, this.immediateTrigger$)
      .pipe(
        switchMap(({ page }) => {
          const companyId = this.selectedCompanyId();
          if (!companyId) return [];
          this.state.set('loading');
          this.currentPage.set(page);
          const status = this.statusFilter();
          return this.posService.listSessions(companyId, page, DEFAULT_SIZE, status || undefined);
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: ({ rows, meta }: PosSessionPage) => {
          this.rows.set(rows);
          this.meta.set(meta);
          this.state.set('idle');
        },
        error: (err: unknown) =>
          this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
      });

    toObservable(this.newTillUid)
      .pipe(
        distinctUntilChanged(),
        switchMap((uid) => {
          this.lastCount.set(null);
          return uid ? this.posService.lastTillCount(uid).pipe(catchError(() => of(null))) : of(null);
        }),
        takeUntilDestroyed(),
      )
      .subscribe((last) => this.lastCount.set(last ?? null));

    this.loadCompanies();
    this.loadCashierNames();
  }

  useLastCount(): void {
    const last = this.lastCount();
    if (last) this.newOpeningFloat.set(String(last.countedCashAmount));
  }

  /** Best-effort user directory for the Cashier column. Silent on failure. */
  private loadCashierNames(): void {
    this.userService.list().subscribe({
      next: (users) =>
        this.cashierNames.set(
          Object.fromEntries(users.map((u) => [u.id, u.displayName || u.username])),
        ),
      error: () => this.cashierNames.set({}),
    });
  }

  /** Display name for a session's cashier, or a dash when it can't be resolved. */
  cashierLabel(cashierId: string | null): string {
    if (!cashierId) return '—';
    return this.cashierNames()[cashierId] ?? '—';
  }

  onStatusChange(status: StatusFilter): void {
    this.statusFilter.set(status);
  }

  private loadCompanies(): void {
    this.companyState.set('loading');
    this.organisationService.current().subscribe({
      next: (org) => {
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.companyState.set('idle');
            if (list.length > 0) {
              this.selectedCompanyId.set(list[0].id);
              this.loadBranchesAndTills(list[0].uid, list[0].id);
              this.load(0);
            }
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  /**
   * Load branches for the company, resolve the active branch id from the session,
   * then load tills for that branch. listTills requires branchId (backend @RequestParam).
   */
  private loadBranchesAndTills(companyUid: string, companyId: string): void {
    this.branchesError.set(false);
    this.branchService.list(companyUid).subscribe({
      next: (branchList) => {
        this.branches.set(branchList.filter((b) => b.status === 'ACTIVE'));
        // Use the session's active branch if it belongs to this company, else fall back to the first.
        const activeBranchUid = this.session.activeBranchUid();
        const active = this.branches().find((b) => b.uid === activeBranchUid) ?? this.branches()[0];
        const branchId = active?.id;
        this.activeBranchId.set(branchId);
        this.selectedBranchId.set(branchId ?? '');
        if (branchId) {
          this.loadTills(companyId, branchId);
        }
      },
      error: () => {
        // Non-fatal: till picker will be empty but sessions list can still load.
        this.branches.set([]);
        this.tills.set([]);
        this.branchesError.set(true);
      },
    });
  }

  /** Switch the branch whose tills are offered for opening a session. */
  onBranchChange(branchId: string): void {
    this.selectedBranchId.set(branchId);
    this.newTillUid.set('');
    const companyId = this.selectedCompanyId();
    if (companyId && branchId) {
      this.loadTills(companyId, branchId);
    } else {
      this.tills.set([]);
    }
  }

  private loadTills(companyId: string, branchId: string): void {
    this.posService.listTills(companyId, branchId).subscribe({
      next: (list) => this.tills.set(list),
      error: () => this.tills.set([]),
    });
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    if (id) {
      const company = this.companies().find((c) => c.id === id);
      if (company) this.loadBranchesAndTills(company.uid, id);
      this.load(0);
    }
  }

  load(page: number): void {
    if (!this.selectedCompanyId()) return;
    this.immediateTrigger$.next({ page });
  }

  goToPage(page: number): void { this.load(page); }

  // ── Open session form ──────────────────────────────────────────────────────

  toggleOpenForm(): void {
    this.showOpenForm.update((v) => !v);
    this.openError.set(null);
    if (!this.showOpenForm()) this.resetOpenForm();
  }

  private resetOpenForm(): void {
    this.newTillUid.set('');
    this.newOpeningFloat.set('0.00');
  }

  openSession(): void {
    const tillUid = this.newTillUid().trim();
    // type="number" stores a JS number in the signal; coerce before .trim() to avoid crash.
    const float = String(this.newOpeningFloat() ?? '').trim();

    if (!tillUid) { this.openError.set('Till is required.'); return; }
    if (!float || isNaN(+float) || +float < 0) { this.openError.set('Opening float must be a valid non-negative number.'); return; }

    const request: OpenSessionRequest = { tillUid, openingFloatAmount: float };

    this.opening.set(true);
    this.openError.set(null);

    this.posService.openSession(request).subscribe({
      next: (created) => {
        this.opening.set(false);
        this.resetOpenForm();
        this.showOpenForm.set(false);
        this.alerts.success('Session opened', created.sessionNumber ?? undefined);
        this.load(0);
      },
      error: (err: unknown) => {
        this.openError.set(this.messageFrom(err, 'Could not open session.'));
        this.opening.set(false);
      },
    });
  }

  // ── Display helpers ────────────────────────────────────────────────────────

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
