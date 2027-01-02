/**
 * Purchases feature models — mirrors backend DTOs exactly.
 * All Long id fields are typed `string` (wire contract: Jackson stringifies Longs).
 * BigDecimal amounts arrive as strings on the wire.
 * Timestamps (Instant / LocalDate) arrive as ISO strings.
 */

// ── Enums ───────────────────────────────────────────────────────────────────────

export type PurchaseOrderStatus =
  | 'DRAFT'
  | 'ORDERED'
  | 'PARTIALLY_RECEIVED'
  | 'RECEIVED'
  | 'CLOSED'
  | 'VOID';

export type GoodsReceiptStatus = 'DRAFT' | 'RECEIVED' | 'VOID';

// ── PurchaseOrderLineDto ────────────────────────────────────────────────────────

export interface PurchaseOrderLineDto {
  id: string;
  uid: string;
  purchaseOrderId: string;
  lineNo: number;
  productId: string;
  productCode: string;
  productName: string;
  unitId: string;
  unitName: string;
  orderedQty: string;
  orderedQtyInBase: string;
  receivedQtyInBase: string;
  /** Derived: orderedQtyInBase − receivedQtyInBase. */
  outstandingQtyInBase: string;
  fullyReceived: boolean;
  unitCostAmount: string;
  lineTotalAmount: string;
  currency: string;
}

// ── PurchaseOrderDto ────────────────────────────────────────────────────────────

/**
 * Approval gate status for a PO (PoApprovalStatus enum on the backend).
 * The backend PurchaseOrderDto emits this field once the PO has been through the approval gate
 * (submitted/approved/rejected); it is `null`/absent when the PO never required approval
 * (gate disabled or below threshold — the backend's NOT_REQUIRED state collapses to null on the
 * wire rather than being serialised as a string).
 */
export type PoApprovalStatus = 'PENDING' | 'APPROVED' | 'REJECTED';

export interface PurchaseOrderDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  /** Null until placed (e.g. PO-0001). */
  orderNumber: string | null;
  status: PurchaseOrderStatus;
  supplierId: string;
  supplierCode: string;
  supplierName: string;
  currency: string;
  orderTotalAmount: string;
  expectedDate: string | null;
  notes: string | null;
  orderedAt: string | null;
  voidedAt: string | null;
  voidReason: string | null;
  closedAt: string | null;
  createdAt: string | null;
  /** Lines included on the single-PO get endpoint; null/absent on the list endpoint. */
  lines: PurchaseOrderLineDto[] | null;
  /**
   * Approval gate status, reconciled from the approval engine on every fetch. `null`/absent when
   * the PO has no approval status (gate disabled or below threshold).
   */
  approvalStatus?: PoApprovalStatus | null;
  /**
   * How this order came to exist (V96). `MANUAL` = a buyer raised it. `DIRECT_RECEIPT` = it was
   * synthesised to anchor a goods receipt with no prior LPO, so it is a book-keeping artefact:
   * already fully received, nothing to action, and hidden from the default list unless the caller
   * passes `includeDirectReceipts`. Absent on responses that predate V96 — treat as `MANUAL`.
   */
  origin?: PurchaseOrderOrigin | null;
}

/** `purchase_orders.origin` (V96, K3). */
export type PurchaseOrderOrigin = 'MANUAL' | 'DIRECT_RECEIPT';

// ── GoodsReceiptLineDto ─────────────────────────────────────────────────────────

export interface GoodsReceiptLineDto {
  id: string;
  uid: string;
  goodsReceiptId: string;
  purchaseOrderLineId: string;
  lineNo: number;
  productId: string;
  productCode: string;
  productName: string;
  unitId: string;
  unitName: string;
  receivedQty: string;
  qtyInBase: string;
  unitCostAmount: string;
  lineCostAmount: string;
  currency: string;
  /** Batch/lot tracking — null when not captured. */
  lotNumber: string | null;
  manufactureDate: string | null;   // 'YYYY-MM-DD'
  expiryDate: string | null;        // 'YYYY-MM-DD'
  serialNumbers: string[];          // [] when none
  /**
   * Base quantity already returned to the supplier on confirmed returns (PUR-02). A BigDecimal, so it
   * arrives as a JSON number despite the string typing — always go through Number(). Absent on
   * older servers.
   */
  returnedQtyInBase?: string;
}

