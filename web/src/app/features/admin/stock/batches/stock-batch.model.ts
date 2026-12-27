/** Batch contract of ADR-0083. Ids are strings on the wire; quantities and money are numbers. */

/** A batch as named on a sale or delivery line. `lotNumber` null = stock with no batch. */
export interface BatchPick {
  lotNumber: string | null;
  quantity: string;
}

/** A batch as the server returns it on a sale or delivery line (base units). */
export interface LineBatchDto {
  lotNumber: string | null;
  expiryDate: string | null;
  quantity: number;
  expired: boolean;
}

export type ExpiredStockAction = 'APPROVE' | 'BLOCK';

export interface BatchChoiceDto {
  uid: string;
  lotNumber: string;
  expiryDate: string | null;
  qty: number;
  expired: boolean;
  nearExpiry: boolean;
}

export interface BatchChoicesDto {
  allowChoice: boolean;
  expiredAction: ExpiredStockAction;
  nearExpiryDays: number;
  /** In the order they would be used. */
  batches: BatchChoiceDto[];
  unbatchedQty: number;
}

export interface AssignBatchRequest {
  productUid: string;
  locationUid: string;
  lotNumber: string;
  manufactureDate: string | null;
  expiryDate: string | null;
  quantity: string;
  note: string | null;
}

export type BatchReportStatus = 'ALL' | 'NEAR' | 'EXPIRED';

export interface BatchReportRow {
  batchUid: string;
  productUid: string;
  productCode: string;
  productName: string;
  branchName: string;
  locationName: string;
  lotNumber: string;
  manufactureDate: string | null;
  expiryDate: string | null;
  daysLeft: number | null;
  qty: number;
  unitName: string;
  unitCost: number | null;
  value: number | null;
  status: 'OK' | 'NEAR' | 'EXPIRED';
}

export interface BatchReportSummary {
  nearQtyCount: number;
  nearValue: number | null;
  expiredCount: number;
  expiredValue: number | null;
}

export interface BatchMovementDto {
  occurredAt: string;
  type: string;
  documentType: string | null;
  documentUid: string | null;
  documentNumber: string | null;
  partyName: string | null;
  partyPhone: string | null;
  branchName: string | null;
  locationName: string | null;
  quantity: number;
}

export interface BatchTraceDto {
  product: string | { code?: string; name?: string };
  lotNumber: string | null;
  expiryDate: string | null;
  onHand: number;
  received: number;
  sold: number;
  movements: BatchMovementDto[];
}
