import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../core/api/api-response.model';
import { SILENT_ERROR, SKIP_UNWRAP } from '../../../core/api/http-context.tokens';
import { environment } from '../../../../environments/environment';
import { ExportFormat } from '../reporting/models/reporting.model';
import {
  BankDepositDto,
  BankReconciliationDto,
  CashAccountBalanceDto,
  CashAccountStatementDto,
  CashBankAccountDto,
  CashCountDto,
  CashTillOptionDto,
  CashAccountOptionDto,
  CashGlReconciliationDto,
  CashTransferDto,
  CashTransactionDto,
  ChequeDto,
  CreateCashBankAccountRequest,
  CreatePettyCashFundRequest,
  ExpenseDto,
  ExpenseKindDto,
  MarkClearedRequest,
  OpenDepositSessionDto,
  OpenCashCountRequest,
  OpenReconciliationRequest,
  PettyCashFundDto,
  PettyCashTransactionDto,
  RecordBankDepositRequest,
  RecordDenominationsRequest,
  RecordDirectEntryRequest,
  RecordExpenseRequest,
  RecordPettyCashTransactionRequest,
  RecordTransferRequest,
  RegisterChequeRequest,
  UpdateCashBankAccountRequest,
  UpdatePettyCashFundRequest,
} from './models/cashbank.model';

export interface CashBankAccountPage {
  rows: CashBankAccountDto[];
  meta: PageMeta;
}

export interface CashTransferPage {
  rows: CashTransferDto[];
  meta: PageMeta;
}

export interface BankDepositPage {
  rows: BankDepositDto[];
  meta: PageMeta;
}

export interface CashTransactionPage {
  rows: CashTransactionDto[];
  meta: PageMeta;
}

export interface ChequePage {
  rows: ChequeDto[];
  meta: PageMeta;
}

export interface BankReconciliationPage {
  rows: BankReconciliationDto[];
  meta: PageMeta;
}

/**
 * Cash & Bank API client. Base: /api/v1/cash.
 * list() methods use SKIP_UNWRAP to read both data and PageMeta.
 * All other methods use the auto-unwrap path (interceptor strips the envelope).
 */
