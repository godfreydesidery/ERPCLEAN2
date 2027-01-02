/**
 * Cash & Bank feature models.
 * All Long/BigDecimal fields arrive as numbers on the wire — coerce defensively with +v.
 * NEVER call .startsWith/.trim on a money value.
 * Mirrors the backend cashbank controller DTOs exactly (ADR-0016).
 */

// ── Enums (string unions) ────────────────────────────────────────────────────

export type CashBankAccountType = 'CASH' | 'BANK';
export type CashTxnDirection = 'IN' | 'OUT';
export type CashTxnType =
  | 'AR_RECEIPT'
  | 'AP_PAYMENT'
  | 'TRANSFER_IN'
  | 'TRANSFER_OUT'
  | 'DIRECT_ENTRY'
  | 'SALE_TENDER'
  | 'SALE_REFUND'
  | 'POS_PAYOUT'
  | 'POS_VARIANCE'
  | 'RECEIPT'
  | 'PAYMENT'
  | 'CHEQUE';
export type ChequeStatus = 'PENDING' | 'CLEARED' | 'CANCELLED';
export type ReconciliationStatus = 'DRAFT' | 'COMPLETED';

// ── Cash / Bank Account ──────────────────────────────────────────────────────

/**
 * CashTillOptionDto — narrow till picker row from GET /cash/accounts/tills (LRB-03): ACTIVE
 * CASH-type accounts only, no balances or bank detail. Reachable with the cash-count codes.
 */
export interface CashTillOptionDto {
  /** Wire: JSON string (Long). */
  id: string;
  uid: string;
  code: string;
  name: string;
  branchId: string | null;
  currency: string | null;
}

/**
 * CashAccountOptionDto — narrow account picker row from GET /cash/accounts/options (ARC-05): ACTIVE
 * cash, bank and mobile-money accounts, no balances or bank detail. Reachable with
 * AR.RECEIPT.RECORD / CASH.ENTRY.RECORD as well as CASH.VIEW. Mobile-money wallets are BANK-type.
 */
export interface CashAccountOptionDto {
  /** Wire: JSON string (Long). */
  id: string;
  uid: string;
  code: string;
  name: string;
  accountType: CashBankAccountType;
  branchId: string | null;
  currency: string | null;
  isDefault: boolean;
  /** True when the account belongs to the branch the caller is working in. */
  inCurrentBranch: boolean;
}

/**
 * CashBankAccountDto — mirrors the backend record.
 * id, companyId, branchId, glAccountId arrive as numbers on wire — coerce with +v if needed.
 */
export interface CashBankAccountDto {
  /** Wire: number */
  id: string;
  uid: string;
  /** Wire: number */
  companyId: string;
  /** Wire: number | null */
  branchId: string | null;
  code: string;
  name: string;
  accountType: CashBankAccountType;
  bankName: string | null;
  bankAccountNo: string | null;
  bankBranch: string | null;
  currency: string;
  /** Wire: number */
  glAccountId: string;
  isDefault: boolean;
  active: boolean;
}

export interface CreateCashBankAccountRequest {
  companyUid: string;
  branchUid?: string;
  name: string;
  accountType: CashBankAccountType;
  bankName?: string;
  bankAccountNo?: string;
  bankBranch?: string;
  /** uid of the linked GL asset account */
  glAccountUid: string;
  setAsDefault: boolean;
}

export interface UpdateCashBankAccountRequest {
  name?: string;
  bankName?: string;
  bankAccountNo?: string;
  bankBranch?: string;
  active?: boolean;
}

// ── Cash Transaction ─────────────────────────────────────────────────────────

/**
 * CashTransactionDto.
 * amount arrives as number on wire — coerce with +v.
 */
export interface CashTransactionDto {
  /** Wire: number */
  id: string;
  uid: string;
  /** Wire: number */
  companyId: string;
  /** Wire: number */
  cashBankAccountId: string;
  txnNumber: string;
  txnDate: string;
  direction: CashTxnDirection;
  /** Wire: number — coerce with +(dto.amount) */
  amount: number | string;
  currency: string;
  txnType: CashTxnType;
  sourceRef: string | null;
  /** Wire: number | null */
  counterGlAccountId: string | null;
  journalEntryRef: string | null;
  cleared: boolean;
  /** Wire: number | null */
  clearedInReconciliationId: string | null;
  memo: string | null;
}