// ── GoodsReceiptDto ─────────────────────────────────────────────────────────────

export interface GoodsReceiptDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  purchaseOrderId: string;
  purchaseOrderUid: string | null;
  receiptNumber: string;
  status: GoodsReceiptStatus;
  supplierId: string;
  /** Supplier name snapshot from the backing PO; null when it cannot be resolved. */
  supplierName: string | null;
  receivedAt: string | null;
  voidedAt: string | null;
  voidReason: string | null;
  notes: string | null;
  /** Document currency (ISO 4217) from the backing PO; null when it cannot be resolved. */
  currency: string | null;
  /**
   * Σ line cost over this receipt's lines, computed by the backend (the client must never re-derive
   * it). Typed `string` to match the sibling money fields above, but a BigDecimal actually arrives
   * as a JSON *number* — bind it through a pipe, never call string methods on it.
   */
  receiptTotalAmount: string | null;
  createdAt: string | null;
  lines: GoodsReceiptLineDto[] | null;
}

/** What a supplier delivered last time, to start the next receipt from (ADR-0093). */
export interface LastReceiptDto {
  receiptNumber: string;
  receivedAt: string | null;
  currency: string | null;
  /** Items on it that have since been switched off. */
  leftOut: number;
  lines: {
    productUid: string;
    productCode: string;
    productName: string;
    unitUid: string;
    unitName: string;
    qty: number | string;
    unitCostAmount: number | string;
  }[];
}

// ── Request types ───────────────────────────────────────────────────────────────

export interface AddPurchaseOrderLineRequest {
  productUid: string;
  unitUid: string;
  orderedQty: string;
  unitCostAmount: string;
  note?: string;
}

export interface CreatePurchaseOrderRequest {
  companyUid: string;
  supplierUid: string;
  currency: string;
  notes?: string;
  expectedDate?: string;
  lines?: AddPurchaseOrderLineRequest[];
}

export interface UpdatePurchaseOrderRequest {
  /** New supplier (DRAFT only); the server re-derives the supplier's name, code and payment terms. */
  supplierUid?: string;
  notes?: string;
  expectedDate?: string;
}

export interface VoidPurchaseOrderRequest {
  reason: string;
}

export interface GoodsReceiptLineRequest {
  purchaseOrderLineUid: string;
  receivedQty: string;
  /** Batch/lot tracking — omit when not provided. */
  lotNumber?: string;
  manufactureDate?: string;   // ISO date 'YYYY-MM-DD'
  expiryDate?: string;        // ISO date 'YYYY-MM-DD'
  serialNumbers?: string[];
}

export interface CreateGoodsReceiptRequest {
  purchaseOrderUid: string;
  notes?: string;
  lines: GoodsReceiptLineRequest[];
}

export interface VoidGoodsReceiptRequest {
  reason: string;
}

// ── Direct goods receipt (no prior LPO) — K3 ────────────────────────────────

/**
 * One line of a direct goods receipt. Unlike {@link GoodsReceiptLineRequest} it names the product
 * itself — there is no purchase-order line to point at. `unitCostAmount` is per `unitUid` (i.e. per
 * carton when the delivery is in cartons); zero is accepted only with a `note`.
 */
export interface DirectGoodsReceiptLineRequest {
  productUid: string;
  unitUid: string;
  receivedQty: string;
  unitCostAmount: string;
  note?: string;
  lotNumber?: string;
  manufactureDate?: string;
  expiryDate?: string;
  serialNumbers?: string[];
}

/**
 * Receive stock that arrived without a purchase order. The backend auto-raises the backing order
 * (stamped `DIRECT_RECEIPT`), receives it in full and raises a ratification request for a manager
 * — the storekeeper never sees a purchase order.
 */
export interface DirectGoodsReceiptRequest {
  companyUid: string;
  supplierUid: string;
  currency?: string;
  notes?: string;
  lines: DirectGoodsReceiptLineRequest[];
}

// ── Purchase Return enums / DTOs / requests ─────────────────────────────────

