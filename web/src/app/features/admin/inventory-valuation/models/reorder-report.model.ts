import { ReportCompanyHeaderDto } from '../../models/report-company-header.model';

/**
 * Reorder Report — GET /api/v1/reports/reorder. Mirrors ReorderReportDto.
 *
 * Quantities and amounts are BigDecimal on the wire → JSON numbers. When `costVisible` is false the
 * caller lacks INVENTORY.VALUATION.VIEW: lastCost / estimatedOrderValue are WITHHELD (and the
 * screen drops those columns), which is not the same as an item with no cost on record.
 */
export interface ReorderRowDto {
  productUid: string;
  productCode: string;
  productName: string;
  unitName: string | null;
  branchName: string;
  locationCode: string;
  locationName: string;
  onHand: number;
  reorderLevel: number;
  maxQty: number | null;
  shortfall: number;
  suggestedOrderQty: number;
  supplierUid: string | null;
  supplierName: string | null;
  lastCost: number | null;
  estimatedOrderValue: number | null;
  /** G-51: where a PO / transfer raised from this line delivers. */
  branchUid: string;
  /** G-51: the line's own location — the destination of a transfer raised from it. */
  locationUid: string;
  /** G-51: the product's base unit (the unit every quantity here is in). */
  unitUid: string | null;
  /** G-51: supplier of the latest received goods receipt — fallback when no preferred supplier. */
  lastSupplierUid: string | null;
  lastSupplierName: string | null;
  /**
   * G-51 velocity figures. They are per product × BRANCH, so the server puts them on ONE row per
   * product and branch and leaves them null on the others (summing rows never double counts).
   */
  avgDailySales: number | null;
  leadTimeDays: number | null;
  coverDays: number | null;
  branchOnHand: number | null;
  onOrder: number | null;
  inTransit: number | null;
  velocitySuggestedQty: number | null;
}

export interface ReorderReportDto {
  company: ReportCompanyHeaderDto;
  branchName: string | null;
  supplierName: string | null;
  currency: string;
  costVisible: boolean;
  rows: ReorderRowDto[];
  itemCount: number;
  estimatedOrderValue: number | null;
  rowsWithoutCost: number;
  generatedAt: string;
  /** G-51: days of sales averaged. */
  velocityDays: number;
  /** G-51: the lead-time override sent; null = each item's own. */
  leadTimeDays: number | null;
  /** G-51: safety days added to the lead time. */
  bufferDays: number;
}

export interface ReorderReportFilter {
  branchUid?: string | null;
  supplierUid?: string | null;
  /** G-51 velocity settings — request parameters only, nothing is stored. */
  velocityDays?: number | null;
  leadTimeDays?: number | null;
  bufferDays?: number | null;
}
