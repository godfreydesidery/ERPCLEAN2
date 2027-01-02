import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../core/api/api-response.model';
import { SILENT_ERROR, SKIP_UNWRAP } from '../../../core/api/http-context.tokens';
import { environment } from '../../../../environments/environment';
import {
  AcceptVarianceRequest,
  ApBalanceDto,
  ApDebitNoteDto,
  ApplyDebitNoteLine,
  ApPaymentDto,
  ApAgeingRowDto,
  ApSupplierAgeingRowDto,
  ApReconciliationDto,
  BillMatchResultDto,
  BillReceiptRequest,
  EnterBillRequest,
  PaymentRunRequest,
  PaySingleBillRequest,
  RaiseDebitNoteRequest,
  SetApOpeningBalanceRequest,
  SupplierBillDto,
} from './models/ap.model';
import { ExportFormat } from '../reporting/models/reporting.model';

export interface SupplierBillPage {
  rows: SupplierBillDto[];
  meta: PageMeta;
}

export interface ApPaymentPage {
  rows: ApPaymentDto[];
  meta: PageMeta;
}

export interface ApDebitNotePage {
  rows: ApDebitNoteDto[];
  meta: PageMeta;
}

/**
 * AP API client. Base: /api/v1/ap.
 * list() methods use SKIP_UNWRAP to read both data and PageMeta.
 * All other methods use the auto-unwrap path (interceptor strips the envelope).
 */
