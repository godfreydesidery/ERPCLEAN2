import { DeliveryStatus, MasterStatus } from './restaurant.model';

/**
 * Sold out, service charge, riders, bookings and deliveries (ADR-0085 parts A and C).
 * Money and quantities are JSON numbers; ids are strings.
 */

// ── Settings (A-2) ────────────────────────────────────────────────────────────

/** A field left out or null keeps its saved value; an empty product uid clears that product. */
export interface SaveRestaurantSettingsRequest {
  serviceChargePercent: number;
  serviceChargeDineIn: boolean;
  serviceChargeTakeaway: boolean;
  serviceChargeProductUid: string | null;
  deliveryFeeAmount: number;
  deliveryFeeProductUid: string | null;
  /** Minutes after sending when a paid order leaves the kitchen screen; null = the usual 120, sent as 0. */
  kitchenPaidClearMinutes?: number | null;
}

export interface RestaurantSettingsDto extends SaveRestaurantSettingsRequest {
  serviceChargeProductName: string | null;
  deliveryFeeProductName: string | null;
}

// ── Sold out (A-1) ────────────────────────────────────────────────────────────

export interface SoldOutDto {
  uid: string;
  productUid: string;
  productId: string;
  productName: string;
  /** 0 = sold out; N = only N left, counted from when it was set. */
  limitQty: number;
  remaining: number;
  markedByName: string | null;
  markedAt: string;
}

export interface MarkSoldOutRequest {
  branchUid?: string | null;
  productUid: string;
  limitQty: number;
}

// ── Riders (C-3) ──────────────────────────────────────────────────────────────

export interface RiderDto {
  uid: string;
  name: string;
  phone: string | null;
  status: MasterStatus;
}

export interface SaveRiderRequest {
  /** Read only when adding. */
  branchUid?: string | null;
  name: string;
  phone: string | null;
  status?: MasterStatus;
}

export interface RiderOwingDto {
  riderUid: string;
  riderName: string;
  orders: number;
  amount: number;
}

// ── Deliveries (C-4) ──────────────────────────────────────────────────────────

export interface DeliveryFilter {
  branchUid?: string;
  status: DeliveryStatus | '';
  riderUid: string;
  /** Both blank = every unpaid delivery and today's. */
  from: string;
  to: string;
}

export const DELIVERY_STATUS_LABELS: Readonly<Record<DeliveryStatus, string>> = {
  PREPARING: 'Being prepared',
  OUT: 'On the way',
  DELIVERED: 'Delivered',
  RETURNED: 'Came back',
};

// ── Bookings (C-1, C-2) ───────────────────────────────────────────────────────

export type ReservationStatus = 'BOOKED' | 'SEATED' | 'CANCELLED' | 'NO_SHOW';
export type DepositEntryType = 'TAKEN' | 'USED' | 'REFUNDED' | 'KEPT';

export const RESERVATION_STATUS_LABELS: Readonly<Record<ReservationStatus, string>> = {
  BOOKED: 'Booked',
  SEATED: 'Seated',
  CANCELLED: 'Cancelled',
  NO_SHOW: 'Did not come',
};

export const DEPOSIT_LABELS: Readonly<Record<DepositEntryType, string>> = {
  TAKEN: 'Taken',
  USED: 'Used on the bill',
  REFUNDED: 'Given back',
  KEPT: 'Kept',
};

export interface DepositDto {
  uid: string;
  entryType: DepositEntryType;
  tenderType: string | null;
  amount: number;
  /** A used deposit whose sale was voided: the money is held again. */
  returned?: boolean;
  createdAt?: string | null;
}

export interface ReservationDto {
  uid: string;
  number: string;
  guestName: string;
  guestPhone: string | null;
  partySize: number;
  reservedFrom: string;
  reservedUntil: string;
  tables: { uid: string; name: string }[];
  note: string | null;
  status: ReservationStatus;
  orderUid: string | null;
  depositHeld: number;
  currency: string | null;
  deposits: DepositDto[];
}

export interface SaveReservationRequest {
  branchUid: string | null;
  guestName: string;
  guestPhone: string | null;
  partySize: number;
  /** ISO-8601 instants. */
  reservedFrom: string;
  reservedUntil: string;
  tableUids: string[];
  note: string | null;
}

export interface ReservationFilter {
  branchUid?: string;
  from: string;
  to: string;
  status?: ReservationStatus | '';
}
