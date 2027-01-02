/**
 * POS feature models — mirrors backend DTOs exactly (ADR-0029).
 * All Long/BigDecimal fields are typed `string` on the wire.
 */

// ── Enums ──────────────────────────────────────────────────────────────────────

export type PosSessionStatus = 'OPEN' | 'CLOSED' | 'RECONCILED';
/** ADR-0084 A-8: a manual REFUND is refused; refunds go through a sales return. */
export type PosPayoutType = 'PAID_OUT';

/** Cash that left the drawer, by kind, as the shift reads list it. */
export interface PosPayoutSubtotalDto {
  payoutType: string;
  amount: number;
  count: number;
}

/** What a waiter's guests left that the branch has not paid out yet (ADR-0085 A-5). */
export interface TipBalanceDto {
  waiterUid: string;
  waiterName: string;
  unpaid: number;
}

/** Payouts with their own line on a shift read. */
export const NAMED_PAYOUTS: Readonly<Record<string, string>> = {
  TIP_PAYOUT: 'Tips paid to waiters',
  DEPOSIT_REFUND: 'Booking deposits given back',
};
/** What a customer paid with, as counted at close. */
export type PosTenderType = 'CASH' | 'CARD' | 'MOBILE_MONEY' | 'CHEQUE' | 'COMPLIMENTARY' | 'DEPOSIT';
export type MasterStatus = 'ACTIVE' | 'INACTIVE' | 'ARCHIVED';

// ── Takings accounts (ADR-0077) ───────────────────────────────────────────────

/** Payment types that may have their own account. Cash never does. */
export type MappableTender = 'CARD' | 'MOBILE_MONEY' | 'CHEQUE';

/** No branch = the whole company; no till = every till of the branch. */
export interface PosTenderAccountDto {
  uid: string;
  tenderType: MappableTender;
  branchUid?: string | null;
  branchName?: string | null;
  tillUid?: string | null;
  tillName?: string | null;
  cashBankAccountUid: string | null;
  accountCode: string | null;
  accountName: string | null;
  /** The ledger account behind it is switched off, so these takings are booked as Cash. */
  bookedAsCash?: boolean;
}

export interface SetPosTenderAccountRequest {
  companyUid: string;
  branchUid: string | null;
  tillUid: string | null;
  tenderType: MappableTender;
  cashBankAccountUid: string;
}

// ── PosTillDto ────────────────────────────────────────────────────────────────

export interface PosTillDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  name: string;
  status: MasterStatus;
  /** True while a session in status OPEN holds this till. */
  hasOpenSession?: boolean;
  /** The occupying session — who holds the till and since when. Null when free. */
  openSessionUid?: string | null;
  openSessionCashierId?: string | null;
  openSessionOpenedAt?: string | null;
  /** ADR-0068: till may keep selling while it cannot reach the server. */
  offlineAllowed?: boolean;
  /** The branch's main till for restaurant orders without internet (ADR-0085). */
  restaurantOfflineMain?: boolean;
  /**
   * ADR-0074: the user this phone till belongs to (Mobile POS in the OrbixHQ app); null for a
   * counter till. Only that user may open or sell on it, so session pickers leave it out.
   */
  mobileUserId?: string | null;
  /** ADR-0084 A-1: the cash account this till's cash is dropped into. Null = no safe. */
  safeAccountUid?: string | null;
  safeAccountName?: string | null;
}

// ── PosTillHealthDto (G-54, POS-G32) ──────────────────────────────────────────

/**
 * One till's sync health, as far as the server can tell (GET /pos/till-health). Tills send no
 * heartbeat, app version or unsent count yet, so "last contact" is the newest thing the till is
 * known to have done: opened/closed a shift, rung a sale in its open shift, uploaded offline work.
 * Every time is an ISO-8601 instant, null when it never happened.
 */