@Injectable({ providedIn: 'root' })
export class ApService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/ap`;

  // ── Supplier bills ────────────────────────────────────────────────────────

  /**
   * Paged supplier bills.
   *
   * @param uncomparedOnly keep only bills whose lines were NOT all checked against a purchase order
   *   and a goods receipt. Filtered in the database, so paging and totals stay honest — filtering a
   *   page client-side would silently shrink pages and understate how many bills need a look.
   *   Last in the list on purpose: every other caller passes positionally, and inserting a
   *   parameter mid-signature would have silently re-bound their page number to a boolean.
   */
  listBills(
    companyId: string,
    supplierUid?: string,
    status?: string,
    page = 0,
    size = 20,
    uncomparedOnly = false,
  ): Observable<SupplierBillPage> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size));
    if (supplierUid?.trim()) params = params.set('supplierUid', supplierUid.trim());
    if (status?.trim()) params = params.set('status', status.trim());
    if (uncomparedOnly) params = params.set('uncomparedOnly', 'true');

    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<SupplierBillDto[]>>(`${this.base}/supplier-bills`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  getBill(uid: string): Observable<SupplierBillDto> {
    return this.http.get<SupplierBillDto>(`${this.base}/supplier-bills/uid/${uid}`);
  }

  /** ADR-0093: the bill for everything on a goods receipt, entered and matched in one step. */
  billReceipt(request: BillReceiptRequest): Observable<SupplierBillDto> {
    return this.http.post<SupplierBillDto>(`${this.base}/supplier-bills/from-receipt`, request);
  }

  /** Invoice numbers of the bills already entered for a goods receipt. */
  billsForReceipt(goodsReceiptUid: string): Observable<string[]> {
    return this.http.get<string[]>(`${this.base}/supplier-bills/for-receipt`, {
      params: { goodsReceiptUid },
    });
  }

  enterBill(request: EnterBillRequest): Observable<SupplierBillDto> {
    return this.http.post<SupplierBillDto>(`${this.base}/supplier-bills`, request);
  }

  /**
   * AP-01: delete a bill that never reached the books (DRAFT or HELD, nothing posted, paid or
   * credited against it) so the invoice can be entered again. Gated AP.BILL.ENTER.
   */
  deleteBill(uid: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/supplier-bills/uid/${uid}`);
  }

  // ── 3-way match ───────────────────────────────────────────────────────────

  runMatch(billUid: string): Observable<BillMatchResultDto> {
    return this.http.post<BillMatchResultDto>(
      `${this.base}/supplier-bills/uid/${billUid}/match/run`,
      {},
    );
  }

  acceptVariance(billUid: string, request: AcceptVarianceRequest): Observable<BillMatchResultDto> {
    return this.http.post<BillMatchResultDto>(
      `${this.base}/supplier-bills/uid/${billUid}/match/accept-variance`,
      request,
    );
  }

  // ── Payments ──────────────────────────────────────────────────────────────

  paySingle(request: PaySingleBillRequest): Observable<ApPaymentDto> {
    return this.http.post<ApPaymentDto>(`${this.base}/payments/single`, request);
  }

  /**
   * A payment run posts ONE payment (allocated across the selected bills) — the backend returns a
   * single ApPaymentDto, not a list (AP-17: typing it as an array broke the success screen).
   */
  paymentRun(request: PaymentRunRequest): Observable<ApPaymentDto> {
    return this.http.post<ApPaymentDto>(`${this.base}/payments/payment-run`, request, {
      context: new HttpContext().set(SILENT_ERROR, true),
    });
  }

  listPayments(
    companyId: string,
    supplierUid?: string,
    page = 0,
    size = 20,
  ): Observable<ApPaymentPage> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size));
    if (supplierUid?.trim()) params = params.set('supplierUid', supplierUid.trim());

    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<ApPaymentDto[]>>(`${this.base}/payments`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  /**
   * Reverse a posted supplier payment (AP-03): POST /ap/payments/uid/{uid}/reverse. Posts the
   * reversing journal and cash-book row and restores the bills it settled. Gated AP.PAYMENT.REVERSE.
   */
  reversePayment(uid: string, reason: string): Observable<ApPaymentDto> {
    return this.http.post<ApPaymentDto>(`${this.base}/payments/uid/${uid}/reverse`, { reason });
  }

  getPayment(uid: string): Observable<ApPaymentDto> {
    return this.http.get<ApPaymentDto>(`${this.base}/payments/uid/${uid}`);
  }

  // ── Debit notes ───────────────────────────────────────────────────────────

  raiseDebitNote(request: RaiseDebitNoteRequest): Observable<ApDebitNoteDto> {
    return this.http.post<ApDebitNoteDto>(`${this.base}/debit-notes`, request);
  }

  /** Apply a debit note to open bills: POST /ap/debit-notes/uid/{uid}/apply (AP.DEBITNOTE). */
  applyDebitNote(uid: string, allocations: ApplyDebitNoteLine[]): Observable<ApDebitNoteDto> {
    return this.http.post<ApDebitNoteDto>(`${this.base}/debit-notes/uid/${uid}/apply`, { allocations });
  }

  /** The server filters by `supplierId` (a body id), not a uid. */
  listDebitNotes(
    companyId: string,
    supplierId?: string,
    page = 0,
    size = 20,
  ): Observable<ApDebitNotePage> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size));
    if (supplierId?.trim()) params = params.set('supplierId', supplierId.trim());

    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<ApDebitNoteDto[]>>(`${this.base}/debit-notes`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  // ── Opening balance ───────────────────────────────────────────────────────

  setOpeningBalance(request: SetApOpeningBalanceRequest): Observable<SupplierBillDto> {
    return this.http.post<SupplierBillDto>(`${this.base}/opening-balance`, request);
  }

  // ── Statement / ageing / balance ──────────────────────────────────────────

  getBalance(companyId: string, supplierUid: string): Observable<ApBalanceDto> {
    return this.http.get<ApBalanceDto>(`${this.base}/statement/balance`, {
      params: { companyId, supplierUid },
    });
  }

  getAgeing(companyId: string, supplierUid?: string): Observable<ApAgeingRowDto[]> {
    let params = new HttpParams().set('companyId', companyId);
    if (supplierUid?.trim()) params = params.set('supplierUid', supplierUid.trim());
    return this.http.get<ApAgeingRowDto[]>(`${this.base}/statement/ageing`, { params });
  }

  /** Creditors ageing: one row per supplier (and currency) with an open balance (AP-11). */
  getSupplierAgeing(companyId: string, asAt?: string): Observable<ApSupplierAgeingRowDto[]> {
    let params = new HttpParams().set('companyId', companyId);
    if (asAt) params = params.set('asAt', asAt);
    return this.http.get<ApSupplierAgeingRowDto[]>(`${this.base}/statement/ageing/by-supplier`, { params });
  }

  /**
   * Supplier sub-ledger vs the AP control account (AP.VIEW), as at `asAt` (yyyy-MM-dd; the server
   * defaults to today when omitted) — G-59.
   */
  getReconciliation(companyId: string, asAt?: string): Observable<ApReconciliationDto> {
    let params = new HttpParams().set('companyId', companyId);
    if (asAt) params = params.set('asAt', asAt);
    return this.http.get<ApReconciliationDto>(`${this.base}/statement/reconciliation`, { params });
  }

  // ── Exports (binary download; gated AP.VIEW + REPORT.EXPORT) ──────────────

  /**
   * Supplier statement document: balance b/f, every bill / payment / debit note in the period with
   * a running balance, closing balance. An empty fromDate runs from the first transaction.
   */
  exportStatement(
    companyId: string,
    supplierUid: string,
    fromDate: string,
    toDate: string,
    format: ExportFormat,
  ): Observable<Blob> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('supplierUid', supplierUid)
      .set('format', format);
    if (fromDate) params = params.set('fromDate', fromDate);
    if (toDate) params = params.set('toDate', toDate);
    return this.http.get(`${this.base}/statement/export`, { params, responseType: 'blob' });
  }

  /** The supplier's ageing buckets as a document. */
  exportAgeing(companyId: string, supplierUid: string, format: ExportFormat, asAt?: string): Observable<Blob> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('supplierUid', supplierUid)
      .set('format', format);
    if (asAt) params = params.set('asAt', asAt);
    return this.http.get(`${this.base}/statement/ageing/export`, { params, responseType: 'blob' });
  }

  /** The creditors ageing (all suppliers) as a document. */
  exportSupplierAgeing(companyId: string, format: ExportFormat, asAt?: string): Observable<Blob> {
    let params = new HttpParams().set('companyId', companyId).set('format', format);
    if (asAt) params = params.set('asAt', asAt);
    return this.http.get(`${this.base}/statement/ageing/by-supplier/export`, {
      params,
      responseType: 'blob',
    });
  }
}
