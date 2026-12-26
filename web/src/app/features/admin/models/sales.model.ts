import type { BatchPick, ExpiredStockAction, LineBatchDto } from '../stock/batches/stock-batch.model';
/**
 * Sales feature models — mirrors backend DTOs exactly.
 * All Long id fields are typed `string` (wire contract: Jackson stringifies Longs).
 * Money amounts are strings on the wire (amount: string).
 */

// ── Enums ──────────────────────────────────────────────────────────────────────

export type InvoiceStatus = 'DRAFT' | 'FINALISED' | 'VOID';
export type InvoiceDocumentType = 'INVOICE';
export type VatStatus = 'STANDARD' | 'ZERO_RATED' | 'EXEMPT';
export type TenderType = 'CASH' | 'MOBILE_MONEY' | 'DEPOSIT';

// ── SalesInvoiceDto ───────────────────────────────────────────────────────────

export interface SalesInvoiceDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  documentType: InvoiceDocumentType;
  /** Null until finalised (e.g. INV-0001). */
  invoiceNumber: string | null;
  status: InvoiceStatus;
  /** Read-time resolution of the posted SALES journal entry; null when not finalised/posted. */
  postedGlEntryUid: string | null;
  customerId: string;
  customerName: string;
  /** SAL-28: the customer's uid (for customer-aware price hints); absent from older servers. */
  customerUid?: string | null;
  agentId: string | null;
  agentName: string | null;
  /** Route defaulted from the agent's primary route; may be null. */
  routeUid: string | null;
  routeCode: string | null;
  routeName: string | null;
  currency: string;
  docDiscountAmount: string | null;
  docDiscountPercent: string | null;
  netTotalAmount: string;
  vatTotalAmount: string;
  grossTotalAmount: string;
  /** JSON string from server — display only, not parsed. */
  taxSummary: string | null;
  finalisedAt: string | null;
  finalisedBy: string | null;
  /** Display name of the finalising user (null while unfinalised or unresolved). */
  finalisedByName?: string | null;
  /** ADR-0082: the buyer as printed, copied at finalise. Null on drafts and older invoices. */
  buyerName?: string | null;
  buyerTin?: string | null;
  buyerVrn?: string | null;
  buyerAddress?: string | null;
  /** Why the sale carries no VAT; null for an ordinary sale. */
  vatReliefKind?: 'EXEMPT_CUSTOMER' | 'EXPORT' | null;
  vatReliefRef?: string | null;
  voidedAt: string | null;
  voidedBy: string | null;
  voidReason: string | null;
  notes: string | null;
  /** S-09: the customer's own LPO / PO reference. Absent on older servers. */
  customerPoNumber?: string | null;
  version: string | null;
  createdAt: string | null;
  createdBy: string | null;
  updatedAt: string | null;
  updatedBy: string | null;
  /** ADR-0086. Both amounts include VAT; absent from older servers. */
  billDiscountAmount?: number | string | null;
  billDiscountReason?: string | null;
  offerSavingAmount?: number | string | null;
  pointsEarned?: number | string | null;
  pointsBalance?: number | string | null;
}

// ── SalesInvoiceLineDto ───────────────────────────────────────────────────────

export interface SalesInvoiceLineDto {
  id: string;
  uid: string;
  invoiceId: string;
  companyId: string;
  branchId: string;
  productId: string;
  productCode: string;
  productName: string;
  unitId: string;
  unitName: string;
  quantity: string;
  qtyInBase: string;
  /**
   * FR-SALES-08 / weighed-goods scale-step rounding: what the caller entered before the scale
   * stepped the quantity to a billable increment. Set on every add/update-line call, so it is
   * usually equal to `quantity` — only differs when scale-step rounding actually moved it; null
   * only for lines predating this field.
   * Wire contract: BigDecimal → JSON number — unlike the sibling `quantity`/`qtyInBase` above
   * (legacy-typed `string`), this field is typed to the real wire shape (same precedent as
   * SalesSettingsDto.soApprovalThresholdAmount below).
   */
  requestedQuantity: number | null;
  listPriceAmount: string;
  unitPriceAmount: string;
  priceOverridden: boolean;
  overriddenBy: string | null;
  lineDiscountAmount: string | null;
  lineDiscountPercent: string | null;
  vatStatus: VatStatus;
  vatRate: string;
  netAmount: string;
  vatAmount: string;
  grossAmount: string;
  /**
   * ADR-0056: snapshot of whether unitPriceAmount was sourced from a VAT-inclusive price list —
   * true = unitPriceAmount is a gross (customer-facing) amount, false = net/exclusive.
   */
  priceInclusive: boolean;
  currency: string;
  createdAt: string | null;
  createdBy: string | null;
  /** ADR-0078: each unit needs an IMEI / serial number before the invoice can be finalised. */
  serialTracked?: boolean;
  /** The units on this line; empty for any other product. */
  serials?: SoldSerialDto[];
  /** ADR-0083: the batches on this line. */
  batches?: LineBatchDto[];
  /** ADR-0086: the offer on this line, if any. */
  promotionId?: string | null;
  promotionName?: string | null;
  promotionDiscountAmount?: number | string | null;
}

