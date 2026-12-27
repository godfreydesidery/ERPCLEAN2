/** Kitchen batches (ADR-0085 B-4): food made ahead and kept in stock until it is sold or used. */

export type KitchenBatchStatus = 'POSTED' | 'REVERSED';

export interface KitchenBatchLineDto {
  productUid: string;
  productName: string;
  unitName: string;
  plannedQuantity: number;
  quantity: number;
  unitCost: number | null;
  value: number | null;
}

export interface KitchenBatchDto {
  uid: string;
  number: string;
  branchUid: string;
  branchName: string;
  locationUid: string;
  locationName: string;
  productUid: string;
  productName: string;
  unitName: string;
  quantity: number;
  /** Costs are null for a reader who may not see them. */
  unitCost: number | null;
  totalCost: number | null;
  lotNumber: string | null;
  expiryDate: string | null;
  note: string | null;
  status: KitchenBatchStatus;
  createdAt: string;
  createdByName: string | null;
  reversedAt: string | null;
  reversedByName: string | null;
  reverseReason: string | null;
  /** Empty in the list. */
  lines: KitchenBatchLineDto[];
}

export interface KitchenBatchPreviewLineDto {
  productUid: string;
  productName: string;
  unitName: string;
  quantity: number;
  onHand: number;
  /** What is missing; 0 when there is enough. */
  short: number;
}

export interface KitchenBatchPreviewDto {
  productUid: string;
  productName: string;
  unitName: string;
  quantity: number;
  locationUid: string;
  locationName: string;
  lines: KitchenBatchPreviewLineDto[];
}

export interface MakeKitchenBatchRequest {
  branchUid: string | null;
  productUid: string;
  quantity: number;
  /** Sent only when the cook changed what the recipe says. */
  lines?: { productUid: string; quantity: number }[];
  lotNumber?: string;
  expiryDate?: string;
  note?: string;
  idempotencyKey: string;
}
