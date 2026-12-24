/**
 * Payroll-to-GL reconciliation (G-59) — GET /api/v1/reports/payroll-gl-reconciliation.
 * Money is BigDecimal on the wire (JSON number); ids are strings.
 */

export type PayrollReconSide = 'DEBIT' | 'CREDIT';

/** One account line of a run's tie-out: what payroll says vs what the run's journals carry. */
export interface PayrollGlReconLineDto {
  /** e.g. "PAYE", "WCF, SDL", or "OTHER" for an account no payroll figure maps to. */
  components: string;
  label: string;
  side: PayrollReconSide;
  /** Null when the payroll item has no GL account set up. */
  accountId: string | null;
  accountCode: string | null;
  accountName: string | null;
  payrollAmount: number;
  glAmount: number;
  /** payrollAmount − glAmount; zero when the line ties. */
  difference: number;
}

export interface PayrollGlReconRunDto {
  runUid: string;
  runNumber: string;
  periodYear: number;
  periodMonth: number;
  payDate: string;
  status: string;
  employeeCount: number;
  grossTotal: number;
  payeTotal: number;
  nssfEmployeeTotal: number;
  nssfEmployerTotal: number;
  wcfTotal: number;
  sdlTotal: number;
  heslbTotal: number;
  deductionTotal: number;
  netTotal: number;
  glEntryUid: string | null;
  journalCount: number;
  lines: PayrollGlReconLineDto[];
  totalDifference: number;
  reconciled: boolean;
  note: string | null;
}

/** A payroll liability account over the window; credit-positive (positive = still owed). */
export interface PayrollLiabilityRollForwardDto {
  components: string;
  label: string;
  accountId: string;
  accountCode: string | null;
  accountName: string | null;
  openingBalance: number;
  payrollPostings: number;
  otherMovements: number;
  closingBalance: number;
}

export interface PayrollGlReconciliationDto {
  companyId: string;
  fromDate: string;
  toDate: string;
  currency: string;
  runs: PayrollGlReconRunDto[];
  runsWithDifferences: number;
  /** Draft, calculated or approved runs in the window — nothing posted yet, so not listed. */
  pendingRunCount: number;
  liabilities: PayrollLiabilityRollForwardDto[];
  generatedAt: string;
}
