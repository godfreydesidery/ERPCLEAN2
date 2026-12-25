/**
 * Tax module models (VAT returns + WHT).
 * All Long/BigDecimal fields arrive as numbers on the wire — coerce defensively with +v.
 * NEVER call .startsWith/.trim on a money value.
 * Mirrors backend DTOs exactly (ADR-0017).
 */

// ── Enums (string unions) ────────────────────────────────────────────────────

export type VatReturnStatus = 'DRAFT' | 'FILED';
export type VatAdjustmentReason =
  | 'BAD_DEBT_RELIEF'
  | 'PRIOR_PERIOD_CORRECTION'
  | 'CREDIT_NOTE_VAT'
  | 'DEBIT_NOTE_VAT'
  | 'OTHER';
export type VatAdjustmentSign = 'INCREASE' | 'DECREASE';
export type WhtKind = 'WHT_ON_PAYMENT' | 'WHT_ON_RECEIPT';

// ── VAT Return Band ───────────────────────────────────────────────────────────

/**
 * VatReturnBandDto — one tax-band row on the return face.
 * taxableBase and outputVat arrive as numbers; coerce with +v.
 */
export interface VatReturnBandDto {
  /** Wire: number */
  id: string;
  /** Wire: number */
  vatReturnId: string;
  /** e.g. STANDARD, ZERO_RATED, EXEMPT */
  taxBand: string;
  /** Wire: number — coerce with +(dto.taxableBase) */
  taxableBase: number | string;
  /** Wire: number — coerce with +(dto.outputVat) */
  outputVat: number | string;
}

// ── VAT Return ────────────────────────────────────────────────────────────────

/**
 * VatReturnDto — the return face.
 * All BigDecimal fields arrive as numbers; coerce with +v.
 */
export interface VatReturnDto {
  /** Wire: number */
  id: string;
  uid: string;
  /** Wire: number */
  companyId: string;
  returnNumber: string;
  periodYear: number;
  periodMonth: number;
  periodStart: string;
  periodEnd: string;
  dueDate: string;
  status: VatReturnStatus;
  /** Wire: number — coerce with +(dto.outputVat) */
  outputVat: number | string;
  /** Wire: number — coerce with +(dto.inputVat) */
  inputVat: number | string;
  /** Wire: number — coerce with +(dto.adjustmentsTotal) */
  adjustmentsTotal: number | string;
  /** Wire: number — coerce with +(dto.openingCredit) */
  openingCredit: number | string;
  /** Wire: number — coerce with +(dto.netVat); positive = payable to TRA, negative = credit c/f */
  netVat: number | string;
  /** Wire: number — coerce with +(dto.closingCredit) */
  closingCredit: number | string;
  /** Wire: number | null */
  priorReturnId: string | null;
  filingReference: string | null;
  filingDate: string | null;
  postedJournalUid: string | null;
  filedAt: string | null;
  /** Wire: number | null */
  filedBy: string | null;
  /** Wire: number | null — sum of taxable bases (ex-VAT) across bands. Coerce with +v. */
  salesTurnover: number | string | null;
  /** Wire: number | null — input-side turnover; out of scope for now, render "—" if null. */
  purchasesTurnover: number | string | null;
  /** Wire: number | null — zero-rated portion of salesTurnover. Coerce with +v. */
  zeroRatedSales: number | string | null;
  /** Wire: number | null — exempt portion of salesTurnover. Coerce with +v. */
  exemptSales: number | string | null;
  /** ACC-07: when the latest payment to TRA was recorded (ISO instant), null until paid. */
  paidAt?: string | null;
  /** Wire: number | null — cumulative amount paid to TRA. Coerce with +v. */
  paidAmount?: number | string | null;
  paymentReference?: string | null;
  bands: VatReturnBandDto[];
}

/** ACC-07: pay a filed return's VAT from a cash/bank account (POST .../payments). */
export interface RecordTaxPaymentRequest {
  cashBankAccountUid: string;
  paymentDate: string;
  /** Omit to pay everything still owed. */
  amount?: string;
  reference?: string;
}

/** ACC-07: pay all unpaid supplier WHT of a period to TRA (POST /wht/register/payments). */
export interface WhtPeriodPaymentRequest {
  /** Wire: number */
  companyId: string;
  periodStart: string;
  periodEnd: string;
  cashBankAccountUid: string;
  paymentDate: string;
  remittanceRef: string;
}

/** ACC-07: outcome of a WHT payment. */
export interface WhtPaymentResultDto {
  certificatesRemitted: number;
  /** Wire: number — coerce with +v. */
  amountPaid: number | string;
  cashTransactionUid: string | null;
}

/** RPT-14 / PAR-06: which VAT schedule to export. */
export type VatScheduleKind = 'sales' | 'purchases';

// ── G-20: prior-period documents + ledger tie-out ──────────────────────────────

/** One document dated in an already-filed month, carried by a later return at its original date. */
export interface VatPriorPeriodLine {
  side: 'OUTPUT' | 'INPUT';
  /** INVOICE | CREDIT_NOTE (output); BILL | DEBIT_NOTE | CASH_EXPENSE (input) */
  documentType: string;
  originalDate: string;
  /** Number of the filed return of that month, which did not include it. */
  originalReturn: string | null;
  enteredOn: string | null;
  documentNumber: string | null;
  ourReference: string | null;
  partyName: string | null;
  tin: string | null;
  vrn: string | null;
  /** Wire: number — coerce with +v. Credit and debit notes are negative. */
  net: number | string;
  /** Wire: number — coerce with +v. Credit and debit notes are negative. */
  vat: number | string;
}

