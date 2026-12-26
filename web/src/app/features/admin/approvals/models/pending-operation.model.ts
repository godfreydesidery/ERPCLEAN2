import { ApprovalRequestStatus } from './approvals.model';

/** What can wait for a second person before it is posted (ADR-0084 B-1). */
export type PendingOperationType = 'SUPPLIER_PAYMENT' | 'PAYMENT_RUN' | 'MANUAL_JOURNAL';
/** PENDING covers both "waiting for approval" and "approved, not posted yet". */
export type PendingOperationStatus = 'PENDING' | 'POSTED' | 'REJECTED' | 'CANCELLED';

export interface PendingOperationDto {
  uid: string;
  documentType: PendingOperationType;
  summary: string;
  amount: number | string;
  currency: string;
  status: PendingOperationStatus;
  approvalStatus: ApprovalRequestStatus | null;
  approvalRequestUid: string | null;
  createdByName: string | null;
  createdAt: string;
  /** The payment or journal it became. */
  postedUid: string | null;
  postedByName: string | null;
  postedAt: string | null;
  /** The body of the normal endpoint, as it will be posted. */
  payload: Record<string, unknown> | null;
}

/** The permission of the normal endpoint, which every call on a waiting entry needs too. */
export const PENDING_OPERATION_PERMISSION: Readonly<Record<PendingOperationType, string>> = {
  SUPPLIER_PAYMENT: 'AP.PAYMENT.RUN',
  PAYMENT_RUN: 'AP.PAYMENT.RUN',
  MANUAL_JOURNAL: 'GL.POST',
};

/** One phrase for where an entry stands, and the colour of its tag. */
export function pendingOperationStatus(op: Pick<PendingOperationDto, 'status' | 'approvalStatus'>): {
  label: string;
  tone: 'ok' | 'warn' | 'danger' | 'neutral' | 'info';
} {
  switch (op.status) {
    case 'POSTED':
      return { label: 'Posted', tone: 'ok' };
    case 'REJECTED':
      return { label: 'Rejected', tone: 'danger' };
    case 'CANCELLED':
      return { label: 'Cancelled', tone: 'neutral' };
    case 'PENDING':
      return op.approvalStatus === 'APPROVED'
        ? { label: 'Approved, ready to post', tone: 'info' }
        : { label: 'Waiting for approval', tone: 'warn' };
  }
}