@Injectable({ providedIn: 'root' })
export class CashbankService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/cash`;
  /** Petty cash is its own top-level resource (D-7 PR-B) — not nested under /cash. */
  private readonly pettyCashBase = `${environment.apiBaseUrl}/petty-cash`;

  // ── Accounts ─────────────────────────────────────────────────────────────

  listAccounts(companyId: string, page = 0, size = 50): Observable<CashBankAccountPage> {
    const params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size));

    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<CashBankAccountDto[]>>(`${this.base}/accounts`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  getAccount(uid: string): Observable<CashBankAccountDto> {
    return this.http.get<CashBankAccountDto>(`${this.base}/accounts/uid/${uid}`);
  }

  createAccount(request: CreateCashBankAccountRequest): Observable<CashBankAccountDto> {
    return this.http.post<CashBankAccountDto>(`${this.base}/accounts`, request);
  }

  updateAccount(uid: string, request: UpdateCashBankAccountRequest): Observable<CashBankAccountDto> {
    return this.http.put<CashBankAccountDto>(`${this.base}/accounts/uid/${uid}`, request);
  }

  setDefault(uid: string): Observable<CashBankAccountDto> {
    return this.http.post<CashBankAccountDto>(`${this.base}/accounts/uid/${uid}/set-default`, {});
  }

  /** Convenience: load ALL active accounts for a company (for pickers). */
  /**
   * Countable tills (ACTIVE CASH accounts) for the cash-count screens (LRB-03). Unlike
   * {@link listAllAccounts} (CASH.VIEW) this is open to the cash-count codes, so a cashier's till
   * dropdown is no longer empty.
   */
  listCashTills(companyId: string): Observable<CashTillOptionDto[]> {
    return this.http.get<CashTillOptionDto[]>(`${this.base}/accounts/tills`, {
      params: { companyId },
    });
  }

  /**
   * Cash / bank / M-Pesa account picker (ARC-05): ACTIVE accounts of every type as narrow rows.
   * Open to AR.RECEIPT.RECORD and CASH.ENTRY.RECORD, so a cashier needs no CASH.VIEW.
   */
  listAccountOptions(companyId: string): Observable<CashAccountOptionDto[]> {
    return this.http.get<CashAccountOptionDto[]>(`${this.base}/accounts/options`, {
      params: { companyId },
    });
  }

  listAllAccounts(companyId: string): Observable<CashBankAccountDto[]> {
    const params = new HttpParams()
      .set('companyId', companyId)
      .set('page', '0')
      .set('size', '200');
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<CashBankAccountDto[]>>(`${this.base}/accounts`, { params, context })
      .pipe(map((env) => (env.data ?? []).filter((a) => a.active)));
  }

  // ── Transfers ─────────────────────────────────────────────────────────────

  recordTransfer(request: RecordTransferRequest): Observable<CashTransferDto> {
    return this.http.post<CashTransferDto>(`${this.base}/transfers`, request);
  }

  listTransfers(companyId: string, page = 0, size = 20): Observable<CashTransferPage> {
    const params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size));
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<CashTransferDto[]>>(`${this.base}/transfers`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  getTransfer(uid: string): Observable<CashTransferDto> {
    return this.http.get<CashTransferDto>(`${this.base}/transfers/uid/${uid}`);
  }

  // ── Bank deposits (ADR-0084 A-10) ─────────────────────────────────────────

  listDeposits(
    companyId: string,
    filter: { from?: string; to?: string },
    page = 0,
    size = 20,
  ): Observable<BankDepositPage> {
    let params = new HttpParams().set('companyId', companyId).set('page', String(page)).set('size', String(size));
    if (filter.from) params = params.set('from', filter.from);
    if (filter.to) params = params.set('to', filter.to);
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http.get<ApiResponse<BankDepositDto[]>>(`${this.base}/deposits`, { params, context }).pipe(
      map((env) => ({
        rows: env.data ?? [],
        meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
      })),
    );
  }

  getDeposit(uid: string): Observable<BankDepositDto> {
    return this.http.get<BankDepositDto>(`${this.base}/deposits/uid/${uid}`);
  }

  /** Closed shifts that are in no deposit yet. */
  listOpenDepositSessions(companyId: string): Observable<OpenDepositSessionDto[]> {
    return this.http.get<OpenDepositSessionDto[]>(`${this.base}/deposits/open-sessions`, { params: { companyId } });
  }

  recordDeposit(request: RecordBankDepositRequest): Observable<BankDepositDto> {
    return this.http.post<BankDepositDto>(`${this.base}/deposits`, request, {
      context: new HttpContext().set(SILENT_ERROR, true),
    });
  }

  // ── Direct Entries ────────────────────────────────────────────────────────

  // ── Expenses in plain words (ADR-0093) ────────────────────────────────────

  expenseKinds(): Observable<ExpenseKindDto[]> {
    return this.http.get<ExpenseKindDto[]>(`${this.base}/expenses/kinds`);
  }

  recordExpense(request: RecordExpenseRequest): Observable<ExpenseDto> {
    return this.http.post<ExpenseDto>(`${this.base}/expenses`, request);
  }

  /** The latest expenses, newest first (CASH.VIEW). */
  recentExpenses(companyId: string): Observable<ExpenseDto[]> {
    return this.http.get<ExpenseDto[]>(`${this.base}/expenses`, { params: { companyId } });
  }

  recordEntry(request: RecordDirectEntryRequest): Observable<CashTransactionDto> {
    return this.http.post<CashTransactionDto>(`${this.base}/entries`, request);
  }

  /**
   * One account's cash book: GET /cash/entries?companyId=&accountId= (CASH.VIEW). The server
   * requires {@code accountId} (the numeric account id) and returns every movement on the
   * account, oldest first, unpaged — receipts, payments and transfers as well as direct entries.
   * ARC-12: this used to send no accountId, so every call was refused.
   */
  listEntries(companyId: string, accountId: string): Observable<CashTransactionDto[]> {
    const params = new HttpParams().set('companyId', companyId).set('accountId', accountId);
    return this.http.get<CashTransactionDto[]>(`${this.base}/entries`, { params });
  }

  getEntry(uid: string): Observable<CashTransactionDto> {
    return this.http.get<CashTransactionDto>(`${this.base}/entries/uid/${uid}`);
  }

  // ── Cheques ───────────────────────────────────────────────────────────────

  registerCheque(request: RegisterChequeRequest): Observable<ChequeDto> {
    return this.http.post<ChequeDto>(`${this.base}/cheques`, request);
  }

  clearCheque(uid: string): Observable<ChequeDto> {
    return this.http.post<ChequeDto>(`${this.base}/cheques/uid/${uid}/clear`, {});
  }

  cancelCheque(uid: string): Observable<ChequeDto> {
    return this.http.post<ChequeDto>(`${this.base}/cheques/uid/${uid}/cancel`, {});
  }

  listCheques(companyId: string, page = 0, size = 20): Observable<ChequePage> {
    const params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size));
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<ChequeDto[]>>(`${this.base}/cheques`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  getCheque(uid: string): Observable<ChequeDto> {
    return this.http.get<ChequeDto>(`${this.base}/cheques/uid/${uid}`);
  }

  // ── Reconciliations ───────────────────────────────────────────────────────

  openReconciliation(request: OpenReconciliationRequest): Observable<BankReconciliationDto> {
    return this.http.post<BankReconciliationDto>(`${this.base}/reconciliations`, request);
  }

  markCleared(reconciliationUid: string, request: MarkClearedRequest): Observable<BankReconciliationDto> {
    return this.http.post<BankReconciliationDto>(
      `${this.base}/reconciliations/uid/${reconciliationUid}/mark-cleared`,
      request,
    );
  }

  completeReconciliation(reconciliationUid: string): Observable<BankReconciliationDto> {
    return this.http.post<BankReconciliationDto>(
      `${this.base}/reconciliations/uid/${reconciliationUid}/complete`,
      {},
    );
  }

  listReconciliations(companyId: string, page = 0, size = 20): Observable<BankReconciliationPage> {
    const params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size));
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<BankReconciliationDto[]>>(`${this.base}/reconciliations`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  getReconciliation(uid: string): Observable<BankReconciliationDto> {
    return this.http.get<BankReconciliationDto>(`${this.base}/reconciliations/uid/${uid}`);
  }

  // ── Statements / Balances ─────────────────────────────────────────────────

  getAccountBalance(accountUid: string): Observable<CashAccountBalanceDto> {
    return this.http.get<CashAccountBalanceDto>(
      `${this.base}/statements/accounts/uid/${accountUid}/balance`,
    );
  }

  getAccountStatement(accountUid: string): Observable<CashAccountStatementDto> {
    return this.http.get<CashAccountStatementDto>(
      `${this.base}/statements/accounts/uid/${accountUid}/statement`,
    );
  }

  /**
   * Account statement document (binary; gated CASH.VIEW + REPORT.EXPORT). Empty dates run from the
   * first transaction / to the last.
   */
  exportAccountStatement(
    accountUid: string,
    fromDate: string,
    toDate: string,
    format: ExportFormat,
  ): Observable<Blob> {
    let params = new HttpParams().set('format', format);
    if (fromDate) params = params.set('fromDate', fromDate);
    if (toDate) params = params.set('toDate', toDate);
    return this.http.get(
      `${this.base}/statements/accounts/uid/${accountUid}/statement/export`,
      { params, responseType: 'blob' },
    );
  }

  listBalances(companyId: string): Observable<CashAccountBalanceDto[]> {
    return this.http.get<CashAccountBalanceDto[]>(`${this.base}/statements/balances`, {
      params: { companyId },
    });
  }

  getGlReconciliation(accountUid: string): Observable<CashGlReconciliationDto> {
    return this.http.get<CashGlReconciliationDto>(
      `${this.base}/statements/accounts/uid/${accountUid}/gl-reconciliation`,
    );
  }

  // ── Cash Counts (D-7 PR-A) ────────────────────────────────────────────────

  /** Open a new end-of-day cash count for a till; server derives expectedAmount. Status OPEN. */
  openCashCount(request: OpenCashCountRequest): Observable<CashCountDto> {
    return this.http.post<CashCountDto>(`${this.base}/counts`, request);
  }

  /** Record/replace the denomination breakdown; server computes countedAmount + varianceAmount. Status COUNTED. */
  recordDenominations(uid: string, request: RecordDenominationsRequest): Observable<CashCountDto> {
    return this.http.put<CashCountDto>(`${this.base}/counts/uid/${uid}/denominations`, request);
  }

  /** Post the variance to GL and lock the count. Status RECONCILED. */
  reconcileCashCount(uid: string): Observable<CashCountDto> {
    return this.http.post<CashCountDto>(`${this.base}/counts/uid/${uid}/reconcile`, {});
  }

  getCashCount(uid: string): Observable<CashCountDto> {
    return this.http.get<CashCountDto>(`${this.base}/counts/uid/${uid}`);
  }

  /**
   * Cash-count history for ONE till. Note: unlike the other cashbank lists, the backend
   * (`CashCountController#listByAccount`) requires BOTH `companyId` AND `accountId` — no
   * company-wide listing and no pagination (returns a plain unwrapped array, newest first).
   * `accountId` is the till's numeric `id` (not its `uid`).
   */
  listCashCounts(companyId: string, accountId: string): Observable<CashCountDto[]> {
    const params = new HttpParams().set('companyId', companyId).set('accountId', accountId);
    return this.http.get<CashCountDto[]>(`${this.base}/counts`, { params });
  }

  // ── Petty Cash (D-7 PR-B) ────────────────────────────────────────────────

  /** Company-wide petty-cash funds — plain unwrapped array (no pagination). */
  listPettyCashFunds(companyId: string): Observable<PettyCashFundDto[]> {
    const params = new HttpParams().set('companyId', companyId);
    return this.http.get<PettyCashFundDto[]>(`${this.pettyCashBase}/funds`, { params });
  }

  getPettyCashFund(uid: string): Observable<PettyCashFundDto> {
    return this.http.get<PettyCashFundDto>(`${this.pettyCashBase}/funds/uid/${uid}`);
  }

  createPettyCashFund(request: CreatePettyCashFundRequest): Observable<PettyCashFundDto> {
    return this.http.post<PettyCashFundDto>(`${this.pettyCashBase}/funds`, request);
  }

  updatePettyCashFund(uid: string, request: UpdatePettyCashFundRequest): Observable<PettyCashFundDto> {
    return this.http.put<PettyCashFundDto>(`${this.pettyCashBase}/funds/uid/${uid}`, request);
  }

  /** Ledger for one fund — plain unwrapped array, newest-first (mirrors listCashCounts style). */
  listPettyCashTransactions(fundUid: string): Observable<PettyCashTransactionDto[]> {
    return this.http.get<PettyCashTransactionDto[]>(`${this.pettyCashBase}/funds/uid/${fundUid}/transactions`);
  }

  recordPettyCashTransaction(
    fundUid: string,
    request: RecordPettyCashTransactionRequest,
  ): Observable<PettyCashTransactionDto> {
    return this.http.post<PettyCashTransactionDto>(
      `${this.pettyCashBase}/funds/uid/${fundUid}/transactions`,
      request,
    );
  }
}