/** ADR-0078: a unit on a sale or delivery line and the warranty given on it. */
export interface SoldSerialDto {
  serialNumber: string;
  warrantyMonths: number | null;
  /** Last day covered; null on a draft or without warranty. */
  warrantyUntil: string | null;
  /** The unit came back (return or void). */
  returned: boolean;
}

// ── SalesInvoicePaymentDto ────────────────────────────────────────────────────

export interface SalesInvoicePaymentDto {
  id: string;
  uid: string;
  invoiceId: string;
  companyId: string;
  branchId: string;
  tenderType: TenderType;
  amount: string;
  currency: string;
  changeAmount: string;
  reference: string | null;
  receivedAt: string | null;
  receivedBy: string | null;
  createdAt: string | null;
  createdBy: string | null;
}

// ── TaxRateDto ────────────────────────────────────────────────────────────────

export interface TaxRateDto {
  id: string;
  uid: string;
  companyId: string;
  vatStatus: VatStatus;
  rate: string;
  version: string | null;
  createdAt: string | null;
  createdBy: string | null;
  updatedAt: string | null;
  updatedBy: string | null;
}

// ── Request types ─────────────────────────────────────────────────────────────

export interface CreateSalesInvoiceRequest {
  companyUid: string;
  customerUid: string;
  agentUid?: string;
  /** Optional; if omitted the backend defaults from the agent's primary route. */
  routeUid?: string;
  currency: string;
  notes?: string;
  /** S-09: the customer's LPO / PO number (max 60). */
  customerPoNumber?: string;
}

export interface FinaliseInvoiceRequest {
  // intentionally empty per backend contract
}

export interface VoidInvoiceRequest {
  reason: string;
}

export interface AddInvoiceLineRequest {
  productUid: string;
  unitUid: string;
  quantity: string;
  /**
   * The unit price the seller states for this line, used ONLY when the catalogue cannot price it (no
   * price list covers the product in this company) — without it such a company can invoice nothing
   * at all. Not a discount channel: when a list price exists it wins, and changing a listed price is
   * permissioned (`POST .../lines/uid/{lineUid}/override-price`, SALES.INVOICE.OVERRIDE). The server
   * refuses zero or negative. Same field and same meaning as the quotation / sales-order requests.
   */
  unitPriceOverride?: string;
  lineDiscountAmount?: string;
  lineDiscountPercent?: string;
  /**
   * K7 — uid of the supervisor who authorised a discount above the company's ceiling, handed back by
   * a successful step-up (`POST /auth/verify-authority` with `SALES.DISCOUNT.OVERRIDE`). Only ever
   * sent when a supervisor actually approved THIS line; the server re-resolves the uid and requires
   * that user to be active and to genuinely hold the permission in the invoice's company, so sending
   * a uid is not by itself an approval. Omitted on every ordinary line.
   */
  discountAuthorisedByUid?: string;
  /** ADR-0083: omitted or empty = the server chooses. */
  batches?: BatchPick[];
  expiredAuthorisedByUid?: string;
}

/**
 * SAL-12: change a DRAFT line's quantity and/or discount (`PUT .../lines/{lineUid}`). Product and
 * unit are fixed at add time; the discount ceiling applies exactly as on add. Omitted discounts are
 * cleared (the request REPLACES the line's discount).
 */
