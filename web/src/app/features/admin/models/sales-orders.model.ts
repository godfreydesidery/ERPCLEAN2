import type { BatchPick, LineBatchDto } from '../stock/batches/stock-batch.model';
import type { SoldSerialDto } from './sales.model';

/**
 * Sales Orders / Order-to-Cash models — mirrors backend DTOs exactly.
 * All Long id fields are typed `string` (wire contract: Jackson stringifies Longs).
 * BigDecimal amounts arrive as strings on the wire.
 * Timestamps (Instant / LocalDate) arrive as ISO strings.
 */

// ── Enums ────────────────────────────────────────────────────────────────────────

export type QuotationStatus =
  | 'DRAFT'
  | 'SENT'
  | 'ACCEPTED'
  | 'REJECTED'
  | 'EXPIRED';

export type SalesOrderStatus =
  | 'DRAFT'
  | 'CONFIRMED'
  | 'PARTIALLY_FULFILLED'
  | 'FULFILLED'
  | 'PARTIALLY_INVOICED'
  | 'INVOICED'
  | 'CLOSED'
  | 'CANCELLED';

/**
 * Sales-order approval-gate status (approval engine, submit-for-approval flow).
 * `null`/absent when the order was never submitted for approval. Confirming an order whose
 * approval is PENDING or REJECTED is rejected by the backend with a friendly error.
 */
export type SalesOrderApprovalStatus =
  | 'PENDING'
  | 'APPROVED'
  | 'REJECTED'
  | 'RECALLED'
  | 'CANCELLED';

export type DeliveryStatus =
  | 'DRAFT'
  | 'CONFIRMED'
  | 'CANCELLED';

// ── QuotationLineDto ─────────────────────────────────────────────────────────────

export interface QuotationLineDto {
  id: string;
  uid: string;
  lineNo: number;
  productId: string;
  productCode: string;
  productName: string;
  unitId: string;
  unitName: string;
  quantity: string;
  qtyInBase: string;
  listPriceAmount: string | null;
  unitPriceAmount: string;
  lineDiscountAmount: string | null;
  lineDiscountPercent: string | null;
  vatStatus: string | null;
  vatRate: string | null;
  netAmount: string;
  vatAmount: string;
  grossAmount: string;
  /**
   * ADR-0056: snapshot of whether unitPriceAmount was sourced from a VAT-inclusive price list —
   * true = unitPriceAmount is a gross (customer-facing) amount, false = net/exclusive.
   */
  priceInclusive: boolean;
  currency: string;
}

// ── QuotationDto ──────────────────────────────────────────────────────────────────

export interface QuotationDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  quoteNumber: string | null;
  status: QuotationStatus;
  customerId: string;
  /**
   * K5: denormalised on the backend DTO so the proforma renderer (and this screen) can address the
   * quotation to someone without reaching into the parties module. Null when the customer row can
   * no longer be resolved — the quote still prints, just without the customer line.
   */
  customerName: string | null;
  agentId: string | null;
  currency: string;
  quoteDate: string;
  validUntil: string;
  docDiscountAmount: string | null;
  docDiscountPercent: string | null;
  netTotalAmount: string;
  vatTotalAmount: string;
  grossTotalAmount: string;
  notes: string | null;
  sentAt: string | null;
  acceptedAt: string | null;
  rejectedAt: string | null;
  expiredAt: string | null;
  convertedOrderUid: string | null;
  lines: QuotationLineDto[];
}

// ── SalesOrderLineDto ─────────────────────────────────────────────────────────────

export interface SalesOrderLineDto {
  /** ADR-0078: a delivery of this line must name an IMEI / serial number for each unit. */
  serialTracked?: boolean;
  id: string;
  uid: string;
  lineNo: number;
  productId: string;
  productCode: string;
  productName: string;
  unitId: string;
  unitName: string;
  qtyOrdered: string;
  qtyOrderedBase: string;
  qtyFulfilledBase: string;
  qtyInvoicedBase: string;
  qtyReservedBase: string;
  openQtyBase: string;
  listPriceAmount: string | null;
  unitPriceAmount: string;
  priceOverridden: boolean;
  lineDiscountAmount: string | null;
  lineDiscountPercent: string | null;
  vatStatus: string | null;
  vatRate: string | null;
  netAmount: string;
  vatAmount: string;
  grossAmount: string;
  /**
   * ADR-0056: snapshot of whether unitPriceAmount was sourced from a VAT-inclusive price list —
   * true = unitPriceAmount is a gross (customer-facing) amount, false = net/exclusive.
   */
  priceInclusive: boolean;
  currency: string;
}

// ── SalesOrderDto ──────────────────────────────────────────────────────────────────

export interface SalesOrderDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  /** Display name for the branch — never render branchId to users. */
  branchName: string | null;
  /** Branch short code, shown as a muted secondary alongside the name. */
  branchCode: string | null;
  orderNumber: string | null;
  status: SalesOrderStatus;
  customerId: string;
  /** Display name for the customer — never render customerId to users. */
  customerName: string | null;
  /** Customer's short code, shown as a muted secondary alongside the name. */
  customerCode: string | null;
  agentId: string | null;
  /** Display name for the sales agent — never render agentId to users. */
  agentName: string | null;
  currency: string;
  orderDate: string;
  sourceQuotationUid: string | null;
  docDiscountAmount: string | null;
  docDiscountPercent: string | null;
  netTotalAmount: string;
  vatTotalAmount: string;
  grossTotalAmount: string;
  confirmedAt: string | null;
  cancelledAt: string | null;
  cancelReason: string | null;
  notes: string | null;
  lines: SalesOrderLineDto[];
  /**
   * Approval gate status, reconciled from the approval engine on every fetch. `null`/absent
   * when the order was never submitted for approval.
   */
  approvalStatus?: SalesOrderApprovalStatus | null;
  /** Whether the company uses order approval. Null on list rows. */
  approvalEnabled?: boolean | null;
}

