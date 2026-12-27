import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { PageMeta } from '../../../core/api/api-response.model';
import { SessionStore } from '../../../core/auth/session.store';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { ToastService } from '../../../core/feedback/toast.service';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';
import { formatMoney } from '../../../shared/money.util';
import { Company } from '../models/company.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { GlService } from './gl.service';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import {
  CashBookCatchUpDto,
  GlPostingExceptionDto,
  GlSalesTieOutDto,
  StuckDomainEventDto,
  StuckDomainEventSummaryDto,
} from './models/gl.model';
import { formatDate } from '../../../shared/date.util';
import { WithoutIdsPipe } from './without-ids.pipe';
import { shortRef } from './journal-source-link';

const DEFAULT_SIZE = 20;

/** Source types an automatic poster can fail on — the filter's choices. */
export const EXCEPTION_SOURCE_TYPES: ReadonlyArray<{ value: string; label: string }> = [
  { value: 'SALES', label: 'Sales' },
  { value: 'SALES_REVERSAL', label: 'Sales void' },
  { value: 'COGS', label: 'Cost of sales' },
  { value: 'STOCK_RECEIPT', label: 'Goods receipt' },
  { value: 'LANDED_COST', label: 'Landed cost' },
  { value: 'PURCHASE_RETURN', label: 'Purchase return' },
  { value: 'AR_RECEIPT', label: 'Customer receipt' },
  { value: 'AP_PAYMENT', label: 'Supplier payment' },
  { value: 'POS_VARIANCE', label: 'POS variance' },
  { value: 'PAYROLL', label: 'Payroll' },
  { value: 'FX_REVALUATION', label: 'FX revaluation' },
];

function isoDate(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}

/**
 * GL "Posting exceptions" (ACC-02): automatic postings that failed — a closed or missing period, an
 * unmapped or inactive account, a missing rate — and were swallowed so the sale or stock movement
 * could stand. Lists them (GL.VIEW) and re-posts one through the poster that failed (GL.POST),
 * exactly once. Also shows the sales-vs-GL revenue and VAT tie-out for the chosen dates, and the
 * background updates between modules that could not be delivered — a FAILED one can be put back in
 * the queue with Retry (GL.POST, the same code as re-posting).
 */