export interface PosTillHealthDto {
  tillUid: string;
  code: string | null;
  name: string;
  status: MasterStatus;
  mobile: boolean;
  offlineAllowed: boolean;
  shiftOpen: boolean;
  openSessionUid: string | null;
  openCashierName: string | null;
  openSince: string | null;
  lastSaleAt: string | null;
  lastShiftOpenedAt: string | null;
  lastShiftClosedAt: string | null;
  lastSyncAt: string | null;
  lastOfflineAt: string | null;
  /** Offline sales still waiting on a manager (all kinds). */
  /** A long count: arrives as text on the wire. */
  openReviewCount: number | string;
  /** Of those, sales held and not posted. */
  heldCount: number;
  lastContactAt: string | null;
}

// ── Offline POS (ADR-0068) ────────────────────────────────────────────────────

export type OfflineReviewKind = 'PRICE_DIFFERENCE' | 'NEGATIVE_STOCK' | 'CLOSED_PERIOD' | 'BELOW_COST' | 'HELD' | 'NO_PRESCRIPTION';
export type OfflineReviewStatus = 'OPEN' | 'ACKNOWLEDGED';

export interface OfflineReviewDto {
  uid: string;
  kind: OfflineReviewKind;
  status: OfflineReviewStatus;
  offlineNumber: string | null;
  detail: string | null;
  tillName: string | null;
  invoiceUid: string | null;
  invoiceNumber: string | null;
  /** JSON string, HELD items only. Display only — never evaluated. */
  heldRequest: string | null;
  createdAt: string;
  acknowledgedByName: string | null;
  acknowledgedAt: string | null;
  acknowledgeNote: string | null;
  /**
   * ADR-0076: an OPEN held sale whose shift is already closed, so a manager may book it into that
   * shift ("Post sale"). The other offline rules are re-checked on posting.
   */
  postable?: boolean;
  /** The held sale's cash (net of change) that posting moves out of cash over/short. */
  heldCashAmount?: number | string | null;
  /** The shift the sale was rung in. */
  sessionNumber?: string | null;
  /** ADR-0078: lines that need IMEI / serial numbers before this sale can be posted. */
  serialLines?: HeldSerialLine[];
}

export interface HeldSerialLine {
  /** Position of the line in the held sale. */
  lineIndex: number;
  productId: string;
  productName: string;
  quantity: number | string;
}

/** ADR-0076: answer to "Post sale" on a held offline sale. */
export interface PostedHeldSaleDto {
  review: OfflineReviewDto;
  invoiceUid: string;
  invoiceNumber: string;
  flags: string[];
  cashReclassAmount: number | string;
  fromCashOverAmount: number | string;
  toCashShortAmount: number | string;
  /** True when the cash journal waits in the GL posting exceptions (closed period). */
  glPending: boolean;
}

/** ADR-0076 D-6: offline sales posted into a shift after it was closed. */
export interface LateSyncedSalesDto {
  count: number;
  grossTotalAmount: number | string;
  cashAmount: number | string;
  /** Variance minus the late sales' cash; negative = short. Null when the shift has no count. */
  adjustedVarianceAmount: number | string | null;
}

export interface OfflinePeriodDto {
  uid: string;
  tillName: string | null;
  reason: 'UNREACHABLE' | 'MANUAL';
  switchedByName: string | null;
  startedAt: string;
  endedAt: string | null;
  salesCount: number;
}

// ── PosSessionDto ─────────────────────────────────────────────────────────────

