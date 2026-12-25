/**
 * GL feature models. All Long/BigDecimal fields arrive as strings on the wire.
 * Mirrors AccountDto, JournalEntryDto, FiscalPeriodDto, GlConfigDto, TrialBalanceDto
 * from the backend GL controllers.
 */

// ── Enums (string unions) ────────────────────────────────────────────────────

export type AccountType = 'ASSET' | 'LIABILITY' | 'EQUITY' | 'INCOME' | 'EXPENSE';
export type NormalBalance = 'DEBIT' | 'CREDIT';
export type PeriodStatus = 'OPEN' | 'CLOSED';
export type JournalSourceType =
  | 'MANUAL'
  | 'SALES'
  | 'SALES_REVERSAL'
  | 'OPENING_BALANCE'
  | 'PURCHASE'
  | 'PURCHASE_REVERSAL';

// ── Chart of Accounts ────────────────────────────────────────────────────────

export interface AccountDto {
  id: string;
  uid: string;
  companyId: string;
  accountCode: string;
  name: string;
  accountType: AccountType;
  normalBalance: NormalBalance;
  active: boolean;
  status: string;
  /** False on accounts closed to manual journals (control accounts by default). */
  allowManualPosting?: boolean;
  /** AR / AP / INVENTORY / TAX / PAYROLL_CLEARING / FX_CLEARING / CASH / BANK, or null. */
  controlType?: string | null;
}

export interface CreateAccountRequest {
  companyUid: string;
  accountCode: string;
  name: string;
  accountType: AccountType;
}

export interface UpdateAccountRequest {
  name: string;
  active: boolean;
}

// ── Journal Entries ──────────────────────────────────────────────────────────

export interface JournalLineDto {
  lineNo: number;
  accountCode: string;
  accountName: string;
  debitAmount: string;
  creditAmount: string;
  currency: string;
  lineMemo: string | null;
}

export interface JournalEntryDto {
  id: string;
  uid: string;
  companyId: string;
  batchNumber: string;
  postingDate: string;
  description: string;
  sourceType: JournalSourceType;
  sourceRef: string | null;
  reversalOfId: string | null;
  /** True once a reversing entry exists for this one. */
  reversed?: boolean;
  lines: JournalLineDto[];
  /** Source document number (GRN-0007, INV-0453) when the server could read it (ACC-19). */
  documentRef?: string | null;
}

/** Optional journal-list filters (ACC-19). Dates are yyyy-MM-dd. */
export interface JournalFilter {
  from?: string;
  to?: string;
  sourceType?: string;
  accountUid?: string;
  q?: string;
}

export interface PostJournalLineRequest {
  accountUid: string;
  debitAmount: string;
  creditAmount: string;
  lineMemo?: string;
}

export interface PostJournalRequest {
  companyUid: string;
  postingDate: string;
  description: string;
  sourceType: JournalSourceType;
  sourceRef?: string;
  lines: PostJournalLineRequest[];
  /** Optional branch uid; omitted = a company-level journal. Must be a branch the caller works in. */
  branchUid?: string;
}

// ── Fiscal Periods ───────────────────────────────────────────────────────────

export interface FiscalPeriodDto {
  id: string;
  uid: string;
  companyId: string;
  periodNo: number;
  startDate: string;
  endDate: string;
  status: PeriodStatus;
}

export interface FiscalYearDto {
  id: string;
  uid: string;
  companyId: string;
  yearCode: string;
  startMonth: number;
  startDate: string;
  endDate: string;
  status: PeriodStatus;
  /** Populated on close (ADR-0019 D-7); null when OPEN or after reopen. */
  closedAt: string | null;
  closedBy: string | null;
  closingJournalUid: string | null;
}

export interface OpenFiscalYearRequest {
  companyUid: string;
  yearCode: string;
  startMonth: number;
  calendarYear: number;
}

// ── GL Config ────────────────────────────────────────────────────────────────

export interface GlConfigDto {
  uid: string;
  configKey: string | null;
  accountId: string;
  accountCode: string;
  accountName: string;
}

export interface SetGlConfigRequest {
  companyUid: string;
  configKey: string;
  accountUid: string;
}

// ── Trial Balance ────────────────────────────────────────────────────────────

export interface TrialBalanceRowDto {
  accountCode: string;
  accountName: string;
  accountType: AccountType;
  totalDebit: string;
  totalCredit: string;
  net: string;
}

export interface TrialBalanceDto {
  rows: TrialBalanceRowDto[];
  totalDebits: string;
  totalCredits: string;
}

// ── Trial balance as at / range (ACC-14) ────────────────────────────────────

/** Opening / movement / closing for one account. Amounts are JSON numbers. */
export interface TrialBalanceRangeRowDto {
  accountId: string;
  accountUid: string;
  accountCode: string;
  accountName: string;
  accountType: AccountType;
  normalBalance: NormalBalance;
  openingDebit: number | string;
  openingCredit: number | string;
  movementDebit: number | string;
  movementCredit: number | string;
  closingDebit: number | string;
  closingCredit: number | string;
}

export interface TrialBalanceRangeDto {
  companyId: string;
  baseCurrency: string | null;
  from: string | null;
  asAt: string;
  branchUid: string | null;
  branchName: string | null;
  periodLabel: string;
  rows: TrialBalanceRangeRowDto[];
  openingDebit: number | string;
  openingCredit: number | string;
  movementDebit: number | string;
  movementCredit: number | string;
  closingDebit: number | string;
  closingCredit: number | string;
}

