import { StatementHeaderDto } from './reporting.model';

/**
 * Owner planning reports (G-60) — mirrors the backend DTOs in
 * com.erp.modules.reporting.domain.dto. Money (BigDecimal) arrives as a JSON number; ids as strings.
 */

/** One column of the branch P&L comparison: a branch, the company-level entries, or the total. */
export interface BranchPnlColumnDto {
  branchUid: string | null;
  branchCode: string | null;
  branchName: string;
  /** True for the column of postings that carry no branch. */
  unallocated: boolean;
  revenue: number;
  costOfSales: number;
  grossProfit: number;
  /** Null when there is no revenue — never a fake 0 %. */
  grossMarginPct: number | null;
  operatingExpenses: number;
  netProfit: number;
  /** Null when the total revenue is zero. */
  revenueSharePct: number | null;
}

export interface BranchComparisonDto {
  header: StatementHeaderDto;
  /** Ranked by revenue; the company-level column, when present, last. */
  columns: BranchPnlColumnDto[];
  total: BranchPnlColumnDto;
  notes: string[];
}

export interface CashForecastWeekDto {
  weekNo: number;
  fromDate: string;
  toDate: string;
  openingBalance: number;
  customerReceipts: number;
  standingOrderReceipts: number;
  supplierPayments: number;
  payrollPayments: number;
  netFlow: number;
  closingBalance: number;
}

export interface CashForecastInputDto {
  key: string;
  label: string;
  amount: number;
  itemCount: number;
  /** True when inside the weekly figures; false for context only. */
  included: boolean;
  basis: string;
}

export interface CashForecastDto {
  header: StatementHeaderDto;
  /** Always true — the screen says so. */
  estimate: boolean;
  startDate: string;
  weeks: number;
  openingCash: number;
  weekRows: CashForecastWeekDto[];
  totalReceipts: number;
  totalPayments: number;
  closingCash: number;
  lowestClosing: number | null;
  lowestWeekEnd: string | null;
  inputs: CashForecastInputDto[];
  notIncluded: string[];
}
