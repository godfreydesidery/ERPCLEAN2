/**
 * Restaurant orders and setup (ADR-0065). Ids are strings on the wire (Long → JSON string);
 * money amounts are numbers (BigDecimal → JSON number).
 */

export type MasterStatus = 'ACTIVE' | 'INACTIVE' | 'ARCHIVED';
export type RestaurantTableState = 'FREE' | 'OCCUPIED' | 'BILLED';
export type RestaurantOrderType = 'DINE_IN' | 'TAKEAWAY' | 'DELIVERY';
export type RestaurantOrderStatus = 'OPEN' | 'BILLED' | 'PAID' | 'CANCELLED';
export type RestaurantOrderLineStatus = 'PENDING' | 'SENT' | 'VOIDED';
export type PrepSlipKind = 'FIRE' | 'VOID';
/** Was a voided item already made? MADE charges its ingredients to food waste (ADR-0085 B-2). */
export type VoidOutcome = 'MADE' | 'NOT_MADE';
export type DeliveryStatus = 'PREPARING' | 'OUT' | 'DELIVERED' | 'RETURNED';

export interface RestaurantTableDto {
  id: string;
  uid: string;
  branchId: string;
  name: string;
  seats: number;
  area: string | null;
  sortOrder: number;
  status: MasterStatus;
  state: RestaurantTableState;
  liveOrderCount: number;
  /** Items the kitchen has marked ready (ADR-0066 D-6). */
  readyItemCount: number;
  /** A booking that starts within the hour, or is running and not seated (ADR-0085 C-1). */
  nextReservation?: { uid: string; guestName: string; partySize: number; reservedFrom: string } | null;
}

export interface CreateRestaurantTableRequest {
  branchUid?: string | null;
  name: string;
  seats?: number | null;
  area?: string | null;
  sortOrder?: number | null;
}

export interface UpdateRestaurantTableRequest {
  name: string;
  seats?: number | null;
  area?: string | null;
  sortOrder?: number | null;
  status?: MasterStatus | null;
}

export interface PrepStationDto {
  id: string;
  uid: string;
  branchId: string;
  name: string;
  printerHost: string | null;
  printerPort: number;
  defaultStation: boolean;
  status: MasterStatus;
}

export interface CreatePrepStationRequest {
  branchUid?: string | null;
  name: string;
  printerHost?: string | null;
  printerPort?: number | null;
  defaultStation: boolean;
}

export interface UpdatePrepStationRequest {
  name: string;
  printerHost?: string | null;
  printerPort?: number | null;
  defaultStation: boolean;
  status?: MasterStatus | null;
}

export interface PrepStationCategoryDto {
  uid: string;
  category: string;
  prepStationUid: string | null;
  prepStationName: string | null;
}

export interface CategoryRoute {
  category: string;
  prepStationUid: string;
}

export interface ReplaceCategoryRoutesRequest {
  branchUid?: string | null;
  routes: CategoryRoute[];
}

export interface RestaurantOrderLineDto {
  id: string;
  uid: string;
  lineNo: number;
  productId: string;
  productUid: string | null;
  productCode: string | null;
  productName: string;
  unitId: string;
  unitName: string | null;
  quantity: number;
  note: string | null;
  status: RestaurantOrderLineStatus;
  fireRound: number | null;
  prepStationUid: string | null;
  prepStationName: string | null;
  sentAt: string | null;
  voidedAt: string | null;
  voidReason: string | null;
  /** Set on a priced add-on: the item it was chosen on (ADR-0066 D-4). */
  parentLineUid: string | null;
  course: number;
  held: boolean;
  readyAt: string | null;
}

/** Where a delivery order goes and who carries it (ADR-0085 C-4). */
export interface OrderDeliveryDto {
  phone: string;
  address: string;
  feeAmount: number;
  riderUid: string | null;
  riderName: string | null;
  status: DeliveryStatus;
  sentOutAt: string | null;
  deliveredAt: string | null;
  returnedAt: string | null;
  returnReason: string | null;
}