// ── Cash Transfer ────────────────────────────────────────────────────────────

/**
 * CashTransferDto.
 * amount arrives as number on wire.
 */
export interface CashTransferDto {
  /** Wire: number */
  id: string;
  uid: string;
  /** Wire: number */
  companyId: string;
  transferNumber: string;
  /** Wire: number */
  sourceAccountId: string;
  sourceAccountUid: string;
  /** Wire: number */
  destinationAccountId: string;
  destinationAccountUid: string;
  transferDate: string;
  /** Wire: number — coerce with +(dto.amount) */
  amount: number | string;
  currency: string;
  reference: string | null;
  /** Wire: number */
  outTxnId: string;
  /** Wire: number */
  inTxnId: string;
  journalEntryRef: string | null;
}

export interface RecordTransferRequest {
  companyUid: string;
  sourceAccountUid: string;
  destinationAccountUid: string;
  /** Send as string representation of decimal */
  amount: string;
  transferDate: string;
  reference?: string;
}

// ── Direct Entry ─────────────────────────────────────────────────────────────

export interface RecordDirectEntryRequest {
  companyUid: string;
  cashBankAccountUid: string;
  direction: CashTxnDirection;
  /** Send as string representation of decimal */
  amount: string;
  txnDate: string;
  /** uid of the counter GL account */
  counterGlAccountUid: string;
  memo?: string;
  /**
   * ACC-13 / PAR-08: input VAT included in `amount` (money OUT only). Posts DR VAT Input for it and
   * DR the counter account for the rest; the VAT return claims it. Decimal string.
   */
  vatAmount?: string;
}

// ── Cheque ───────────────────────────────────────────────────────────────────

/**
 * ChequeDto.
 * amount arrives as number on wire.
 */
export interface ChequeDto {
  /** Wire: number */
  id: string;
  uid: string;
  /** Wire: number */
  companyId: string;
  /** Wire: number */
  cashBankAccountId: string;
  chequeNumber: string;
  payee: string;
  /** Wire: number — coerce with +(dto.amount) */
  amount: number | string;
  currency: string;
  issueDate: string;
  valueDate: string;
  status: ChequeStatus;
  apPaymentUid: string | null;
  cashTransactionUid: string | null;
  clearedAt: string | null;
  cancelledAt: string | null;
}

export interface RegisterChequeRequest {
  companyUid: string;
  cashBankAccountUid: string;
  chequeNumber: string;
  payee: string;
  /** Send as string */
  amount: string;
  issueDate: string;
  valueDate: string;
  apPaymentUid?: string;
  cashTransactionUid?: string;
}

// ── Bank Reconciliation ──────────────────────────────────────────────────────

/**
 * BankReconciliationDto.
 * statementClosingBalance and clearedBookBalance arrive as numbers.
 */
export interface BankReconciliationDto {
  /** Wire: number */
  id: string;
  uid: string;
  /** Wire: number */
  companyId: string;
  /** Wire: number */
  cashBankAccountId: string;
  reconciliationNumber: string;
  statementDate: string;
  /** Wire: number | null — the bank statement's opening balance (carried from the last completed reconciliation). */
  statementOpeningBalance?: number | string | null;
  /** Wire: number — coerce with +v */
  statementClosingBalance: number | string;
  /** Wire: number — coerce with +v */
  clearedBookBalance: number | string;
  status: ReconciliationStatus;
  /** Wire: number | null */
  reconciledBy: string | null;
  completedAt: string | null;
}

export interface OpenReconciliationRequest {
  companyUid: string;
  cashBankAccountUid: string;
  statementDate: string;
  /** Send as string. Omit to carry forward the last completed reconciliation's closing balance. */
  statementOpeningBalance?: string;
  /** Send as string */
  statementClosingBalance: string;
}

export interface MarkClearedRequest {
  transactionUids: string[];
  cleared: boolean;
}

// ── Cash Count (D-7 PR-A — end-of-day drawer count) ─────────────────────────

export type CashCountStatus = 'OPEN' | 'COUNTED' | 'RECONCILED';

/**
 * CashCountDenominationLineDto — one row of the denomination breakdown.
 * lineAmount = denomination * quantity, computed server-side too.
 */
