import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../core/api/api-response.model';
import { SILENT_ERROR, SKIP_UNWRAP } from '../../../core/api/http-context.tokens';
import { environment } from '../../../../environments/environment';
import { SalesInvoiceDto } from '../models/sales.model';
import {
  CloseSessionRequest,
  CreatePosTillRequest,
  OfflinePeriodDto,
  OfflineReviewDto,
  OfflineReviewStatus,
  PostedHeldSaleDto,
  OpenSessionRequest,
  LastTillCountDto,
  SessionCountWarningDto,
  PosPayoutRequest,
  PosSafeMoveRequest,
  PosSaleRequest,
  PosSessionDto,
  PosSessionStatus,
  PosTenderAccountDto,
  PosTillDto,
  PosTillHealthDto,
  PosTopUpDto,
  TipBalanceDto,
  ReconcileSessionRequest,
  SetPosTenderAccountRequest,
  UpdatePosTillRequest,
  XReadDto,
  ZReadDto,
  PosQuoteDto,
  PosQuoteRequest,
} from './models/pos.model';

export interface PagedRows<T> {
  rows: T[];
  meta: PageMeta;
}

export interface PosSessionPage {
  rows: PosSessionDto[];
  meta: PageMeta;
}

/**
 * POS API client (ADR-0029).
 * listSessions() uses SKIP_UNWRAP to read both data and PageMeta.
 * All other methods use the auto-unwrap path (interceptor strips envelope).
 */
@Injectable({ providedIn: 'root' })
export class PosService {
  private readonly http = inject(HttpClient);
  private readonly tillBase = `${environment.apiBaseUrl}/pos/tills`;
  private readonly tenderAccountBase = `${environment.apiBaseUrl}/pos/tender-accounts`;
  private readonly sessionBase = `${environment.apiBaseUrl}/pos/sessions`;
  private readonly saleBase = `${environment.apiBaseUrl}/pos/sales`;
  private readonly offlineReviewBase = `${environment.apiBaseUrl}/pos/offline-reviews`;
  private readonly offlinePeriodBase = `${environment.apiBaseUrl}/pos/offline-periods`;

  // ── Tills ─────────────────────────────────────────────────────────────────

  /** Plain list — NOT paged (backend returns PosTillDto[]). */
  listTills(companyId: string, branchId?: string): Observable<PosTillDto[]> {
    let params = new HttpParams().set('companyId', companyId);
    if (branchId) params = params.set('branchId', branchId);
    return this.http.get<PosTillDto[]>(this.tillBase, { params });
  }

  getTillByUid(uid: string): Observable<PosTillDto> {
    return this.http.get<PosTillDto>(`${this.tillBase}/uid/${uid}`);
  }

  createTill(request: CreatePosTillRequest): Observable<PosTillDto> {
    return this.http.post<PosTillDto>(this.tillBase, request);
  }

  /** ADR-0084 A-1: rename a till and set or clear its safe. POS.TILL.MANAGE. */
  updateTill(uid: string, request: UpdatePosTillRequest): Observable<PosTillDto> {
    return this.http.put<PosTillDto>(`${this.tillBase}/uid/${uid}`, request);
  }

  /** Deactivate till. */
  deleteTill(uid: string): Observable<void> {
    return this.http.delete<void>(`${this.tillBase}/uid/${uid}`);
  }

  /** Bring a deactivated till back into use. */
  reactivateTill(uid: string): Observable<PosTillDto> {
    return this.http.post<PosTillDto>(`${this.tillBase}/uid/${uid}/reactivate`, {});
  }

  // ── Takings accounts (ADR-0077) ───────────────────────────────────────────

  listTenderAccounts(companyId: string): Observable<PosTenderAccountDto[]> {
    return this.http.get<PosTenderAccountDto[]>(this.tenderAccountBase, { params: { companyId } });
  }

  /** Setting the same scope again replaces its account. CASH.ACCOUNT.MANAGE. */
  setTenderAccount(request: SetPosTenderAccountRequest): Observable<PosTenderAccountDto> {
    return this.http.put<PosTenderAccountDto>(this.tenderAccountBase, request);
  }

  clearTenderAccount(uid: string): Observable<void> {
    return this.http.delete<void>(`${this.tenderAccountBase}/uid/${uid}`);
  }