export interface PosSessionDto {
  id: string;
  uid: string;
  /** Human-readable session number, e.g. POS-0001 (added in backend v2). */
  sessionNumber: string | null;
  companyId: string;
  branchId: string;
  /**
   * Human labels for the three ids above (UAT 2026-08). The session used to expose
   * `cashierId: "7"` / `posTillId: "1"` / `branchId: "1"` and nothing else, so a shift could not
   * be read without three cross-reference lookups. Null when the row behind the id could not be
   * resolved — render as "—", never fall back to printing the id.
   */
  branchName: string | null;
  posTillId: string;
  tillName: string | null;
  cashierId: string;
  cashierName: string | null;
  status: PosSessionStatus;
  openedAt: string | null;
  closedAt: string | null;
  reconciledAt: string | null;
  openingFloatAmount: string;
  countedCashAmount: string | null;
  expectedCashAmount: string | null;
  varianceAmount: string | null;
  varianceJournalId: string | null;
  notes: string | null;
  /** ADR-0076 D-6: late synced sales of a closed shift; absent/null when none. */
  lateSyncedSales?: LateSyncedSalesDto | null;
  /** ADR-0084 A-1: the till's safe; null = this till has none, so no safe drop or added float. */
  safeAccountName?: string | null;
  /** The company counts the drawer by note and coin at close. */
  countByDenomination?: boolean;
  /** What was counted at close, per payment type. */
  counts?: PosSessionCountDto[] | null;
  varianceReason?: string | null;
  reconciledByName?: string | null;
  /** The cash difference is above the company's limit. Sent only to someone who may reconcile. */
  needsVarianceReason?: boolean | null;
  /** ADR-0092: what looks wrong in the count of a shift waiting to be reconciled. */
  countWarnings?: SessionCountWarningDto[] | null;
}

/** ADR-0092: something that looks wrong in a cash count. It warns; the server never refuses. */
export interface SessionCountWarningDto {
  code: string;
  message: string;
}

/** ADR-0092: the cash last counted on a till and not banked since. */
export interface LastTillCountDto {
  sessionNumber: string;
  closedAt: string | null;
  countedCashAmount: number | string;
}

/** ADR-0084 A-5: one payment type's count. `systemAmount` is null when withheld (blind count). */
export interface PosSessionCountDto {
  tenderType: PosTenderType;
  amount: number | string;
  systemAmount?: number | string | null;
  denominations?: PosDenominationDto[] | null;
}

export interface PosDenominationDto {
  value: number;
  quantity: number;
}

/** ADR-0084 A-3: cash added to the drawer from the safe. */
export interface PosTopUpDto {
  uid: string;
  amount: number | string;
  note?: string | null;
  recordedAt?: string | null;
  recordedByName?: string | null;
  approvedByName?: string | null;
}

// ── XReadDto ──────────────────────────────────────────────────────────────────

export interface XReadDto {
  sessionUid: string;
  posTillId: string;
  tillName: string | null;
  cashierId: string;
  cashierName: string | null;
  branchId: string;
  branchName: string | null;
  openedAt: string | null;
  openingFloatAmount: string;
  /** Null for a reader who may not settle the till: takings give the expected cash away. */
  totalSalesAmount: string | null;
  totalPayoutsNetAmount: string;
  /** Null when withheld from a reader who may not settle the till (POS-04). */
  expectedCashAmount: string | null;
  invoiceCount: number;
  /** ADR-0084 A-4: cash moved to the safe (part of the payouts total) and cash added from it. */
  safeDropTotal?: number | string | null;
  topUpTotal?: number | string | null;
  counts?: PosSessionCountDto[] | null;
  payoutSubtotals?: PosPayoutSubtotalDto[] | null;
  /** ADR-0085 A-5: tips by payment type; not part of sales. */
  tips?: { tenderType: string; amount: number }[] | null;
}

// ── ZReadDto ──────────────────────────────────────────────────────────────────

export interface ZReadDto {
  sessionUid: string;
  posTillId: string;
  tillName: string | null;
  cashierId: string;
  cashierName: string | null;
  branchId: string;
  branchName: string | null;
  openedAt: string | null;
  closedAt: string | null;
  reconciledAt: string | null;
  openingFloatAmount: string;
  totalSalesAmount: string;
  totalPayoutsNetAmount: string;
  expectedCashAmount: string;
  countedCashAmount: string;
  varianceAmount: string;
  varianceJournalId: string | null;
  invoiceCount: number;
  notes: string | null;
  safeDropTotal?: number | string | null;
  topUpTotal?: number | string | null;
  counts?: PosSessionCountDto[] | null;
  payoutSubtotals?: PosPayoutSubtotalDto[] | null;
  /** ADR-0085 A-5: tips by payment type; not part of sales. */
  tips?: { tenderType: string; amount: number }[] | null;
}

