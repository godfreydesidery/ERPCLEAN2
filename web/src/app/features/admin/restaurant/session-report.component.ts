import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { ExportFormat } from '../reporting/models/reporting.model';
import { downloadBlob } from '../reporting/reporting.utils';
import { SessionReport } from './models/session-report.model';
import { SessionReportService } from './session-report.service';

/** CASH -> Cash, MOBILE_MONEY -> Mobile money, PAID_OUT -> Paid out. */
/** Codes whose plain name is not simply their words. */
const PLAIN_LABELS: Readonly<Record<string, string>> = {
  DEPOSIT: 'Booking deposit',
  TIP_PAYOUT: 'Tips paid to waiters',
  DEPOSIT_REFUND: 'Booking deposits given back',
};

export function codeLabel(code: string | null | undefined): string {
  if (!code) return '';
  if (PLAIN_LABELS[code]) return PLAIN_LABELS[code];
  const s = code.replace(/_/g, ' ').toLowerCase();
  return s.charAt(0).toUpperCase() + s.slice(1);
}

/**
 * Session Report: everything that happened in one till session. Summary, payment types, cash,
 * departments, categories, waiters, items sold, and the bills still open when it closed.
 * Route: /admin/restaurant/sessions/uid/:uid. Gate: POS.SESSION.VIEW; download also REPORT.EXPORT.
 */
@Component({
  selector: 'app-session-report',
  imports: [RouterLink, AppDatePipe],
  templateUrl: './session-report.component.html',
})
export class SessionReportComponent {
  private readonly service = inject(SessionReportService);
  private readonly alerts = inject(AlertService);
  private readonly session = inject(SessionStore);

  readonly uid = input.required<string>();

  readonly report = signal<SessionReport | null>(null);
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('loading');
  readonly exporting = signal(false);

  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly z = computed(() => this.report()?.zRead ?? null);
  readonly breakdown = computed(() => this.report()?.zRead.breakdown ?? null);
  /** The server withheld the takings: the shift is not settled and this user counts blind. */
  readonly takingsHidden = computed(() => this.z()?.totalSalesAmount === null);
  /** Payout types actually used in the session. */
  readonly payouts = computed(() =>
    (this.z()?.payoutSubtotals ?? []).filter((p) => Number(p.count ?? 0) > 0),
  );
  readonly itemsTotal = computed(() =>
    (this.report()?.items ?? []).reduce((s, i) => s + Number(i.amount ?? 0), 0),
  );

  constructor() {
    queueMicrotask(() => this.load());
  }

  load(): void {
    this.state.set('loading');
    this.service.report(this.uid()).subscribe({
      next: (r) => {
        this.report.set(r);
        this.state.set('idle');
      },
      error: (err) => {
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error');
      },
    });
  }

  exportReport(format: ExportFormat): void {
    const r = this.report();
    if (!r || this.exporting()) return;
    this.exporting.set(true);
    this.service.export(this.uid(), format).subscribe({
      next: (blob) => {
        downloadBlob(blob, `session-${r.sessionNumber}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: () => {
        this.alerts.error('Could not download the session report.');
        this.exporting.set(false);
      },
    });
  }

  label(code: string | null | undefined): string {
    return codeLabel(code);
  }

  /** Numeric-money guard: BigDecimal arrives as a JSON number. */
  fmtMoney(v: number | string | null | undefined): string {
    if (v === null || v === undefined || v === '') return '—';
    const n = Number(v);
    return Number.isFinite(n)
      ? n.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
      : '—';
  }

  fmtQty(v: number | string | null | undefined): string {
    const n = Number(v ?? 0);
    return Number.isFinite(n) ? n.toLocaleString('en-US', { maximumFractionDigits: 4 }) : '0';
  }

  /** A count for display: a dash for none. */
  fmtCount(v: number | string | null | undefined): string {
    const n = Number(v ?? 0);
    return Number.isFinite(n) && n !== 0 ? n.toLocaleString('en-US') : '—';
  }

  isNonZero(v: number | string | null | undefined): boolean {
    return Number(v ?? 0) !== 0;
  }

  statusLabel(): string {
    const s = this.report()?.status;
    return s === 'RECONCILED' ? 'Reconciled' : s === 'CLOSED' ? 'Closed, not reconciled' : 'Open';
  }
}