  /** Sync health of one branch's tills (G-54) — POS.TILL.VIEW. */
  listTillHealth(companyId: string, branchId: string): Observable<PosTillHealthDto[]> {
    const params = new HttpParams().set('companyId', companyId).set('branchId', branchId);
    return this.http.get<PosTillHealthDto[]>(`${environment.apiBaseUrl}/pos/till-health`, { params });
  }

  /** Make, or stop making, a till the branch's restaurant main till without internet (POS.TILL.MANAGE). */
  setTillRestaurantOffline(uid: string, main: boolean): Observable<PosTillDto> {
    return this.http.put<PosTillDto>(`${this.tillBase}/uid/${uid}/restaurant-offline`, { main });
  }

  /** Allow / disallow offline selling on a till (POS.TILL.MANAGE). */
  setTillOffline(uid: string, offlineAllowed: boolean): Observable<PosTillDto> {
    return this.http.put<PosTillDto>(`${this.tillBase}/uid/${uid}/offline`, { offlineAllowed });
  }

  // ── Offline review (ADR-0068) ─────────────────────────────────────────────

  listOfflineReviews(status: OfflineReviewStatus, page = 0, size = 20): Observable<PagedRows<OfflineReviewDto>> {
    const params = new HttpParams().set('status', status).set('page', String(page)).set('size', String(size));
    return this.pagedGet<OfflineReviewDto>(this.offlineReviewBase, params, page, size);
  }

  acknowledgeOfflineReview(uid: string, note?: string): Observable<OfflineReviewDto> {
    const trimmed = note?.trim();
    return this.http.post<OfflineReviewDto>(
      `${this.offlineReviewBase}/uid/${uid}/acknowledge`,
      trimmed ? { note: trimmed } : {},
    );
  }

  /** ADR-0076: books a held sale whose shift was already closed into that shift. */
  postHeldSale(
    uid: string,
    lines: { lineIndex: number; serialNumbers: string[] }[] = [],
  ): Observable<PostedHeldSaleDto> {
    return this.http.post<PostedHeldSaleDto>(
      `${this.offlineReviewBase}/uid/${uid}/post`,
      lines.length > 0 ? { lines } : {},
    );
  }

  listOfflinePeriods(page = 0, size = 20): Observable<PagedRows<OfflinePeriodDto>> {
    const params = new HttpParams().set('page', String(page)).set('size', String(size));
    return this.pagedGet<OfflinePeriodDto>(this.offlinePeriodBase, params, page, size);
  }

  private pagedGet<T>(url: string, params: HttpParams, page: number, size: number): Observable<PagedRows<T>> {
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http.get<ApiResponse<T[]>>(url, { params, context }).pipe(
      map((env) => ({
        rows: env.data ?? [],
        meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
      })),
    );
  }

  // ── Sessions ──────────────────────────────────────────────────────────────

