/**
 * HR & Payroll module — TypeScript models mirroring backend DTOs.
 * All Long / BigDecimal fields are string on the wire.
 * All date fields (LocalDate) are ISO date strings (YYYY-MM-DD).
 * All timestamp fields (Instant) are ISO datetime strings.
 */

// ── Employees ─────────────────────────────────────────────────────────────────

export type EmploymentStatus = 'ACTIVE' | 'ON_LEAVE' | 'SUSPENDED' | 'TERMINATED';

export interface EmployeeDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  employeeNumber: string;
  firstName: string;
  lastName: string;
  nationalId: string;
  tin: string;
  nssfNumber: string;
  heslbNumber: string;
  dateOfBirth: string;
  gender: string;
  hireDate: string;
  departmentId: string;
  departmentName: string;
  jobTitle: string;
  status: EmploymentStatus;
  userId: string;
}

export interface CreateEmployeeRequest {
  firstName: string;
  lastName: string;
  nationalId?: string;
  tin?: string;
  nssfNumber?: string;
  heslbNumber?: string;
  dateOfBirth?: string;
  gender?: string;
  hireDate: string;
  departmentId?: string;
  jobTitle?: string;
  branchId?: string;
  userId?: string;
}

// ── Pay Components ─────────────────────────────────────────────────────────────

export type PayComponentKind = 'EARNING' | 'DEDUCTION';
export type PayComponentBasis = 'FIXED' | 'PERCENT_OF_BASIC';

export interface PayComponentDto {
  id: string;
  uid: string;
  companyId: string;
  code: string;
  name: string;
  kind: PayComponentKind;
  basis: PayComponentBasis;
  glAccountId: string;
  taxable: boolean;
  pensionable: boolean;
  active: boolean;
}

export interface CreatePayComponentRequest {
  code: string;
  name: string;
  kind: PayComponentKind;
  basis: PayComponentBasis;
  glAccountId: string;
  taxable: boolean;
  pensionable: boolean;
}

// ── Payroll Runs ───────────────────────────────────────────────────────────────

export type PayrollRunStatus = 'DRAFT' | 'CALCULATED' | 'APPROVED' | 'POSTED' | 'PAID' | 'REVERSED';

export interface PayrollRunDto {
  id: string;
  uid: string;
  companyId: string;
  branchId: string;
  runNumber: string;
  periodYear: number;
  periodMonth: number;
  payDate: string;
  status: PayrollRunStatus;
  grossTotal: string;
  deductionTotal: string;
  netTotal: string;
  employerCostTotal: string;
  calculatedAt: string | null;
  approvedAt: string | null;
  postedAt: string | null;
  paidAt: string | null;
  reversedAt: string | null;
  approvedBy: string | null;
  /** Display name of the approving user (null when unapproved or unresolved). */
  approvedByName?: string | null;
  postedBy: string | null;
  glEntryUid: string | null;
  reversalOfRunUid: string | null;
}

export interface CreatePayrollRunRequest {
  periodMonth: number;
  periodYear: number;
  payDate: string;
  branchId?: string;
}

export type PayrollLineStatus = 'OK' | 'FLAGGED';

export interface PayrollLineDto {
  id: string;
  uid: string;
  payrollRunId: string;
  employeeId: string;
  employeeNumber: string;
  employeeName: string;
  departmentName: string;
  grossAmount: string;
  taxableAmount: string;
  netAmount: string;
  payeAmount: string;
  nssfEmployeeAmount: string;
  heslbAmount: string;
  voluntaryDeductionTotal: string;
  loanDeductionTotal: string;
  nssfEmployerAmount: string;
  wcfEmployerAmount: string;
  sdlEmployerAmount: string;
  status: PayrollLineStatus;
  flagReason: string | null;
  currency: string;
}

export interface DisburseRequest {
  cashBankAccountUid: string;
  txnDate?: string;
}

// ── Payslips ───────────────────────────────────────────────────────────────────

/**
 * Read-only payslip snapshot generated off a posted payroll run + line.
 * Money fields arrive as number|string on the wire — coerce with formatMoney()/+v, never string ops.
 */
export interface PayslipDto {
  id: string;
  uid: string;
  companyId: string;
  payrollRunId: string;
  payrollLineId: string;
  employeeId: string;
  employeeName: string;
  employeeNumber: string;
  payslipNumber: string;
  payDate: string;
  grossAmount: number | string;
  deductionAmount: number | string;
  netAmount: number | string;
  employerCostAmount: number | string;
  ytdGross: number | string;
  ytdPaye: number | string;
  ytdNssfEmployee: number | string;
  ytdNet: number | string;
}

// ── Leave Requests ─────────────────────────────────────────────────────────────

/** A kind of leave (annual, sick, ...) as GET /hr/leave-types lists it; the picker's fields only. */
export interface LeaveTypeDto {
  id: string;
  uid: string;
  code: string;
  name: string;
  active: boolean;
}

export type LeaveRequestStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED';

export interface LeaveRequestDto {
  id: string;
  uid: string;
  companyId: string;
  employeeId: string;
  employeeName: string;
  leaveTypeId: string;
  leaveTypeName: string;
  fromDate: string;
  toDate: string;
  days: string;
  status: LeaveRequestStatus;
  decidedBy: string | null;
  decidedAt: string | null;
  reason: string | null;
  decisionNote: string | null;
}