export interface CashCountDenominationLineDto {
  /** Face value, e.g. 10000, 5000, ... — wire: number */
  denomination: number;
  quantity: number;
  /** Wire: number — coerce with +v */
  lineAmount: number;
}

/**
 * CashCountDto — mirrors the backend record (ADR-0050, D-7 PR-A; cross-checked against
 * com.erp.modules.cashbank.domain.dto.CashCountDto).
 * expectedAmount/countedAmount/varianceAmount arrive as numbers — coerce with +v.
 * expectedAmount is SERVER-DERIVED (till book balance as-of businessDate) — never typed by the user.
 */
export interface CashCountDto {
  /** Wire: number */
  id: string;
  uid: string;
  /** Wire: number */
  companyId: string;
  /** Null only if the linked till could not be resolved (defensive; not expected in normal flow). */
  cashBankAccountUid: string | null;
  cashBankAccountName: string | null;
  countNumber: string;
  businessDate: string;
  /** Wire: number — coerce with +v. Derived server-side; read-only in the UI. */
  expectedAmount: number | string;
  /** Wire: number — coerce with +v. Σ denomination lines. */
  countedAmount: number | string;
  /** Wire: number — coerce with +v. counted - expected (over>0 / short<0). */
  varianceAmount: number | string;
  currency: string;
  status: CashCountStatus;
  journalEntryRef: string | null;
  denominations: CashCountDenominationLineDto[];
  countedAt: string | null;
  reconciledAt: string | null;
}

export interface OpenCashCountRequest {
  companyUid: string;
  /** uid of a CASH-type cash_bank_account (the till) */
  cashBankAccountUid: string;
  businessDate: string;
}

export interface RecordDenominationsLineInput {
  denomination: number;
  quantity: number;
}

export interface RecordDenominationsRequest {
  lines: RecordDenominationsLineInput[];
}

// ── Statements / Balances ────────────────────────────────────────────────────

/**
 * CashAccountBalanceDto.
 * bookBalance arrives as number.
 */
export interface CashAccountBalanceDto {
  /** Wire: number */
  cashBankAccountId: string;
  cashBankAccountUid: string;
  accountCode: string;
  accountName: string;
  /** Wire: number — coerce with +v */
  bookBalance: number | string;
  currency: string;
}

/**
 * CashAccountStatementDto.
 * currentBalance arrives as number.
 */
export interface CashAccountStatementDto {
  /** Wire: number */
  cashBankAccountId: string;
  cashBankAccountUid: string;
  accountName: string;
  /** Wire: number — coerce with +v */
  currentBalance: number | string;
  currency: string;
  transactions: CashTransactionDto[];
}

/**
 * CashGlReconciliationDto.
 * bookBalance, linkedGlBalance, difference arrive as numbers.
 */
export interface CashGlReconciliationDto {
  cashBankAccountUid: string;
  accountName: string;
  /** Wire: number */
  linkedGlAccountId: string;
  linkedGlAccountCode: string;
  /** Wire: number — coerce with +v */
  bookBalance: number | string;
  /** Wire: number — coerce with +v */
  linkedGlBalance: number | string;
  /** Wire: number — coerce with +v */
  difference: number | string;
}

// ── Petty Cash (D-7 PR-B — imprest fund + disbursement/replenishment/adjustment ledger) ────

export type PettyCashFundStatus = 'ACTIVE' | 'INACTIVE' | 'ARCHIVED';
export type PettyCashTxnType = 'DISBURSEMENT' | 'REPLENISHMENT' | 'ADJUSTMENT';

/**
 * PettyCashFundDto — mirrors the backend record (ADR-0050 D-7 PR-B).
 * floatAmount/balanceAmount arrive as numbers — coerce with +v. Record-only this slice
 * (D-7.1): the fund is its own aggregate, NOT a cash_bank_account (D-7.4) — no 1:1 GL link,
 * kept out of the cash-book / bank-reconciliation surface. GL auto-posting is a follow-up (D-7.7).
 */
export interface PettyCashFundDto {
  uid: string;
  /** Wire: number */
  companyId: string;
  /** Wire: number */
  branchId: string;
  code: string;
  name: string;
  /** Wire: number | null — soft-FK to app_users; no custodian assigned if null */
  custodianUid: string | null;
  custodianName: string | null;
  /** Wire: number — coerce with +v. Authorised imprest ceiling. */
  floatAmount: number | string;
  /** Wire: number — coerce with +v. Current cash on hand. */
  balanceAmount: number | string;
  currency: string;
  status: PettyCashFundStatus;
  version: string;
  createdAt: string;
}