  listSessions(companyId: string, page = 0, size = 20, status?: PosSessionStatus): Observable<PosSessionPage> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size));
    if (status) params = params.set('status', status);
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<PosSessionDto[]>>(this.sessionBase, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  getSessionByUid(uid: string): Observable<PosSessionDto> {
    return this.http.get<PosSessionDto>(`${this.sessionBase}/uid/${uid}`);
  }

  openSession(request: OpenSessionRequest): Observable<PosSessionDto> {
    return this.http.post<PosSessionDto>(this.sessionBase, request);
  }

  recordPayout(sessionUid: string, request: PosPayoutRequest): Observable<void> {
    return this.http.post<void>(`${this.sessionBase}/uid/${sessionUid}/payouts`, request);
  }

  /**
   * ADR-0084 A-2: cash from the drawer to the till's safe. The key is minted once per entry and
   * reused on every retry: a repeat replays the first result instead of moving the cash twice.
   */
  safeDrop(sessionUid: string, request: PosSafeMoveRequest, key: string): Observable<PosTopUpDto | null> {
    return this.safeMove(sessionUid, 'safe-drops', request, key);
  }

  /** ADR-0084 A-3: cash from the safe to the drawer. */
  topUp(sessionUid: string, request: PosSafeMoveRequest, key: string): Observable<PosTopUpDto | null> {
    return this.safeMove(sessionUid, 'top-ups', request, key);
  }

  private safeMove(
    sessionUid: string,
    path: 'safe-drops' | 'top-ups',
    request: PosSafeMoveRequest,
    key: string,
  ): Observable<PosTopUpDto | null> {
    return this.http.post<PosTopUpDto | null>(`${this.sessionBase}/uid/${sessionUid}/${path}`, request, {
      headers: { 'Idempotency-Key': key },
      context: new HttpContext().set(SILENT_ERROR, true),
    });
  }

  listTopUps(sessionUid: string): Observable<PosTopUpDto[]> {
    return this.http.get<PosTopUpDto[]>(`${this.sessionBase}/uid/${sessionUid}/top-ups`, {
      context: new HttpContext().set(SILENT_ERROR, true),
    });
  }

  /** ADR-0092: what looks wrong in a count, before closing with it. Changes nothing. */
  checkCount(sessionUid: string, request: CloseSessionRequest): Observable<SessionCountWarningDto[]> {
    return this.http.post<SessionCountWarningDto[]>(`${this.sessionBase}/uid/${sessionUid}/count-check`, request, {
      context: new HttpContext().set(SILENT_ERROR, true),
    });
  }

  /** ADR-0092: the cash left on a till by its last shift; null when there is none. */
  lastTillCount(tillUid: string): Observable<LastTillCountDto | null> {
    return this.http.get<LastTillCountDto | null>(`${this.sessionBase}/last-count`, {
      params: new HttpParams().set('tillUid', tillUid),
      context: new HttpContext().set(SILENT_ERROR, true),
    });
  }

  closeSession(sessionUid: string, request: CloseSessionRequest): Observable<PosSessionDto> {
    return this.http.post<PosSessionDto>(`${this.sessionBase}/uid/${sessionUid}/close`, request);
  }

  /** Mid-shift snapshot. Server accepts it while OPEN or CLOSED, and 409s once RECONCILED. */
  /** Tips the branch still owes each waiter (ADR-0085 A-5); they are paid at the till. */
  tipBalances(sessionUid: string): Observable<TipBalanceDto[]> {
    return this.http.get<TipBalanceDto[]>(`${this.sessionBase}/uid/${sessionUid}/tips/balances`);
  }

  xRead(sessionUid: string): Observable<XReadDto> {
    return this.http.get<XReadDto>(`${this.sessionBase}/uid/${sessionUid}/x-read`);
  }

  /**
   * Final shift report for an already-RECONCILED session, recomputed server-side from persisted
   * rows. Reconciling is one-shot, so without this read the figures were only ever visible in the
   * reconcile response body — a manager who closed the shift could never see them again.
   */
  zRead(sessionUid: string): Observable<ZReadDto> {
    return this.http.get<ZReadDto>(`${this.sessionBase}/uid/${sessionUid}/z-read`);
  }

  reconcileSession(sessionUid: string, request: ReconcileSessionRequest): Observable<ZReadDto> {
    return this.http.post<ZReadDto>(`${this.sessionBase}/uid/${sessionUid}/reconcile`, request);
  }

  // ── Sales ─────────────────────────────────────────────────────────────────

  /**
   * Ring a sale. `idempotencyKey` MUST be stable for one basket and reused verbatim on every
   * retry — mint it once when the operator starts the sale, never per attempt.
   *
   * Without the header the server (where it is `required = false`) skips its dedup reserve
   * entirely, so a retried or double-submitted POST becomes a second finalised invoice: duplicate
   * revenue, VAT, COGS and stock issue. That is the shape of the doubled sales-report quantities
   * reported from the field, and it is why this parameter is not optional here.
   */
  /** ADR-0086: whether the company has offers switched on. */
  offersSwitch(companyId: string): Observable<{ offersEnabled: boolean }> {
    return this.http.get<{ offersEnabled: boolean }>(`${environment.apiBaseUrl}/pos/offers`, {
      params: new HttpParams().set('companyId', companyId),
      context: new HttpContext().set(SILENT_ERROR, true),
    });
  }

  /** ADR-0086: the server's price for the basket; records nothing. */
  quote(request: PosQuoteRequest): Observable<PosQuoteDto> {
    return this.http.post<PosQuoteDto>(`${this.saleBase}/quote`, request, {
      context: new HttpContext().set(SILENT_ERROR, true),
    });
  }

  processSale(request: PosSaleRequest, idempotencyKey: string): Observable<SalesInvoiceDto> {
    return this.http.post<SalesInvoiceDto>(this.saleBase, request, {
      headers: { 'Idempotency-Key': idempotencyKey },
    });
  }
}