export interface SubmitLeaveRequest {
  leaveTypeId: string;
  fromDate: string;
  toDate: string;
  days: string;
  reason?: string;
}

export interface DecideLeaveRequest {
  decision: 'APPROVED' | 'REJECTED';
  decisionNote?: string;
}

// ── Loans ──────────────────────────────────────────────────────────────────────

export type LoanStatus = 'ACTIVE' | 'SETTLED' | 'CANCELLED';

export interface EmployeeLoanDto {
  id: string;
  uid: string;
  companyId: string;
  employeeId: string;
  employeeName: string;
  loanNumber: string;
  principalAmount: string;
  installmentAmount: string;
  outstandingAmount: string;
  glAccountId: string;
  status: LoanStatus;
  startDate: string;
  currency: string;
}

export interface CreateLoanRequest {
  employeeId: string;
  principalAmount: string;
  installmentAmount: string;
  glAccountId: string;
  startDate: string;
  currency: string;
}

// ── Departments ────────────────────────────────────────────────────────────────

export interface DepartmentDto {
  id: string;
  uid: string;
  companyId: string;
  code: string;
  name: string;
  active: boolean;
}

export interface CreateDepartmentRequest {
  code: string;
  name: string;
}

// ── Employment Contracts ───────────────────────────────────────────────────────

export type ContractType = 'PERMANENT' | 'FIXED_TERM' | 'CASUAL' | 'PROBATION';
export type PayFrequency = 'MONTHLY';

export interface ContractDto {
  id: string;
  uid: string;
  companyId: string;
  employeeId: string;
  contractType: ContractType;
  baseSalaryAmount: string;
  currency: string;
  payFrequency: PayFrequency;
  startDate: string;
  endDate: string | null;
  payeResident: boolean;
  nssfMember: boolean;
  heslbBorrower: boolean;
  wcfCovered: boolean;
  sdlCounted: boolean;
  active: boolean;
}

export interface CreateContractRequest {
  contractType: ContractType;
  baseSalaryAmount: string;
  startDate: string;
  endDate?: string;
  payeResident: boolean;
  nssfMember: boolean;
  heslbBorrower: boolean;
  wcfCovered: boolean;
  sdlCounted: boolean;
}

// ── Final pay (G-39) ───────────────────────────────────────────────────────────

export type FinalPayKind = 'NOTICE_PAY' | 'LEAVE_ENCASHMENT' | 'SEVERANCE';

/** One suggested final-pay line; HR confirms it (amount may be changed) before it is paid. */
export interface FinalPayLineDto {
  kind: FinalPayKind;
  label: string;
  applicable: boolean;
  days: number;
  dailyRate: number;
  amount: number;
  basis: string;
  confirmedAmount: number | null;
  confirmedPayComponent: string | null;
}

export interface FinalPayDto {
  employeeUid: string;
  employeeNumber: string;
  employeeName: string;
  hireDate: string;
  terminationDate: string;
  terminationReason: string | null;
  monthlyBasic: number;
  currency: string;
  completedYears: number;
  noticeServed: boolean;
  resigned: boolean;
  misconduct: boolean;
  finalPeriod: string;
  finalRunNumber: string | null;
  finalRunStatus: string | null;
  canConfirm: boolean;
  outstandingLoanTotal: number;
  lines: FinalPayLineDto[];
  notes: string[];
}

export interface FinalPayFlags {
  noticeServed: boolean;
  resigned: boolean;
  misconduct: boolean;
}

export interface ConfirmFinalPayRequest extends FinalPayFlags {
  lines: { kind: FinalPayKind; payComponentUid: string; amount: string }[];
}

/** G-39: end a contract on the employee's last working day (yyyy-MM-dd); omitted = today. */
export interface TerminateContractRequest {
  terminationDate: string;
  reason: string | null;
}

// ── PAYE Band Sets ─────────────────────────────────────────────────────────────

export interface PayeBandDto {
  id: string;
  uid: string;
  bandNo: number;
  lowerBound: string;
  marginalRate: string;
  cumulativeFixedTax: string;
}

export interface PayeBandSetDto {
  id: string;
  uid: string;
  companyId: string;
  effectiveFrom: string;
  taxFreeThreshold: string;
  description: string | null;
  bands: PayeBandDto[];
}

export interface BandRequest {
  bandNo: number;
  lowerBound: string;
  marginalRate: string;
  cumulativeFixedTax: string;
}

export interface CreatePayeBandSetRequest {
  effectiveFrom: string;
  taxFreeThreshold: string;
  description?: string;
  bands: BandRequest[];
}

// ── Statutory Rate Sets ────────────────────────────────────────────────────────

export type StatutoryRateType = 'NSSF' | 'WCF' | 'SDL' | 'HESLB';

export interface StatutoryRateSetDto {
  id: string;
  uid: string;
  companyId: string;
  rateType: StatutoryRateType;
  effectiveFrom: string;
  employeeRate: string | null;
  employerRate: string | null;
  basis: string;
  ceilingAmount: string | null;
  headcountThreshold: number | null;
  active: boolean;
  description: string | null;
}

export interface CreateStatutoryRateSetRequest {
  rateType: StatutoryRateType;
  effectiveFrom: string;
  employeeRate?: string;
  employerRate?: string;
  basis: string;
  ceilingAmount?: string;
  headcountThreshold?: number;
  description?: string;
}
