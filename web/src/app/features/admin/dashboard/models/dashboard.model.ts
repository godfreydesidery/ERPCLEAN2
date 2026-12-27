/**
 * BI dashboard models — mirrors backend bi.domain.dto exactly.
 * All Long/BigDecimal fields typed `string` (Jackson stringifies on the wire).
 * Dates (LocalDate) and timestamps (Instant) arrive as ISO strings.
 * ADR-0037 D-6.
 */

// ── Header ────────────────────────────────────────────────────────────────────

export interface BiHeaderDto {
  companyId: string;
  companyName: string;
  /** Branch the request was filtered to; null when no branch filter was applied. */
  branchUid: string | null;
  branchName: string | null;
  /**
   * Never null. The branch's name when one was filtered, "All branches" when none was, and
   * "Unknown branch" when the supplied branch does not belong to this company. Render verbatim —
   * the server authors the phrase, and "Unknown branch" must never be softened to "All branches".
   */
  branchLabel: string;
  currency: string;
  periodLabel: string;
  fromDate: string;   // LocalDate ISO
  toDate: string;     // LocalDate ISO
  asOf: string;       // LocalDate ISO
  generatedAt: string; // Instant ISO
}

// ── Health strip ─────────────────────────────────────────────────────────────

export interface HealthIndicatorDto {
  label: string;
  ties: boolean;
  difference: string; // BigDecimal string
}

// ── Finance summary ───────────────────────────────────────────────────────────

export interface FinanceSummaryDto {
  netProfitPeriod: string;
  revenue: string;
  opex: string;
  netProfit: string;
  tbTies: boolean;
  tbTotalDebit: string;
  tbTotalCredit: string;
  cash: CashPositionDto;
}

// ── Cash position ─────────────────────────────────────────────────────────────

export interface CashAccountBalanceDto {
  cashBankAccountId: string;
  cashBankAccountUid: string;
  accountCode: string;
  accountName: string;
  bookBalance: string; // BigDecimal string
  currency: string;
}

export interface CashPositionDto {
  total: string;
  accounts: CashAccountBalanceDto[];
  cashTies: boolean;
  cashGlDifference: string;
}

// ── Working capital ────────────────────────────────────────────────────────────

export interface WorkingCapitalDto {
  arOutstanding: string;
  arTies: boolean;
  arDifference: string;
  apOutstanding: string;
  apTies: boolean;
  apDifference: string;
  /** Foreign AR/AP with no reliable base value, per currency — excluded from the totals above. */
  arUnconverted?: { currency: string; amount: number; itemCount: number }[];
  apUnconverted?: { currency: string; amount: number; itemCount: number }[];
}

// ── Inventory ─────────────────────────────────────────────────────────────────

export interface InventorySummaryDto {
  stockValue: string;
  stockTies: boolean;
  stockDifference: string;
  /**
   * The same stock at the default selling price. Null/absent when nothing is priced, the figure
   * could not be computed, or the server predates it. Never read as zero.
   */
  stockSaleValue?: string | number | null;
  /** Lines holding stock with no selling price — left out of stockSaleValue. */
  unpricedItems?: number;
}

// ── CRM (reuses CRM DTOs) ─────────────────────────────────────────────────────

export interface PipelineStageSummaryRowDto {
  stageUid: string;
  stageName: string;
  displayOrder: number;
  openCount: number;
  totalValueAmount: string;
  weightedValueAmount: string;
  currency: string;
}

export interface PipelineSummaryDto {
  stages: PipelineStageSummaryRowDto[];
}

export interface CrmKpiDto {
  periodStart: string;
  periodEnd: string;
  wonCount: number;
  lostCount: number;
  winRatePercent: string;
  avgCycleDays: string;
}

export interface ForecastDto {
  periodStart: string;
  periodEnd: string;
  weightedValueAmount: string;
  openCount: number;
  currency: string;
}

export interface CrmSnapshotDto {
  pipeline: PipelineSummaryDto | null;
  kpis: CrmKpiDto | null;
  forecast: ForecastDto | null;
}

// ── Sales by Branch ───────────────────────────────────────────────────────────

export interface BranchSalesRowDto {
  branchId: string;   // Long serialised as string
  branchCode: string;
  branchName: string;
  total: string;      // BigDecimal serialised as string
  count: number;
}

export interface SalesByBranchDto {
  currency: string;
  grandTotal: string; // BigDecimal serialised as string
  invoiceCount: number;
  rows: BranchSalesRowDto[]; // sorted DESC by total (backend)
}

// ── Trend ─────────────────────────────────────────────────────────────────────

export interface TrendPointDto {
  periodLabel: string;
  periodStart: string;
  periodEnd: string;
  value: string; // BigDecimal string
}

export interface TrendDto {
  metricLabel: string;
  currency: string;
  points: TrendPointDto[];
}

// ── Composite dashboard ───────────────────────────────────────────────────────

export interface DashboardDto {
  header: BiHeaderDto;
  finance: FinanceSummaryDto | null;        // null when BI.FINANCE.VIEW not held
  workingCapital: WorkingCapitalDto | null; // null when BI.FINANCE.VIEW not held
  inventory: InventorySummaryDto | null;   // null when BI.OPS.VIEW not held
  crm: CrmSnapshotDto | null;              // null when BI.CRM.VIEW not held
  revenueTrend: TrendDto | null;           // null when BI.FINANCE.VIEW not held
  netProfitTrend: TrendDto | null;         // null when BI.FINANCE.VIEW not held
  salesByBranch: SalesByBranchDto | null;  // null when BI.FINANCE.VIEW not held
  health: HealthIndicatorDto[];
  /** True when the company-wide panels were left out because the user works in some branches only. */
  companyFiguresHidden?: boolean;
  /** Stock of the user's branches; only with companyFiguresHidden, and BI.OPS.VIEW. */
  branchStock?: BranchStockDto | null;
}

export interface BranchStockDto {
  costValue: string | number;
  /** Null when nothing in stock has a selling price. */
  saleValue: string | number | null;
  unvaluedItems: number;
  unpricedItems: number;
}