@Component({
  selector: 'app-posting-exceptions',
  imports: [WithoutIdsPipe, FormsModule, RouterLink, PaginatorComponent, AppDatePipe],
  templateUrl: './posting-exceptions.component.html',
  styleUrl: './posting-exceptions.component.scss',
})
export class PostingExceptionsComponent {
  protected readonly shortRef = shortRef;
  private readonly glService = inject(GlService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  protected readonly session = inject(SessionStore);
  private readonly confirmDialog = inject(ConfirmService);
  private readonly toast = inject(ToastService);

  protected readonly sourceTypes = EXCEPTION_SOURCE_TYPES;
  protected readonly money = formatMoney;

  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  // Filters — dates default to the current month (the tie-out needs a range).
  readonly sourceType = signal('');
  readonly from = signal(isoDate(new Date(new Date().getFullYear(), new Date().getMonth(), 1)));
  readonly to = signal(isoDate(new Date(new Date().getFullYear(), new Date().getMonth() + 1, 0)));
  readonly includeResolved = signal(false);

  readonly rows = signal<GlPostingExceptionDto[]>([]);
  readonly meta = signal<PageMeta>({ page: 0, size: DEFAULT_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('idle');
  readonly currentPage = signal(0);

  readonly tieOut = signal<GlSalesTieOutDto | null>(null);
  readonly tieOutState = signal<'loading' | 'idle' | 'error'>('idle');

  // Undelivered background events (INT-G01). Listing is GL.VIEW; Retry puts a FAILED one back in
  // the queue and needs GL.POST (the backend endpoint's code).
  readonly eventSummary = signal<StuckDomainEventSummaryDto | null>(null);
  readonly eventSummaryState = signal<'loading' | 'idle' | 'error'>('idle');
  readonly eventRows = signal<StuckDomainEventDto[]>([]);
  readonly eventMeta = signal<PageMeta>({ page: 0, size: DEFAULT_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly eventState = signal<'hidden' | 'loading' | 'idle' | 'error'>('hidden');
  /** Uid of the event whose retry is in flight (one at a time). */
  readonly retryingUid = signal<string | null>(null);
  readonly eventTotal = computed(() => {
    const s = this.eventSummary();
    return s ? Number(s.failed) + Number(s.retrying) : 0;
  });

  // Re-post panel
  readonly repostTarget = signal<GlPostingExceptionDto | null>(null);
  readonly repostDate = signal('');
  readonly reposting = signal(false);
  readonly repostError = signal<string | null>(null);
  readonly notice = signal<string | null>(null);

  // Cash-book catch-up (G-14): sales re-posted before the cash book followed the re-post.
  readonly catchUp = signal<CashBookCatchUpDto | null>(null);
  readonly catchUpBusy = signal<'checking' | 'running' | null>(null);
  readonly catchUpError = signal<string | null>(null);

  readonly canRepost = computed(() => this.session.hasPermission('GL.POST'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.rows().length === 0);
  readonly tieOutBalanced = computed(() => {
    const t = this.tieOut();
    return !!t && !this.nonZero(t.revenueDifference) && !this.nonZero(t.vatDifference);
  });

  constructor() {
    this.loadCompanies();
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
              this.refresh();
            }
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    this.repostTarget.set(null);
    this.catchUp.set(null);
    if (id) this.refresh();
  }

  /** Apply the filters: reload the list from page 0 and the tie-out for the dates. */
  refresh(): void {
    this.load(0);
    this.loadTieOut();
    this.loadEventSummary();
  }

  loadEventSummary(): void {
    const companyId = this.selectedCompanyId();
    if (!companyId) return;
    this.eventSummaryState.set('loading');
    this.eventState.set('hidden');
    this.eventRows.set([]);
    this.fetchEventSummary(companyId);
  }

  /** Refresh the counts without closing an open details list. */
  private fetchEventSummary(companyId: string): void {
    this.glService.getFailedEventsSummary(companyId).subscribe({
      next: (s) => {
        this.eventSummary.set(s);
        this.eventSummaryState.set('idle');
      },
      error: () => {
        this.eventSummary.set(null);
        this.eventSummaryState.set('error');
      },
    });
  }

  /** Show the undelivered events themselves (FAILED and still-retrying), newest first. */
  loadEvents(page = 0): void {
    const companyId = this.selectedCompanyId();
    if (!companyId) return;
    this.eventState.set('loading');
    this.glService.listFailedEvents(companyId, true, page, DEFAULT_SIZE).subscribe({
      next: ({ rows, meta }) => {
        this.eventRows.set(rows);
        this.eventMeta.set(meta);
        this.eventState.set('idle');
      },
      error: () => this.eventState.set('error'),
    });
  }

  hideEvents(): void {
    this.eventState.set('hidden');
  }

  /**
   * Put one FAILED event back in the queue so it is delivered again. Asks first; the outcome is a
   * toast, and the counts and the open list are refreshed either way (someone may have retried it
   * already).
   */
  async retryEvent(ev: StuckDomainEventDto): Promise<void> {
    const companyId = this.selectedCompanyId();
    if (!companyId || ev.status !== 'FAILED' || !this.canRepost() || this.retryingUid()) return;
    const ok = await this.confirmDialog.confirm({
      title: 'Retry this background update?',
      message:
        'It goes back in the queue and is delivered again within a few seconds. Fix the cause first ' +
        '(for example map the missing posting account or reopen the period), or it will fail again.',
      confirmLabel: 'Retry',
      tone: 'primary',
    });
    if (!ok) return;
    this.retryingUid.set(ev.uid);
    this.glService.replayFailedEvent(companyId, ev.uid).subscribe({
      next: () => {
        this.retryingUid.set(null);
        this.toast.success(`${this.eventLabel(ev.eventType)} is queued again and will be delivered shortly.`);
        this.afterRetry(companyId);
      },
      error: (err: unknown) => {
        this.retryingUid.set(null);
        this.toast.error(this.retryErrorText(err));
        this.afterRetry(companyId);
      },
    });
  }

  private afterRetry(companyId: string): void {
    this.fetchEventSummary(companyId);
    if (this.eventState() !== 'hidden') this.loadEvents(this.eventMeta().page);
  }

  private retryErrorText(err: unknown): string {
    if (err instanceof HttpErrorResponse) {
      if (err.status === 403) return "You don't have permission to retry background updates.";
      const first = err.error?.errors?.[0];
      if (typeof first === 'string' && first.trim()) return first;
    }
    return 'The update could not be queued again. Please try again.';
  }

  /** "SALE.POSTED" → "Sale posted" — the event type as a person reads it. */
  eventLabel(type: string | null | undefined): string {
    if (!type) return '—';
    const words = type.replace(/[._]+/g, ' ').trim().toLowerCase();
    return words.charAt(0).toUpperCase() + words.slice(1);
  }

  load(page: number): void {
    const companyId = this.selectedCompanyId();
    if (!companyId) return;
    this.state.set('loading');
    this.currentPage.set(page);
    this.glService
      .listPostingExceptions(
        companyId,
        {
          sourceType: this.sourceType() || undefined,
          from: this.from() || undefined,
          to: this.to() || undefined,
          includeResolved: this.includeResolved(),
        },
        page,
        DEFAULT_SIZE,
      )
      .subscribe({
        next: ({ rows, meta }) => {
          this.rows.set(rows);
          this.meta.set(meta);
          this.state.set('idle');
        },
        error: (err) =>
          this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
      });
  }

  loadTieOut(): void {
    const companyId = this.selectedCompanyId();
    if (!companyId) return;
    this.tieOutState.set('loading');
    this.glService.getSalesTieOut(companyId, this.from() || undefined, this.to() || undefined).subscribe({
      next: (t) => {
        this.tieOut.set(t);
        this.tieOutState.set('idle');
      },
      error: () => {
        this.tieOut.set(null);
        this.tieOutState.set('error');
      },
    });
  }

  goToPage(page: number): void {
    this.load(page);
  }

  /** Money arrives as a JSON number (or a string in older DTOs) — coerce, never string-compare. */
  nonZero(v: number | string | null | undefined): boolean {
    return Number(v ?? 0) !== 0;
  }

  sourceLabel(value: string | null): string {
    if (!value) return '—';
    return this.sourceTypes.find((s) => s.value === value)?.label ?? value;
  }

  /** The document as a person reads it: its number when the poster knew it, else a short ref. */
  documentLabel(row: GlPostingExceptionDto): string {
    if (row.documentNumber) return row.documentNumber;
    if (row.sourceRef) return row.sourceRef.length > 12 ? row.sourceRef.slice(0, 12) + '…' : row.sourceRef;
    return '—';
  }

  openRepost(row: GlPostingExceptionDto): void {
    this.repostTarget.set(row);
    this.repostDate.set('');
    this.repostError.set(null);
    this.notice.set(null);
  }

  cancelRepost(): void {
    this.repostTarget.set(null);
    this.repostError.set(null);
  }

  confirmRepost(): void {
    const target = this.repostTarget();
    const companyId = this.selectedCompanyId();
    if (!target || !companyId || this.reposting()) return;
    this.reposting.set(true);
    this.repostError.set(null);
    this.glService.repostPostingException(companyId, target.uid, this.repostDate() || null).subscribe({
      next: (res) => {
        this.reposting.set(false);
        this.repostTarget.set(null);
        this.notice.set(
          res.outcome === 'NOT_NEEDED'
            ? 'Not needed — the sale was voided, so the exception is closed and nothing was posted.'
            : res.outcome === 'ALREADY_POSTED'
            ? `Already in the ledger (${res.batchNumber ?? 'existing journal'}) — the exception is closed, nothing was posted twice.`
            : `Posted as ${res.batchNumber ?? 'a new journal'} on ${formatDate(res.postingDate)}.`,
        );
        this.refresh();
      },
      error: (err: unknown) => {
        this.reposting.set(false);
        this.repostError.set(this.errorText(err));
      },
    });
  }

  /** Dry run: list re-posted documents that never reached the cash book. Writes nothing. */
  checkCashBook(): void {
    const companyId = this.selectedCompanyId();
    if (!companyId || !this.canRepost() || this.catchUpBusy()) return;
    this.catchUpBusy.set('checking');
    this.catchUpError.set(null);
    this.glService.previewCashBookCatchUp(companyId).subscribe({
      next: (res) => {
        this.catchUp.set(res);
        this.catchUpBusy.set(null);
      },
      error: (err: unknown) => {
        this.catchUpBusy.set(null);
        this.catchUpError.set(this.catchUpErrorText(err));
      },
    });
  }

  /** Write the cash-book rows the dry run listed. Asks first; safe to repeat (idempotent). */
  async runCashBookCatchUp(): Promise<void> {
    const companyId = this.selectedCompanyId();
    const found = this.catchUp()?.found ?? 0;
    if (!companyId || !this.canRepost() || this.catchUpBusy() || found <= 0) return;
    const ok = await this.confirmDialog.confirm({
      title: 'Write the missing cash-book rows?',
      message:
        `${found} re-posted document${found === 1 ? '' : 's'} will get the cash-book rows ` +
        'they should have had. The ledger is not changed. Each row copies its journal\'s cash leg, ' +
        'and a document already in the cash book is skipped.',
      confirmLabel: 'Write rows',
      tone: 'primary',
    });
    if (!ok) return;
    this.catchUpBusy.set('running');
    this.catchUpError.set(null);
    this.glService.runCashBookCatchUp(companyId).subscribe({
      next: (res) => {
        this.catchUp.set(res);
        this.catchUpBusy.set(null);
        if (res.failed > 0) {
          this.toast.error(
            `${res.written} written, ${res.failed} could not be written. Check the list and run it again.`,
          );
        } else {
          this.toast.success(`${res.written} document${res.written === 1 ? '' : 's'} added to the cash book.`);
        }
      },
      error: (err: unknown) => {
        this.catchUpBusy.set(null);
        this.catchUpError.set(this.catchUpErrorText(err));
      },
    });
  }

  closeCatchUp(): void {
    this.catchUp.set(null);
    this.catchUpError.set(null);
  }

  mirrorLabel(mirror: string): string {
    switch (mirror) {
      case 'SALE': return 'Sale';
      case 'SALE_VOID': return 'Sale void';
      case 'SALE_RETURN': return 'Item return';
      case 'POS_CASH_VARIANCE': return 'Till cash move';
      default: return mirror;
    }
  }

  private catchUpErrorText(err: unknown): string {
    if (err instanceof HttpErrorResponse) {
      if (err.status === 403) return "You don't have permission to post journals, which this needs.";
      const first = err.error?.errors?.[0];
      if (typeof first === 'string' && first.trim()) return first;
    }
    return 'The cash book could not be checked. Please try again.';
  }

  private errorText(err: unknown): string {
    if (err instanceof HttpErrorResponse) {
      if (err.status === 403) return "You don't have permission to re-post journals.";
      const first = err.error?.errors?.[0];
      if (typeof first === 'string' && first.trim()) return first;
    }
    return 'The posting could not be re-posted. Please try again.';
  }
}