// ── DeliveryLineDto ───────────────────────────────────────────────────────────────

export interface DeliveryLineDto {
  id: string;
  uid: string;
  lineNo: number;
  salesOrderLineId: string;
  salesOrderLineUid: string;
  productId: string;
  productCode: string;
  productName: string;
  unitId: string;
  unitName: string;
  qtyDelivered: string;
  qtyDeliveredBase: string;
  qtyInvoicedBase: string;
  returnedQtyBase: string;
  issueValueAmount: string | null;
  currency: string;
  /**
   * Base units in ONE `unitName` (1 for a base-unit line), from the sales-order line. `qtyDelivered`
   * is in `unitName`; every `*Base` quantity is in base units — divide by this to show it in
   * `unitName` (SAL-01). Null only when the order line could not be resolved.
   */
  factorToBase?: string | number | null;
  /** ADR-0078: the units delivered; empty for a product not tracked by IMEI / serial number. */
  serials?: SoldSerialDto[];
  /** ADR-0083: the batches delivered. */
  batches?: LineBatchDto[];
}

// ── DeliveryDto ────────────────────────────────────────────────────────────────────

export interface DeliveryDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  deliveryNumber: string | null;
  salesOrderId: string;
  salesOrderUid: string;
  status: DeliveryStatus;
  customerId: string;
  deliveryDate: string;
  confirmedAt: string | null;
  notes: string | null;
  lines: DeliveryLineDto[];
  /** Additive: the invoice raised from this delivery. Only on the single delivery, not on lists. */
  invoiceUid?: string | null;
  invoiceNumber?: string | null;
}

// ── Request DTOs ───────────────────────────────────────────────────────────────────

export interface CreateQuotationRequest {
  companyUid: string;
  customerUid: string;
  agentUid?: string;
  currency: string;
  quoteDate: string;
  validUntil: string;
  docDiscountAmount?: string;
  docDiscountPercent?: string;
  notes?: string;
}

export interface AddQuotationLineRequest {
  productUid: string;
  unitUid: string;
  quantity: string;
  unitPriceOverride?: string;
  lineDiscountAmount?: string;
  lineDiscountPercent?: string;
}

export interface CreateSalesOrderRequest {
  companyUid: string;
  customerUid: string;
  agentUid?: string;
  currency: string;
  orderDate: string;
  docDiscountAmount?: string;
  docDiscountPercent?: string;
  notes?: string;
}

export interface AddSalesOrderLineRequest {
  productUid: string;
  unitUid: string;
  quantity: string;
  unitPriceOverride?: string;
  lineDiscountAmount?: string;
  lineDiscountPercent?: string;
}

export interface CancelSalesOrderRequest {
  reason?: string;
}

export interface SetSalesOrderAgentRequest {
  agentUid: string;
}

export interface CreateDeliveryRequest {
  salesOrderUid: string;
  deliveryDate: string;
  notes?: string;
  lines: Array<{
    salesOrderLineUid: string;
    /** In the sales-order line's OWN unit (e.g. 1 Crate), not base units (SAL-01). */
    qtyDelivered: string;
    /** ADR-0078: one IMEI / serial number per base unit, for a tracked product only. */
    serialNumbers?: string[];
    /** ADR-0083: in base units; omitted = the server chooses. */
    batches?: BatchPick[];
    expiredAuthorisedByUid?: string;
  }>;
}

// ── Sales Returns (RMA) ────────────────────────────────────────────────────────

export type SalesReturnStatus = 'DRAFT' | 'CONFIRMED';

export interface SalesReturnLineDto {
  id: string;
  uid: string;
  salesReturnId: string;
  deliveryLineId: string;
  deliveryLineUid: string;
  lineNo: number;
  productId: string;
  productCode: string;
  productName: string;
  unitId: string;
  unitName: string;
  /** Wire: number | string — coerce with +v */
  qtyReturned: number | string;
  /** Wire: number | string — coerce with +v */
  qtyReturnedBase: number | string;
  /** Wire: number | string — coerce with +v */
  unitPriceAmount: number | string | null;
  /** Wire: number | string — coerce with +v */
  lineDiscountAmount: number | string | null;
  /** Wire: number | string — coerce with +v */
  lineDiscountPercent: number | string | null;
  vatStatus: string | null;
  /** Wire: number | string — coerce with +v */
  vatRate: number | string | null;
  /** Wire: number | string — coerce with +v */
  netAmount: number | string;
  /** Wire: number | string — coerce with +v */
  vatAmount: number | string;
  /** Wire: number | string — coerce with +v */
  grossAmount: number | string;
  currency: string;
}

export interface SalesReturnDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  returnNumber: string | null;
  status: SalesReturnStatus;
  deliveryId: string;
  deliveryUid: string;
  salesOrderUid: string;
  customerId: string;
  returnDate: string;
  creditNoteUid: string | null;
  cogsReversalGlEntryUid: string | null;
  reason: string | null;
  /** Wire: number | string — coerce with +v */
  netAmount: number | string;
  /** Wire: number | string — coerce with +v */
  vatAmount: number | string;
  /** Wire: number | string — coerce with +v */
  grossAmount: number | string;
  currency: string;
  lines: SalesReturnLineDto[];
}

export interface CreateSalesReturnRequest {
  deliveryUid: string;
  returnDate: string;
  reason?: string;
  lines: Array<{
    deliveryLineUid: string;
    qtyReturned: string;
    /** ADR-0078: which units came back, when the line was delivered with numbers. */
    serialNumbers?: string[];
  }>;
}