/** GET /vat/returns/uid/{uid}/prior-period-documents (VAT.VIEW). */
export interface VatPriorPeriodDto {
  returnNumber: string;
  status: VatReturnStatus;
  /** False for a return filed before prior-period carry existed (it carried nothing). */
  carried: boolean;
  /** Wire: number — part of the return's output VAT from earlier months. */
  outputVat: number | string;
  /** Wire: number — part of the return's input VAT from earlier months. */
  inputVat: number | string;
  lines: VatPriorPeriodLine[];
  /** Missed by returns filed before the carry existed — for review only, not in the totals. */
  notCarried: VatPriorPeriodLine[];
}

export type VatTieOutItemKind = 'PRIOR_PERIOD_ON_RETURN' | 'ENTERED_AFTER_FILING' | 'OTHER_GL_ENTRY';

export interface VatTieOutItem {
  kind: VatTieOutItemKind;
  date: string | null;
  reference: string | null;
  description: string | null;
  journalUid: string | null;
  /** Wire: number — the item's effect on (return − ledger). */
  amount: number | string;
}

export interface VatTieOutSide {
  accountCode: string | null;
  accountName: string | null;
  /** Wire: number */
  returnVat: number | string;
  /** Wire: number */
  glMovement: number | string;
  /** Wire: number — returnVat − glMovement */
  difference: number | string;
  items: VatTieOutItem[];
  /** Wire: number — difference not explained by the items */
  unexplained: number | string;
}

/** GET /vat/returns/uid/{uid}/gl-tie-out (VAT.VIEW). */
export interface VatGlTieOutDto {
  returnNumber: string;
  status: VatReturnStatus;
  periodStart: string;
  periodEnd: string;
  figuresAsOf: string | null;
  output: VatTieOutSide;
  input: VatTieOutSide;
}

// ── VAT Adjustment ─────────────────────────────────────────────────────────────

/**
 * VatAdjustmentDto — one manual adjustment line.
 * amount arrives as number; coerce with +v.
 */
export interface VatAdjustmentDto {
  /** Wire: number */
  id: string;
  uid: string;
  /** Wire: number */
  vatReturnId: string;
  /** Wire: number */
  companyId: string;
  reason: VatAdjustmentReason;
  sign: VatAdjustmentSign;
  /** Wire: number — coerce with +(dto.amount) */
  amount: number | string;
  narrative: string | null;
}

// ── Request DTOs ──────────────────────────────────────────────────────────────

export interface OpenVatReturnRequest {
  companyUid: string;
  periodYear: number;
  periodMonth: number;
}

export interface FileVatReturnRequest {
  filingReference: string;
  filingDate: string;
}

export interface AddVatAdjustmentRequest {
  reason: VatAdjustmentReason;
  sign: VatAdjustmentSign;
  /** Send as string representation of decimal */
  amount: string;
  narrative?: string;
}

// ── WHT Type ──────────────────────────────────────────────────────────────────

/**
 * WhtTypeDto — a WHT rate master record.
 * ratePct arrives as number; coerce with +v.
 */
export interface WhtTypeDto {
  /** Wire: number */
  id: string;
  uid: string;
  /** Wire: number */
  companyId: string;
  code: string;
  name: string;
  kind: WhtKind;
  /** Wire: number — coerce with +(dto.ratePct) */
  ratePct: number | string;
  active: boolean;
}

export interface CreateWhtTypeRequest {
  companyUid: string;
  code: string;
  name: string;
  kind: WhtKind;
  /** Send as string representation of decimal */
  ratePct: string;
}

export interface UpdateWhtTypeRequest {
  name: string;
  /** Send as string representation of decimal */
  ratePct: string;
  active: boolean;
}

// ── WHT Register ──────────────────────────────────────────────────────────────

/**
 * WhtRegisterRowDto — one certificate row in the period register.
 * taxableBase and whtAmount arrive as numbers; coerce with +v.
 */
export interface WhtRegisterRowDto {
  whtNumber: string;
  kind: WhtKind;
  partyKind: string;
  partyName: string;
  sourceRef: string;
  /** Wire: number — coerce with +(dto.taxableBase) */
  taxableBase: number | string;
  /** Wire: number — coerce with +(dto.whtAmount) */
  whtAmount: number | string;
  certificateDate: string;
  /** ACC-07: the certificate's uid (handle for remit); absent on older servers. */
  uid?: string | null;
  /** ACC-07: already remitted to TRA. */
  remitted?: boolean;
}

/**
 * WhtRegisterDto — the period register.
 * totalPayable and totalReceivable arrive as numbers; coerce with +v.
 */
export interface WhtRegisterDto {
  /** Wire: number */
  companyId: string;
  periodStart: string;
  periodEnd: string;
  payableRows: WhtRegisterRowDto[];
  /** Wire: number — coerce with +(dto.totalPayable) */
  totalPayable: number | string;
  receivableRows: WhtRegisterRowDto[];
  /** Wire: number — coerce with +(dto.totalReceivable) */
  totalReceivable: number | string;
}