export interface UpdateInvoiceLineRequest {
  quantity: string;
  lineDiscountAmount?: string;
  lineDiscountPercent?: string;
  discountAuthorisedByUid?: string;
  batches?: BatchPick[];
  expiredAuthorisedByUid?: string;
}

/**
 * Override a DRAFT line's unit price (FR-SALES-08, BR-SALES-09). Requires SALES.INVOICE.OVERRIDE.
 * Wire contract: BigDecimal → JSON number (see requestedQuantity above for the same precedent).
 */
export interface OverrideLinePriceRequest {
  unitPriceAmount: number;
}

export interface AddPaymentRequest {
  tenderType: TenderType;
  amount: string;
  currency: string;
  reference?: string;
}

export interface UpdateTaxRateRequest {
  rate: string;
}

export interface CreateTaxRateRequest {
  companyId: string;
  vatStatus: VatStatus;
  rate: string;
}

// ── Sales Settings DTOs / requests (D-4: SO approval threshold) ──────────────
//
// NOTE: unlike most amount fields on this page (typed `string` per the legacy
// convention above), the backend SalesSettingsDto serialises
// soApprovalThresholdAmount as a BigDecimal, which Jackson emits as a JSON
// *number* (per the wire contract — only Long ids are stringified). Type it
// `number` to match the real wire shape.

/**
 * Per-company policy for a sale line priced at or below its average cost
 * (owner decision 2026-08-01, V93). Serialised as the enum NAME by Jackson.
 *  - OFF     — no check (the default, and the pre-V93 behaviour)
 *  - WARN    — allow the sale, record that it went out at or below cost
 *  - APPROVE — needs a supervisor who holds SALES.BELOW_COST.OVERRIDE
 *  - BLOCK   — always rejected
 */
export type BelowCostAction = 'OFF' | 'WARN' | 'APPROVE' | 'BLOCK';

/**
 * Per-company stance on a line discount above `maxDiscountPercent` (K7, V95). Mirrors the backend
 * `DiscountApprovalAction` enum exactly; serialised as the enum NAME by Jackson.
 *  - OFF     — no ceiling is enforced (the default, and the pre-K7 behaviour)
 *  - WARN    — allow it, and record that it happened
 *  - APPROVE — needs a supervisor who holds SALES.DISCOUNT.OVERRIDE
 *  - BLOCK   — always refused; nobody can authorise it
 */
export type DiscountApprovalAction = 'OFF' | 'WARN' | 'APPROVE' | 'BLOCK';

export interface SalesSettingsDto {
  id: string;
  uid: string;
  companyId: string;
  soApprovalEnabled: boolean;
  soApprovalThresholdAmount: number | null;
  currency: string;
  /**
   * D-9: "block negative stock on sale" toggle (owner decision 2026-07-05, V87).
   * true = overselling allowed (backorder); false (default) = sale blocked when stock is short.
   */
  allowNegativeStock: boolean;
  /** "Sale at or below cost" policy (owner decision 2026-08-01, V93). */
  belowCostAction: BelowCostAction;
  /** "Manager-authorised discount" stance (K7, V95). OFF until a company opts in. */
  discountApprovalAction: DiscountApprovalAction;
  /**
   * The discount percent a cashier may apply unaided. Wire shape is a JSON *number*
   * (BigDecimal → number; only Long ids are stringified), NUMERIC(5,2) so at most two decimals.
   * `null` means "no ceiling configured", which the server reads as ZERO once the stance is
   * APPROVE/BLOCK — every discount then needs a manager. The screen must say exactly that, because
   * showing "no limit" for a state the till enforces as "nothing at all" is the negative-stock
   * failure repeated.
   */
  maxDiscountPercent: number | null;
  /** How this company limits the age of an open till shift (V113). */
  posSessionLimitMode: PosSessionLimitMode;
  /** The company's own limit in hours — set only when the mode is HOURS, else null. */
  posSessionMaxOpenHours: number | null;
  /** The limit the till actually enforces, in hours. 0 = no limit. Read-only. */
  posSessionMaxOpenHoursEffective: number;
  /** The server setting in hours (0 = no limit), whatever this company chose. Read-only. */
  posSessionServerDefaultHours: number;
  /** Days after a sale that another shift may take its items back (V128). 0 = off. */
  posReturnDays: number;
  /** ADR-0083: what happens when only expired stock is left. */
  expiredStockAction: ExpiredStockAction;
  /** ADR-0083: may the cashier pick a batch. */
  allowBatchChoice: boolean;
  /** ADR-0083: stock expiring within this many days is "near expiry". */
  nearExpiryDays: number;
  /** ADR-0084: cashiers count notes and coins when they close a shift. */
  posCountByDenomination?: boolean;
  /** ADR-0084: a cash difference above this needs a reason. In the company's own currency. */
  posVarianceTolerance?: number | null;
  /** ADR-0084: a cashier may reconcile their own shift. */
  posAllowSelfReconcile?: boolean;
  /** ADR-0087: what a sale of a prescription medicine asks for. Absent on an older server. */
  prescriptionAction?: 'OFF' | 'RECORD' | 'REQUIRE';
  controlledSecondPerson?: boolean;
  /** ADR-0086: the company's offers switch. Absent on an older server. */
  offersEnabled?: boolean;
}

