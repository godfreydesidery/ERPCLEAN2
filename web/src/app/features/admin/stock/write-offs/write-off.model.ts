export type WriteOffReason = 'EXPIRY' | 'DAMAGE' | 'RECALL' | 'SHRINKAGE' | 'OTHER';
export type WriteOffStatus = 'DRAFT' | 'SUBMITTED' | 'POSTED' | 'REJECTED' | 'CANCELLED';
export type ClaimStatus = 'NONE' | 'OPEN' | 'ACCEPTED' | 'REFUSED';

export const WRITE_OFF_REASONS: readonly { value: WriteOffReason; label: string }[] = [
  { value: 'EXPIRY', label: 'Expired' },
  { value: 'DAMAGE', label: 'Damaged' },
  { value: 'RECALL', label: 'Recalled' },
  { value: 'SHRINKAGE', label: 'Missing stock' },
  { value: 'OTHER', label: 'Other' },
];

export function reasonLabel(reason: WriteOffReason): string {
  return WRITE_OFF_REASONS.find((r) => r.value === reason)?.label ?? reason;
}

export interface WriteOffLineDto {
  uid: string;
  productUid: string;
  productCode: string;
  productName: string;
  unitName: string;
  batchUid: string | null;
  lotNumber: string | null;
  expiryDate: string | null;
  quantity: number;
  unitCost: number | null;
  value: number | null;
}

export interface WriteOffDto {
  uid: string;
  number: string;
  status: WriteOffStatus;
  reason: WriteOffReason;
  note: string | null;
  branchName: string;
  locationUid: string;
  locationName: string;
  createdAt: string;
  createdByName: string | null;
  submittedByName: string | null;
  submittedByMe: boolean;
  decidedByName: string | null;
  decidedAt: string | null;
  decisionNote: string | null;
  claimSupplierUid: string | null;
  claimSupplierName: string | null;
  claimStatus: ClaimStatus | null;
  claimReference: string | null;
  totalValue: number | null;
  lines: WriteOffLineDto[];
}

export interface WriteOffRequest {
  locationUid: string;
  reason: WriteOffReason;
  note: string | null;
  lines: { productUid: string; batchUid: string | null; quantity: string }[];
}

export interface WriteOffClaimRequest {
  supplierUid: string | null;
  status: ClaimStatus;
  reference: string | null;
}

export interface WriteOffSummaryRow {
  reason: WriteOffReason;
  documents: number;
  quantity: number;
  value: number | null;
}

export interface WriteOffFilter {
  status: WriteOffStatus | '';
  reason: WriteOffReason | '';
  from: string;
  to: string;
}
