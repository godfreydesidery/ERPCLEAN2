import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { EMPTY, Observable, expand, map, reduce } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../core/api/api-response.model';
import { SILENT_ERROR, SKIP_UNWRAP } from '../../../core/api/http-context.tokens';
import { environment } from '../../../../environments/environment';
import { ExportFormat } from '../reporting/models/reporting.model';
import { todayLocal } from '../../../shared/date.util';
import {
  AccountDto,
  CreateAccountRequest,
  FiscalPeriodDto,
  FiscalYearDto,
  GlConfigDto,
  GlPostingExceptionDto,
  GlPostingExceptionFilter,
  GlPostingRepostResultDto,
  GlSalesTieOutDto,
  JournalEntryDto,
  JournalFilter,
  OpenFiscalYearRequest,
  ClosePeriodRequest,
  PeriodCloseCheckDto,
  ReopenPeriodRequest,
  PostJournalRequest,
  SetGlConfigRequest,
  StuckDomainEventDto,
  StuckDomainEventSummaryDto,
  CashBookCatchUpDto,
  TrialBalanceDto,
  TrialBalanceRangeDto,
  TrialBalanceRangeFilter,
  UpdateAccountRequest,
} from './models/gl.model';

export interface AccountPage {
  rows: AccountDto[];
  meta: PageMeta;
}

export interface JournalPage {
  rows: JournalEntryDto[];
  meta: PageMeta;
}

export interface PostingExceptionPage {
  rows: GlPostingExceptionDto[];
  meta: PageMeta;
}

export interface StuckEventPage {
  rows: StuckDomainEventDto[];
  meta: PageMeta;
}

/**
 * GL API client. Base: /api/v1/gl.
 * list() methods use SKIP_UNWRAP to read both data and PageMeta.
 * All other methods use the auto-unwrap path (interceptor strips the envelope).
 */