export type PurchaseReturnStatus = 'DRAFT' | 'CONFIRMED';

export interface PurchaseReturnLineDto {
  id: string;
  uid: string;
  lineNo: number;
  goodsReceiptLineId: string;
  goodsReceiptLineUid: string;
  productId: string;
  productCode: string;
  productName: string;
  unitId: string;
  unitName: string;
  returnedQty: string;
  returnedQtyInBase: string;
  unitCostAmount: string;
  lineValueAmount: string;
  currency: string;
}

export interface PurchaseReturnDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  returnNumber: string;
  status: PurchaseReturnStatus;
  goodsReceiptId: string;
  goodsReceiptUid: string;
  supplierId: string;
  supplierCode: string;
  supplierName: string;
  reason: string;
  netAmount: string;
  vatAmount: string;
  grossAmount: string;
  currency: string;
  debitNoteUid: string | null;
  glEntryUid: string | null;
  confirmedAt: string | null;
  createdAt: string | null;
  lines: PurchaseReturnLineDto[] | null;
}

export interface CreatePurchaseReturnLineRequest {
  goodsReceiptLineUid: string;
  returnedQty: string;
}

export interface CreatePurchaseReturnRequest {
  companyUid: string;
  goodsReceiptUid: string;
  reason: string;
  lines: CreatePurchaseReturnLineRequest[];
}

// ── Landed Cost enums / DTOs / requests ──────────────────────────────────────

export type LandedCostStatus = 'DRAFT' | 'CONFIRMED';
export type LandedCostBasis = 'BY_VALUE' | 'BY_QUANTITY';
export type LandedCostChargeType = 'FREIGHT' | 'DUTY' | 'CLEARING' | 'INSURANCE' | 'OTHER';

export interface LandedCostChargeDto {
  id: string;
  uid: string;
  lineNo: number;
  chargeType: LandedCostChargeType;
  amount: string;
  billed: boolean;
  supplierBillUid: string | null;
  currency: string;
}

export interface LandedCostDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  landedCostNumber: string;
  status: LandedCostStatus;
  basis: LandedCostBasis;
  totalChargeAmount: string;
  currency: string;
  glEntryUid: string | null;
  notes: string | null;
  confirmedAt: string | null;
  createdAt: string | null;
  receiptUids: string[];
  charges: LandedCostChargeDto[];
}

export interface CreateLandedCostChargeRequest {
  chargeType: LandedCostChargeType;
  amount: string;
}

export interface CreateLandedCostRequest {
  companyUid: string;
  basis: LandedCostBasis;
  notes?: string;
  receiptUids: string[];
  charges: CreateLandedCostChargeRequest[];
}

// ── Purchase Settings DTOs / requests ────────────────────────────────────────

export interface PurchaseSettingsDto {
  id: string;
  uid: string;
  companyId: string;
  poApprovalEnabled: boolean;
  poApprovalThresholdAmount: string;
  currency: string;
  /**
   * Goods-receipt over-receipt tolerance percent. BigDecimal on the backend — arrives as a
   * JSON number (not stringified; only Long ids are). Null = strict receiving (no over-receipt).
   */
  receiptTolerancePct: number | null;
  /**
   * How costs entered on goods receipts are read by the PRINTED goods-received note (V105).
   * Never affects posting — a receipt posts no VAT, and stock is valued at the entered cost either
   * way. Never null: EXCLUSIVE is the default and the behaviour every receipt had before V105.
   */
  purchaseVatTreatment: PurchaseVatTreatment;
}

/** See the backend enum of the same name (ADR-0063). */
export type PurchaseVatTreatment = 'EXCLUSIVE' | 'INCLUSIVE' | 'NONE';

export interface UpdatePurchaseSettingsRequest {
  companyUid: string;
  poApprovalEnabled: boolean;
  poApprovalThresholdAmount: string;
  currency: string;
  /** Null clears the tolerance (strict receiving) — not "leave unchanged". */
  receiptTolerancePct: number | null;
  /** Omitted or null leaves it unchanged; an unknown value is refused by the backend. */
  purchaseVatTreatment: PurchaseVatTreatment;
}
