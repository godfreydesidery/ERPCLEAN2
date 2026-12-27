import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { catchError, forkJoin, map, of, switchMap } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { todayLocal } from '../../../shared/date.util';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { BranchService } from '../branch/branch.service';
import { PosService } from '../pos/pos.service';
import { ReportFilterOptionsService } from '../reporting/report-filter-options.service';
import { SessionSearchRow, SessionStatus } from './models/session-report.model';
import { SessionReportService } from './session-report.service';

const PAGE_SIZE = 20;

/** `yyyy-MM-dd` of the day `days` before `isoDate`. */
export function daysBefore(isoDate: string, days: number): string {
  const d = new Date(`${isoDate}T00:00:00`);
  d.setDate(d.getDate() - days);
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${d.getFullYear()}-${m}-${day}`;
}

/**
 * Session Reports: find a till session (by dates, branch, till, status, or session number /
 * till / cashier text) and open its report. Route: /admin/restaurant/sessions.
 * Gate: POS.SESSION.VIEW (the Z-read's code; the route guard and the endpoint agree).
 */
@Component({
  selector: 'app-session-reports',
  imports: [FormsModule, RouterLink, UidPickerComponent, AppDatePipe],
  templateUrl: './session-reports.component.html',
})
export class SessionReportsComponent implements OnInit {
  private readonly service = inject(SessionReportService);
  private readonly filterOptions = inject(ReportFilterOptionsService);
  private readonly pos = inject(PosService);
  private readonly branchService = inject(BranchService);
  private readonly session = inject(SessionStore);

  readonly canView = computed(() => this.session.hasPermission('POS.SESSION.VIEW'));

  // Filters
  readonly fromDate = signal(daysBefore(todayLocal(), 6));
  readonly toDate = signal(todayLocal());
  readonly branchUid = signal('');
  readonly tillUid = signal('');
  readonly status = signal<SessionStatus | ''>('');
  readonly q = signal('');

  readonly branchOptions = signal<UidOption[]>([]);
  /** Tills of the chosen branch; empty (and the filter hidden) until a branch is known (W9). */
  readonly tillOptions = signal<UidOption[]>([]);
  private companyId = '';
  /** Branch uid to numeric id: the till list is asked for by id. */
  private branchIds = new Map<string, string>();

  // Results
  readonly rows = signal<SessionSearchRow[]>([]);
  readonly page = signal(0);
  readonly total = signal(0);
  readonly hasNext = signal(false);
  readonly state = signal<'idle' | 'loading' | 'loaded' | 'error'>('idle');
  readonly error = signal<string | null>(null);

  ngOnInit(): void {
    if (!this.canView()) return;
    const company$ = this.filterOptions.company();
    forkJoin({
      company: company$,
      options: this.filterOptions.branchOptions(company$),
      branches: company$.pipe(
        switchMap((c) => (c ? this.branchService.list(c.uid) : of([]))),
        map((list) => new Map(list.map((b) => [b.uid, b.id]))),
        catchError(() => of(new Map<string, string>())),
      ),
    }).subscribe({
      next: ({ company, options, branches }) => {
        this.companyId = company?.id ?? '';
        this.branchIds = branches;
        this.branchOptions.set(options);
        // With one branch there is no branch box, so its tills are offered at once.
        if (options.length === 1) this.loadTills(options[0].uid);
        else if (this.branchUid()) this.loadTills(this.branchUid());
      },
      error: () => undefined,
    });
    this.search();
  }

  onBranchChange(uid: string): void {
    this.branchUid.set(uid);
    this.tillUid.set('');
    this.tillOptions.set([]);
    if (uid) this.loadTills(uid);
  }

  /** The till filter is optional: when the list cannot be read it is simply not offered. */
  private loadTills(branchUid: string): void {
    const branchId = this.branchIds.get(branchUid);
    if (!this.companyId || !branchId || !this.session.hasPermission('POS.TILL.VIEW')) return;
    this.pos.listTills(this.companyId, branchId).subscribe({
      next: (tills) => {
        // A slow answer for a branch that is no longer chosen is dropped.
        if (this.branchOptions().length > 1 && this.branchUid() !== branchUid) return;
        this.tillOptions.set(tills.map((t) => ({ uid: t.uid, label: t.name })));
      },
      error: () => undefined,
    });
  }

  search(page = 0): void {
    if (!this.fromDate() || !this.toDate()) {
      this.error.set('Choose the dates to search.');
      return;
    }
    if (this.toDate() < this.fromDate()) {
      this.error.set('The end date is before the start date.');
      return;
    }
    this.error.set(null);
    this.state.set('loading');
    this.service
      .search(
        {
          fromDate: this.fromDate(),
          toDate: this.toDate(),
          branchUid: this.branchUid() || null,
          tillUid: this.tillUid() || null,
          status: this.status() || null,
          q: this.q() || null,
        },
        page,
        PAGE_SIZE,
      )
      .subscribe({
        next: ({ rows, meta }) => {
          this.rows.set(rows);
          this.page.set(meta.page);
          this.total.set(meta.totalElements);
          this.hasNext.set(meta.hasNext);
          this.state.set('loaded');
        },
        error: (err) => {
          this.error.set(this.messageFrom(err, 'Could not search sessions.'));
          this.state.set('error');
        },
      });
  }

  /** Numeric-money guard: BigDecimal arrives as a JSON number. */
  fmtMoney(v: number | string | null | undefined): string {
    const n = Number(v ?? 0);
    return Number.isFinite(n)
      ? n.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
      : '0.00';
  }

  statusLabel(s: SessionStatus): string {
    return s === 'RECONCILED' ? 'Reconciled' : s === 'CLOSED' ? 'Closed, not reconciled' : 'Open';
  }

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