@Injectable({ providedIn: 'root' })
export class GlService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/gl`;

  // ── Accounts ──────────────────────────────────────────────────────────────

  /**
   * The server's account list has no search, so a typed search reads every page and matches the
   * code and name here; the result comes back as one page.
   */
  listAccounts(
    companyId: string,
    q?: string,
    page = 0,
    size = 50,
  ): Observable<AccountPage> {
    const wanted = q?.trim().toLowerCase();
    if (wanted) {
      return this.listAccounts(companyId, undefined, 0, 500).pipe(
        expand((p) => (p.meta.hasNext ? this.listAccounts(companyId, undefined, p.meta.page + 1, 500) : EMPTY)),
        reduce((all, p) => [...all, ...p.rows], [] as AccountDto[]),
        map((all) => all.filter((a) => `${a.accountCode} ${a.name}`.toLowerCase().includes(wanted))),
        map((rows) => ({
          rows,
          meta: { page: 0, size: rows.length, totalElements: rows.length, totalPages: 1, hasNext: false },
        })),
      );
    }

    const params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size));

    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<AccountDto[]>>(`${this.base}/accounts`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  getAccountByUid(uid: string): Observable<AccountDto> {
    return this.http.get<AccountDto>(`${this.base}/accounts/uid/${uid}`);
  }

  createAccount(request: CreateAccountRequest): Observable<AccountDto> {
    return this.http.post<AccountDto>(`${this.base}/accounts`, request);
  }

  updateAccount(uid: string, request: UpdateAccountRequest): Observable<AccountDto> {
    return this.http.put<AccountDto>(`${this.base}/accounts/uid/${uid}`, request);
  }

  deleteAccount(uid: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/accounts/uid/${uid}`);
  }

  /** Convenience: load ALL active accounts for a company (for pickers). */
  listAllActiveAccounts(companyId: string): Observable<AccountDto[]> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('page', '0')
      .set('size', '500');

    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<AccountDto[]>>(`${this.base}/accounts`, { params, context })
      .pipe(
        map((env) => (env.data ?? []).filter((a) => a.active)),
      );
  }

  // ── Journals ──────────────────────────────────────────────────────────────

  /** Journal list, newest first; every filter optional (ACC-19). */
  listJournals(companyId: string, page = 0, size = 20, filter: JournalFilter = {}): Observable<JournalPage> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size))
      .append('sort', 'postingDate,desc')
      .append('sort', 'id,desc');
    if (filter.from) params = params.set('from', filter.from);
    if (filter.to) params = params.set('to', filter.to);
    if (filter.sourceType) params = params.set('sourceType', filter.sourceType);
    if (filter.accountUid) params = params.set('accountUid', filter.accountUid);
    if (filter.q?.trim()) params = params.set('q', filter.q.trim());

    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<JournalEntryDto[]>>(`${this.base}/journals`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  /**
   * The journal day book (F-37): every journal in [from, to] with all its lines, oldest first, as
   * a file. Same optional filters as the list. Server-gated GL.VIEW + REPORT.EXPORT; raw bytes
   * (responseType 'blob' bypasses the envelope unwrap, like the trial-balance export).
   */
  exportDayBook(
    companyId: string,
    from: string,
    to: string,
    format: ExportFormat,
    filter: JournalFilter = {},
  ): Observable<Blob> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('from', from)
      .set('to', to)
      .set('format', format);
    if (filter.sourceType) params = params.set('sourceType', filter.sourceType);
    if (filter.accountUid) params = params.set('accountUid', filter.accountUid);
    if (filter.q?.trim()) params = params.set('q', filter.q.trim());
    return this.http.get(`${this.base}/journals/export`, { params, responseType: 'blob' });
  }

  /**
   * The audit pack (G-59): one Excel workbook for [from, to] — trial balance, journal day book,
   * AR/AP control reconciliations as at `to`, fixed assets, inventory vs GL, payroll vs GL and the
   * posting exceptions, read as one snapshot. Server-gated GL.VIEW + REPORT.EXPORT; each further
   * section only when the caller also holds that report's own view permission. Raw bytes.
   */
  exportAuditPack(companyId: string, from: string, to: string): Observable<Blob> {
    const params = new HttpParams().set('companyId', companyId).set('from', from).set('to', to);
    return this.http.get(`${this.base}/audit-pack/export`, { params, responseType: 'blob' });
  }

  getJournalByUid(uid: string): Observable<JournalEntryDto> {
    return this.http.get<JournalEntryDto>(`${this.base}/journals/uid/${uid}`);
  }

  postJournal(request: PostJournalRequest): Observable<JournalEntryDto> {
    return this.http.post<JournalEntryDto>(`${this.base}/journals`, request, {
      context: new HttpContext().set(SILENT_ERROR, true),
    });
  }

  /**
   * Reverse a MANUAL journal (ACC-26). `reversalDate` (yyyy-MM-dd) defaults to today server-side;
   * `reason` is appended to the reversing entry's description for the audit trail.
   */
  reverseJournal(uid: string, reversalDate?: string | null, reason?: string | null): Observable<JournalEntryDto> {
    return this.http.post<JournalEntryDto>(`${this.base}/journals/uid/${uid}/reverse`, {
      reversalDate: reversalDate || null,
      reason: reason?.trim() || null,
    });
  }

  // ── Posting exceptions (ACC-02) ───────────────────────────────────────────

  listPostingExceptions(
    companyId: string,
    filter: GlPostingExceptionFilter = {},
    page = 0,
    size = 20,
  ): Observable<PostingExceptionPage> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size))
      .set('includeResolved', String(!!filter.includeResolved));
    if (filter.sourceType) params = params.set('sourceType', filter.sourceType);
    if (filter.from) params = params.set('from', filter.from);
    if (filter.to) params = params.set('to', filter.to);

    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<GlPostingExceptionDto[]>>(`${this.base}/posting-exceptions`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  /** Re-post one exception; `postingDate` (yyyy-MM-dd) moves it to another date, else the original. */
  repostPostingException(
    companyId: string,
    uid: string,
    postingDate?: string | null,
  ): Observable<GlPostingRepostResultDto> {
    return this.http.post<GlPostingRepostResultDto>(
      `${this.base}/posting-exceptions/uid/${uid}/repost`,
      { postingDate: postingDate || null },
      { params: { companyId } },
    );
  }

  /**
   * G-14 dry run: re-posted sales (and voids, item returns, late-sale cash moves) whose cash-book
   * rows were never written. GL.POST; writes nothing. Errors stay silent: the screen toasts its own.
   */
  previewCashBookCatchUp(companyId: string): Observable<CashBookCatchUpDto> {
    return this.http.get<CashBookCatchUpDto>(
      `${this.base}/posting-exceptions/cash-book-catch-up`,
      { params: { companyId }, context: new HttpContext().set(SILENT_ERROR, true) },
    );
  }

  /** G-14 run: writes the missing cash-book rows (idempotent; audited). GL.POST. */
  runCashBookCatchUp(companyId: string): Observable<CashBookCatchUpDto> {
    return this.http.post<CashBookCatchUpDto>(
      `${this.base}/posting-exceptions/cash-book-catch-up`,
      null,
      { params: { companyId }, context: new HttpContext().set(SILENT_ERROR, true) },
    );
  }

  /** Counts of the company's undelivered background events (INT-G01). GL.VIEW; read-only. */
  getFailedEventsSummary(companyId: string): Observable<StuckDomainEventSummaryDto> {
    return this.http.get<StuckDomainEventSummaryDto>(
      `${this.base}/posting-exceptions/failed-events/summary`,
      { params: { companyId } },
    );
  }

  /**
   * Put one FAILED background event back in the queue so it is delivered again (INT-G01). GL.POST,
   * the same code as re-posting an exception. Errors stay silent here: the screen toasts its own.
   */
  replayFailedEvent(companyId: string, uid: string): Observable<StuckDomainEventDto> {
    return this.http.post<StuckDomainEventDto>(
      `${this.base}/posting-exceptions/failed-events/uid/${uid}/replay`,
      null,
      { params: { companyId }, context: new HttpContext().set(SILENT_ERROR, true) },
    );
  }

  /** The company's undelivered background events, newest first (INT-G01). GL.VIEW; read-only. */
  listFailedEvents(
    companyId: string,
    includeRetrying = true,
    page = 0,
    size = 20,
  ): Observable<StuckEventPage> {
    const params = new HttpParams()
      .set('companyId', companyId)
      .set('includeRetrying', String(includeRetrying))
      .set('page', String(page))
      .set('size', String(size));
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<StuckDomainEventDto[]>>(`${this.base}/posting-exceptions/failed-events`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  getSalesTieOut(companyId: string, from?: string, to?: string): Observable<GlSalesTieOutDto> {
    let params = new HttpParams().set('companyId', companyId);
    if (from) params = params.set('from', from);
    if (to) params = params.set('to', to);
    return this.http.get<GlSalesTieOutDto>(`${this.base}/posting-exceptions/sales-tie-out`, { params });
  }

  // ── Fiscal Periods ────────────────────────────────────────────────────────

  listPeriods(companyId: string): Observable<FiscalPeriodDto[]> {
    return this.http.get<FiscalPeriodDto[]>(`${this.base}/periods`, {
      params: { companyId },
    });
  }

  /** Pre-close checklist for a period (G-32). GL.VIEW; read-only. The close re-runs it server-side. */
  getCloseCheck(uid: string): Observable<PeriodCloseCheckDto> {
    return this.http.get<PeriodCloseCheckDto>(`${this.base}/periods/uid/${uid}/close-check`);
  }

  /** Refused (409) while the checklist has warnings, unless `closeAnyway` with a `reason`. */
  closePeriod(uid: string, request: ClosePeriodRequest = {}): Observable<FiscalPeriodDto> {
    return this.http.post<FiscalPeriodDto>(`${this.base}/periods/uid/${uid}/close`, request);
  }

  /** Needs a second person's username + password (G-32); root may reopen alone. */
  reopenPeriod(uid: string, request: ReopenPeriodRequest = {}): Observable<FiscalPeriodDto> {
    return this.http.post<FiscalPeriodDto>(`${this.base}/periods/uid/${uid}/reopen`, request);
  }

  listFiscalYears(companyId: string): Observable<FiscalYearDto[]> {
    return this.http.get<FiscalYearDto[]>(`${this.base}/periods/fiscal-years`, {
      params: { companyId },
    });
  }

  openFiscalYear(request: OpenFiscalYearRequest): Observable<FiscalYearDto> {
    return this.http.post<FiscalYearDto>(`${this.base}/periods/fiscal-years`, request);
  }

  // ── Configs ───────────────────────────────────────────────────────────────

  listConfigs(companyId: string): Observable<GlConfigDto[]> {
    return this.http.get<GlConfigDto[]>(`${this.base}/configs`, {
      params: { companyId },
    });
  }

  setConfig(request: SetGlConfigRequest): Observable<GlConfigDto> {
    return this.http.post<GlConfigDto>(`${this.base}/configs`, request);
  }

  // ── Trial Balance ─────────────────────────────────────────────────────────

  getTrialBalance(companyId: string): Observable<TrialBalanceDto> {
    return this.http.get<TrialBalanceDto>(`${this.base}/trial-balance`, {
      params: { companyId },
    });
  }

  /**
   * The endpoint takes the period's numeric `id` (`?periodId=`), not its uid — see
   * TrialBalanceController#getForPeriod. Sending `periodUid` produced a 400 with no `periodId`
   * bound, which the screen showed as "Could not load trial balance": the period filter never
   * worked. Long ids arrive as JSON strings, hence `string` here.
   */
  getTrialBalanceForPeriod(companyId: string, periodId: string): Observable<TrialBalanceDto> {
    return this.http.get<TrialBalanceDto>(`${this.base}/trial-balance/period`, {
      params: { companyId, periodId },
    });
  }

  /** Trial balance as at a date with opening / movement / closing; optional range and branch (ACC-14). */
  getTrialBalanceRange(companyId: string, filter: TrialBalanceRangeFilter = {}): Observable<TrialBalanceRangeDto> {
    let params = new HttpParams().set('companyId', companyId);
    if (filter.from) params = params.set('from', filter.from);
    if (filter.asAt) params = params.set('asAt', filter.asAt);
    if (filter.branchUid) params = params.set('branchUid', filter.branchUid);
    return this.http.get<TrialBalanceRangeDto>(`${this.base}/trial-balance/range`, { params });
  }

  /**
   * The trial balance as a file. Server-gated GL.VIEW + REPORT.EXPORT (an export discloses more
   * than one on-screen page, so it needs the screen's own permission as well as the export one).
   * Raw bytes: responseType 'blob' means the envelope interceptor sees a Blob and passes it
   * through, so no SKIP_UNWRAP token is needed — same as the ReportingService exports.
   */
  exportTrialBalance(
    companyId: string,
    format: ExportFormat,
    periodId?: string | null,
    range?: TrialBalanceRangeFilter,
  ): Observable<Blob> {
    let params = new HttpParams().set('companyId', companyId).set('format', format);
    if (periodId) params = params.set('periodId', periodId);
    if (range) {
      // An "as at" export prints the closing balances (ACC-14).
      // Printing as at a date always names it (the screen's own date, else today, local).
      params = params.set('asAt', range.asAt || todayLocal());
      if (range.from) params = params.set('from', range.from);
      if (range.branchUid) params = params.set('branchUid', range.branchUid);
    }
    return this.http.get(`${this.base}/trial-balance/export`, { params, responseType: 'blob' });
  }
}