// ── Request types ─────────────────────────────────────────────────────────────

export interface CreatePosTillRequest {
  companyUid: string;
  branchId: string;
  name: string;
  safeAccountUid?: string | null;
}

/** `safeAccountUid: null` takes the safe off the till. */
export interface UpdatePosTillRequest {
  name: string;
  safeAccountUid: string | null;
}

export interface OpenSessionRequest {
  tillUid: string;
  openingFloatAmount: string;
}

export interface PosPayoutRequest {
  payoutType: PosPayoutType;
  amount: string;
  reason: string;
}

/** Body of a safe drop and of an added float (ADR-0084 A-2 / A-3). */
export interface PosSafeMoveRequest {
  amount: string;
  note?: string;
  /** The supervisor who approved it; adding float needs one unless the caller may reconcile. */
  authorisedByUid?: string;
}

export interface CloseCountRequest {
  tenderType: PosTenderType;
  amount: string;
  denominations?: PosDenominationDto[];
}

export interface CloseSessionRequest {
  countedCashAmount: string;
  notes?: string;
  /** The CASH entry must equal `countedCashAmount`. */
  counts?: CloseCountRequest[];
}

export interface ReconcileSessionRequest {
  notes?: string;
  varianceReason?: string;
}

export interface PosSaleLineRequest {
  productId: string;
  unitId: string;
  quantity: string;
  unitPrice: string;
  lineDiscountAmount?: string;
  /**
   * K7 — optional. The `authoriserUid` from a successful manager step-up
   * (`POST /api/v1/auth/verify-authority` with permission `SALES.DISCOUNT.OVERRIDE`).
   *
   * Per LINE, not per sale: a basket may hold one heavily discounted item and nine ordinary ones,
   * and a single sale-level flag would let the approval for the first wave the rest through. Only
   * consulted when the company's discount policy is APPROVE and the line's discount exceeds the
   * ceiling; the server re-verifies the named user's authority in the invoice's company, so the
   * uid alone is never enough.
   */
  discountAuthorisedByUid?: string;
  /** ADR-0078: one IMEI / serial number per base unit, for a tracked product only. */
  serialNumbers?: string[];
}

export interface PosSaleRequest {
  sessionUid: string;
  customerId: string;
  agentId?: string;
  currency: string;
  lines: PosSaleLineRequest[];
  tenderedAmount: string;
  notes?: string;
  /** ADR-0086: sent when the screen shows offer prices. */
  offersVersion?: number;
  expectedTotal?: number;
  pricedAt?: string;
  billDiscount?: BillDiscountRequest;
}

// ── Offers and bill discount at the till (ADR-0086) ─────────────────────────

export type BillDiscountReason =
  | 'DAMAGED' | 'LOYAL_CUSTOMER' | 'BULK_BUY' | 'PRICE_MATCH' | 'ROUNDING' | 'OTHER';

/** `percent` or `amount` (VAT included), never both. */
export interface BillDiscountRequest {
  percent?: number;
  amount?: number;
  reason: BillDiscountReason;
  authorisedByUid?: string;
}

export interface PosQuoteRequest {
  sessionUid: string;
  customerId: string;
  currency: string;
  lines: PosSaleLineRequest[];
  billDiscount?: BillDiscountRequest;
}

export interface PosQuoteLine {
  lineNo: number;
  productId: string;
  unitId: string;
  unitPrice: number;
  priceInclusive: boolean;
  offerId: string | null;
  offerName: string | null;
  offerDiscount: number;
  lineDiscount: number;
  net: number;
  vat: number;
  gross: number;
}

export interface PosQuoteDto {
  offersEnabled: boolean;
  offersVersion: number;
  pricedAt: string;
  currency: string;
  lines: PosQuoteLine[];
  offerSaving: number;
  billDiscountAmount: number;
  net: number;
  vat: number;
  gross: number;
}