/** Filters of the "as at" trial balance; dates are yyyy-MM-dd. */
export interface TrialBalanceRangeFilter {
  from?: string;
  asAt?: string;
  branchUid?: string;
}

// ── Posting exceptions (ACC-02) ──────────────────────────────────────────────

/**
 * An automatic GL posting (sale, COGS, goods receipt, reversal…) that failed and was swallowed so
 * its document could stand. BigDecimal `amount` arrives as a JSON number; format with formatMoney.
 */
export interface GlPostingExceptionDto {
  uid: string;
  kind: string;
  sourceType: string | null;
  sourceRef: string | null;
  documentNumber: string | null;
  postingDate: string | null;
  amount: number | string | null;
  reason: string | null;
  failedAt: string;
  status: 'OPEN' | 'RESOLVED';
  resolvedAt: string | null;
  resolvedBy: string | null;
  outcome: 'REPOSTED' | 'ALREADY_POSTED' | 'NOT_NEEDED' | null;
  journalEntryUid: string | null;
  batchNumber: string | null;
}

export interface GlPostingRepostResultDto {
  exceptionUid: string;
  outcome: 'REPOSTED' | 'ALREADY_POSTED' | 'NOT_NEEDED';
  journalEntryUid: string | null;
  batchNumber: string | null;
  postingDate: string | null;
}

export interface GlPostingExceptionFilter {
  sourceType?: string;
  from?: string;
  to?: string;
  includeResolved?: boolean;
}

/** Sales-vs-GL revenue/VAT tie-out (ACC-02). Amounts are JSON numbers. */
export interface GlSalesTieOutDto {
  from: string;
  to: string;
  salesNet: number | string;
  salesVat: number | string;
  glRevenue: number | string;
  glVat: number | string;
  revenueDifference: number | string;
  vatDifference: number | string;
}

// ── Undelivered outbox events (INT-G01) ──────────────────────────────────────

/**
 * A cross-module background event that could not be delivered: FAILED after the retry cap, or
 * PENDING and still retrying after a failure. Read-only; the server never exposes error text.
 */
export interface StuckDomainEventDto {
  uid: string;
  eventType: string;
  aggregateType: string;
  aggregateUid: string;
  status: 'FAILED' | 'PENDING' | 'DISPATCHED';
  attemptCount: number;
  occurredAt: string;
}

export interface StuckDomainEventSummaryDto {
  /** Wire: number (long) */
  failed: number;
  /** Wire: number (long) */
  retrying: number;
}

// ── Cash-book catch-up (G-14) ────────────────────────────────────────────────

/** One re-posted sale (or void / item return / late-sale reclass) missing from the cash book. */
export interface CashBookCatchUpRowDto {
  /** SALE, SALE_VOID, SALE_RETURN or POS_CASH_VARIANCE. */
  mirror: string;
  documentNumber: string | null;
  sourceRef: string;
  journalEntryUid: string;
  /** Cash / bank rows it adds. */
  cashRows: number;
  /** Dry run: WILL_WRITE. Run: WRITTEN or FAILED. */
  outcome: 'WILL_WRITE' | 'WRITTEN' | 'FAILED';
}

/** Dry-run or run result of the one-off cash-book catch-up (GL.POST, company-scoped). */
export interface CashBookCatchUpDto {
  dryRun: boolean;
  /** Re-posted documents still missing from the cash book. */
  found: number;
  /** Run only: documents now in the cash book. */
  written: number;
  /** Run only: documents that could not be written (the rest are untouched; run again). */
  failed: number;
  /** True when more were found than one call handles; run again for the rest. */
  truncated: boolean;
  rows: CashBookCatchUpRowDto[];
}

// ── Period-close pre-check (G-32) ────────────────────────────────────────────

export type CloseCheckSeverity = 'OK' | 'WARNING' | 'INFO';

export interface PeriodCloseCheckItemDto {
  /** Stable code: POSTING_EXCEPTIONS, FAILED_EVENTS, POS_SESSIONS_UNRECONCILED, … */
  code: string;
  severity: CloseCheckSeverity;
  /** User-safe sentence. */
  message: string;
  /** Wire: number (long) */
  count: number;
}

/**
 * Pre-close checklist. Any WARNING blocks the close unless the user chooses "Close anyway" and
 * gives a reason (G-32, owner ruling 2026-12-23).
 */
export interface PeriodCloseCheckDto {
  periodUid: string;
  startDate: string;
  endDate: string;
  items: PeriodCloseCheckItemDto[];
  warnings: number;
}

/** Longest "Close anyway" reason the server keeps (ClosePeriodRequest.REASON_MAX). */
export const CLOSE_REASON_MAX = 500;

/** Body of POST /gl/periods/uid/{uid}/close. Both fields only matter when the checklist has warnings. */
export interface ClosePeriodRequest {
  closeAnyway?: boolean;
  reason?: string;
}

/**
 * Body of POST /gl/periods/uid/{uid}/reopen: a second person's own sign-in details, checked by the
 * server (no session is created for them). Root may send neither.
 */
export interface ReopenPeriodRequest {
  approverUsername?: string;
  approverPassword?: string;
}