/**
 * How a company limits the age of an open till shift before it stops taking sales (V113). Mirrors
 * the backend `PosSessionLimitMode` enum; serialised as the enum NAME.
 *  - SERVER_SETTING — use the server's limit (36 hours unless changed)
 *  - NO_LIMIT       — a shift may stay open indefinitely
 *  - HOURS          — this company's own limit, 12–168 hours
 */
export type PosSessionLimitMode = 'SERVER_SETTING' | 'NO_LIMIT' | 'HOURS';

export interface UpdateSalesSettingsRequest {
  companyUid: string;
  soApprovalEnabled: boolean;
  soApprovalThresholdAmount: number | null;
  currency: string;
  allowNegativeStock: boolean;
  belowCostAction: BelowCostAction;
  /**
   * K7: the stance and its ceiling are ONE policy and the server applies them together. Send BOTH
   * or NEITHER — a ceiling on its own is refused (it used to answer 200 OK and save nothing), and
   * omitting both means "leave the stored policy exactly as it is".
   */
  discountApprovalAction: DiscountApprovalAction;
  /** Null is a real instruction alongside a stance: "no ceiling configured" (enforced as zero). */
  maxDiscountPercent: number | null;
  /**
   * V113: the mode and its hours are ONE policy, like the discount pair. Omitting the mode means
   * "leave the stored limit alone"; hours sent without a mode are refused.
   */
  posSessionLimitMode: PosSessionLimitMode;
  /** Required (12–168) with HOURS; send null with the other modes. */
  posSessionMaxOpenHours: number | null;
  /** Days after a sale that another shift may take its items back (V128): 0 = off, up to 365. */
  posReturnDays: number;
  expiredStockAction: ExpiredStockAction;
  allowBatchChoice: boolean;
  nearExpiryDays: number;
  posCountByDenomination?: boolean;
  posVarianceTolerance?: number;
  posAllowSelfReconcile?: boolean;
  /** ADR-0086. Absent = unchanged. */
  offersEnabled?: boolean;
  /** ADR-0087. Absent = unchanged. */
  prescriptionAction?: 'OFF' | 'RECORD' | 'REQUIRE';
  controlledSecondPerson?: boolean;
}

// ── FiscalReceiptDto (D-6: EFD / fiscal receipts, ADR-0049) ───────────────────
//
// One receipt row per FINALISED invoice. GET returns 404 (mapped to `null` by
// the service) when no receipt has been issued yet — absence is not an error.

export type FiscalReceiptStatus = 'PENDING' | 'ISSUED' | 'FAILED' | 'NOT_CONFIGURED' | 'VOID';

export interface FiscalReceiptDto {
  uid: string;
  invoiceUid: string;
  status: FiscalReceiptStatus;
  providerCode: string | null;
  fiscalNumber: string | null;
  verificationUrl: string | null;
  deviceSerial: string | null;
  issuedAt: string | null;
  attemptCount: number;
  errorDetail: string | null;
  version: string;
  createdAt: string;
}

/** PUT .../lines/{lineUid}/batches (ADR-0083). */
export interface SetLineBatchesRequest {
  batches: BatchPick[];
  expiredAuthorisedByUid?: string;
}