export interface RestaurantOrderDto {
  id: string;
  uid: string;
  branchId: string;
  orderNumber: string;
  orderType: RestaurantOrderType;
  status: RestaurantOrderStatus;
  tableUid: string | null;
  tableName: string | null;
  guestCount: number | null;
  customerId: string | null;
  openedBy: string;
  openedByName: string;
  /** The waiter holding the order now (ADR-0067); absent from a server before 1.7.2. */
  waiterUid?: string | null;
  waiterName?: string | null;
  waiterSince?: string | null;
  /** Who is at the table, as typed (a person or a company); absent from a server before V112. */
  customerName?: string | null;
  openedAt: string;
  billedAt: string | null;
  billedTotalAmount: number | null;
  billPrintCount: number;
  paidAt: string | null;
  salesInvoiceUid: string | null;
  cancelledAt: string | null;
  cancelReason: string | null;
  notes: string | null;
  pendingLineCount: number;
  lines: RestaurantOrderLineDto[];
  // ADR-0085; absent from an older server.
  serviceChargePercent?: number | null;
  serviceChargeAmount?: number | null;
  serviceChargeRemoved?: boolean;
  deliveryFeeAmount?: number | null;
  /** Booking deposit that can still be used on this bill. */
  depositAvailable?: number | null;
  amountDue?: number | null;
  delivery?: OrderDeliveryDto | null;
}

export interface PrepSlipLine {
  productName: string;
  unitName: string | null;
  quantity: number;
  note: string | null;
  voidReason: string | null;
}

export interface PrepSlipDto {
  kind: PrepSlipKind;
  stationUid: string;
  stationName: string;
  printerHost: string | null;
  printerPort: number;
  orderNumber: string;
  orderType: RestaurantOrderType;
  tableName: string | null;
  guestCount: number | null;
  round: number;
  reprint: boolean;
  byName: string;
  at: string;
  lines: PrepSlipLine[];
}

export interface RestaurantVoidResultDto {
  order: RestaurantOrderDto;
  slips: PrepSlipDto[];
}

export interface CancelRestaurantOrderRequest {
  reason?: string | null;
  /** The manager who approved it, when the user may not void. */
  authorisedByUid?: string | null;
  outcome?: VoidOutcome | null;
}

export interface VoidRestaurantOrderLineRequest {
  reason: string;
  authorisedByUid?: string | null;
  outcome?: VoidOutcome | null;
}

export interface ServiceChargeChangeRequest {
  reason?: string | null;
  authorisedByUid?: string | null;
}

/** "Table T1", "Takeaway" or "Delivery". */
export function orderPlace(o: { orderType: RestaurantOrderType; tableName: string | null }): string {
  switch (o.orderType) {
    case 'TAKEAWAY':
      return 'Takeaway';
    case 'DELIVERY':
      return 'Delivery';
    default:
      return `Table ${o.tableName ?? ''}`.trim();
  }
}

// ── Phase 3 (ADR-0066) ────────────────────────────────────────────────────────

export interface ProductRef {
  uid: string;
  name: string;
}

export interface ModifierOptionDto {
  uid: string;
  label: string;
  productId: string | null;
  productUid: string | null;
  productName: string | null;
  sortOrder: number;
  status: MasterStatus;
}

export interface ModifierGroupDto {
  uid: string;
  name: string;
  minSelect: number;
  /** null = no upper limit. */
  maxSelect: number | null;
  sortOrder: number;
  status: MasterStatus;
  options: ModifierOptionDto[];
  products: ProductRef[];
}

export interface SaveModifierGroupRequest {
  name: string;
  minSelect: number;
  maxSelect: number | null;
  sortOrder?: number | null;
  status?: MasterStatus | null;
  options: { uid?: string | null; label: string; productUid?: string | null; sortOrder?: number | null }[];
  productUids: string[];
}

export interface KitchenAddOn {
  lineUid: string;
  productName: string;
  quantity: number;
  voided: boolean;
}

export interface KitchenItem {
  lineUid: string;
  productName: string;
  quantity: number;
  note: string | null;
  course: number;
  voided: boolean;
  voidReason: string | null;
  addOns: KitchenAddOn[];
}

export interface KitchenTicketDto {
  orderUid: string;
  orderNumber: string;
  orderType: RestaurantOrderType;
  tableName: string | null;
  guestCount: number | null;
  round: number;
  sentAt: string;
  sentByName: string | null;
  items: KitchenItem[];
}
