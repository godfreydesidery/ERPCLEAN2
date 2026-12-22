import { ReportCompanyHeaderDto } from '../../models/report-company-header.model';

/**
 * Order-fulfilment lists — mirror `GET /api/v1/reports/sales-fulfilment/*`. Quantities arrive as
 * JSON numbers (BigDecimal) in each product's base unit; coerce with `+(v ?? 0)` before arithmetic.
 */

// ── Delivered not invoiced (S-02) ───────────────────────────────────────────

export interface DeliveredNotInvoicedRowDto {
  deliveryNumber: string | null;
  deliveryUid: string;
  deliveryDate: string | null;
  orderNumber: string | null;
  orderUid: string | null;
  customerCode: string | null;
  customerName: string | null;
  branchName: string | null;
  productCode: string | null;
  productName: string | null;
  unitLabel: string | null;
  deliveredQty: number;
  invoicedQty: number;
  returnedQty: number;
  uninvoicedQty: number;
  ageDays: number;
}

export interface DeliveredNotInvoicedDto {
  company: ReportCompanyHeaderDto;
  fromDate: string | null;
  toDate: string | null;
  branchName: string | null;
  customerName: string | null;
  rows: DeliveredNotInvoicedRowDto[];
  deliveries: number;
  generatedAt: string;
}

// ── Backorders (PSL-09) ─────────────────────────────────────────────────────

export interface BackorderRowDto {
  orderNumber: string | null;
  orderUid: string;
  orderDate: string | null;
  requestedDate: string | null;
  status: string;
  customerCode: string | null;
  customerName: string | null;
  branchName: string | null;
  productCode: string | null;
  productName: string | null;
  unitLabel: string | null;
  orderedQty: number;
  deliveredQty: number;
  outstandingQty: number;
  /** Stock at the order's branch now; null on a drop-ship line (the supplier ships it). */
  onHandQty: number | null;
  ageDays: number;
}

export interface BackorderReportDto {
  company: ReportCompanyHeaderDto;
  branchName: string | null;
  customerName: string | null;
  rows: BackorderRowDto[];
  orders: number;
  generatedAt: string;
}

/** Shared filter of the fulfilment lists; every field optional. */
export interface FulfilmentFilter {
  fromDate?: string | null;
  toDate?: string | null;
  branchUid: string | null;
  customerUid: string | null;
}

/** Quantities: whole numbers plainly, weighed goods to three places. */
export function fmtQty(v: number | string | null | undefined): string {
  const n = +(v ?? 0);
  return Number.isFinite(n)
    ? n.toLocaleString('en-US', { minimumFractionDigits: 0, maximumFractionDigits: 3 })
    : '0';
}