export interface CreatePettyCashFundRequest {
  companyUid: string;
  code: string;
  name: string;
  custodianUid?: string;
  floatAmount: number;
  currency: string;
}

export interface UpdatePettyCashFundRequest {
  name?: string;
  custodianUid?: string;
  floatAmount?: number;
  status?: PettyCashFundStatus;
}

/**
 * PettyCashTransactionDto — mirrors the backend record (ADR-0050 D-7 PR-B).
 * amount/balanceAfter arrive as numbers — coerce with +v. For DISBURSEMENT/REPLENISHMENT `amount`
 * is a positive magnitude (direction implied by txnType). For ADJUSTMENT `amount` is a SIGNED delta
 * (negative decreases the balance) — its direction is NOT implied by the type. Use the component's
 * txnEffect() to render a consistent signed balance impact. ARC-10: every new movement posts to the
 * GL — glAccountUid is the account on the other side of petty cash (expense / funding / over-short)
 * and journalEntryRef the posted entry (null on movements recorded before petty cash posted).
 */
export interface PettyCashTransactionDto {
  uid: string;
  fundUid: string;
  txnNumber: string;
  txnType: PettyCashTxnType;
  txnDate: string;
  /** Wire: number — coerce with +v */
  amount: number | string;
  /** Wire: number — coerce with +v. Fund balance immediately after this txn. */
  balanceAfter: number | string;
  glAccountUid: string | null;
  reference: string | null;
  description: string | null;
  createdAt: string;
  /** ARC-10: the GL entry this movement posted; absent on older rows / servers. */
  journalEntryRef?: string | null;
}

export interface RecordPettyCashTransactionRequest {
  type: PettyCashTxnType;
  amount: number;
  txnDate: string;
  /** DISBURSEMENT: the expense account (required, ARC-10). REPLENISHMENT: a funding GL account. */
  glAccountUid?: string;
  reference?: string;
  description?: string;
  /** REPLENISHMENT: the cash/bank account the top-up came from (absent = company default). */
  sourceCashBankAccountUid?: string;
}

// ── Bank deposit (ADR-0084 A-10) ─────────────────────────────────────────────

/** A closed shift not yet in any deposit. */
export interface OpenDepositSessionDto {
  uid: string;
  sessionNumber: string | null;
  tillName: string | null;
  cashierName: string | null;
  closedAt: string | null;
  countedCashAmount: number | string | null;
  safeDropTotal: number | string | null;
}

export interface BankDepositDto {
  uid: string;
  depositNumber: string;
  depositDate: string;
  slipNumber: string;
  fromAccountUid?: string | null;
  fromAccountName: string | null;
  bankAccountUid?: string | null;
  bankAccountName: string | null;
  amount: number | string;
  currency: string;
  note?: string | null;
  createdByName?: string | null;
  createdAt?: string | null;
  sessions?: OpenDepositSessionDto[] | null;
}

export interface RecordBankDepositRequest {
  depositDate: string;
  slipNumber: string;
  fromAccountUid: string;
  bankAccountUid: string;
  amount: string;
  note?: string;
  sessionUids?: string[];
}

// ── Expenses in plain words (ADR-0093) ───────────────────────────────────────

export type ExpenseKind = 'RENT' | 'WAGES' | 'UTILITIES' | 'TRANSPORT' | 'OTHER';

export interface ExpenseKindDto {
  kind: ExpenseKind;
  label: string;
}

export interface RecordExpenseRequest {
  companyUid: string;
  kind: ExpenseKind;
  amount: string;
  paidOn: string;
  cashBankAccountUid: string;
  note?: string;
  vatAmount?: string;
}

export interface ExpenseDto {
  uid: string;
  txnNumber: string;
  /** Null when it was recorded on another expense account, from the Cash / Bank Entry screen. */
  kind: ExpenseKind | null;
  what: string;
  amount: number | string;
  currency: string;
  paidOn: string;
  cashBankAccountUid: string;
  paidFrom: string;
  note: string | null;
}
