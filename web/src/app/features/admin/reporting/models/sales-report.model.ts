import type { MarginNote } from '../margin-note.component';
import { ReportCompanyHeaderDto } from '../../models/report-company-header.model';

/**
 * Sales Report models (SAM Electronix go-live). Mirrors the backend SalesReportDto exactly.
 * BigDecimal fields arrive as JSON numbers — coerce with `+(v ?? 0)` before arithmetic or display
 * (numeric-money guard, see stock-valuation-report.component / income-statement.component).
 */

export interface SalesReportRowDto {
  productCode: string;
  productName: string;
  currentStock: number | string | null;
  qtySold: number | string | null;
  /** Unit qtySold is counted in (the product's base unit); absent from older servers. */
  baseUnit?: string | null;
  discount: number | string | null;
  vat: number | string | null;
  /**
   * Net sales less cost of sale, or null when the cost of sale was never established for this
   * product. null means "not known", not "nothing" — render it as such, never through a money
   * formatter that would turn it into 0.00.
   */
  margin: number | string | null;
  /** Why it is negative; absent from older servers. */
  marginNote?: MarginNote | null;
  amount: number | string | null;
}

export interface SalesReportTotalsDto {
  qtySold: number | string | null;
  discount: number | string | null;
  vat: number | string | null;
  /** Summed over the rows whose cost is known; see marginRowsUnknown. */
  margin: number | string | null;
  amount: number | string | null;
  /** Rows left out of `margin` because their cost was never established. >0 ⇒ show it as partial. */
  marginRowsUnknown: number;
}

export interface SalesReportDto {
  company: ReportCompanyHeaderDto;
  fromDate: string;
  toDate: string;
  /** Resolved display name of the active supplier filter, or null when unfiltered. */
  supplierName: string | null;
  /** Resolved display name of the active agent filter, or null when unfiltered. */
  agentName: string | null;
  /** Resolved display name of the active route filter, or null when unfiltered. */
  routeName: string | null;
  currency: string;
  rows: SalesReportRowDto[];
  totals: SalesReportTotalsDto;
  generatedAt: string;
  /**
   * False when the caller may not see cost (no INVENTORY.VALUATION.VIEW): every margin is null
   * because it was withheld, not because the cost is unknown. Absent from older servers.
   */
  costVisible?: boolean;
}

/** Query filter for GET /api/v1/reports/sales (and its /export counterpart). */
export interface SalesReportFilter {
  fromDate: string;
  toDate: string;
  agentUid?: string | null;
  routeUid?: string | null;
  supplierUid?: string | null;
  branchUid?: string | null;
}
