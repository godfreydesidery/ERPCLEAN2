/**
 * Session Report — mirrors SessionReportDto / SessionSearchRowDto (backend sales module).
 * Amounts (BigDecimal) arrive as JSON numbers; ids/uids as strings. Every amount field is typed
 * `number | string` and read through Number(...) so either wire shape displays correctly.
 */

export type SessionStatus = 'OPEN' | 'CLOSED' | 'RECONCILED';
type Amount = number | string;

export interface SessionSearchRow {
  uid: string;
  sessionNumber: string;
  status: SessionStatus;
  branchName: string | null;
  tillName: string | null;
  cashierName: string | null;
  openedAt: string | null;
  closedAt: string | null;
  salesAmount: Amount;
  salesCount: number;
}

export interface SessionSearchFilter {
  fromDate: string;
  toDate: string;
  branchUid?: string | null;
  tillUid?: string | null;
  status?: SessionStatus | null;
  q?: string | null;
}

export interface SessionTender { tenderType: string; amount: Amount; }
export interface SessionPayout { payoutType: string; amount: Amount; count: number | null; }
export interface SessionGroupLine { name: string; amount: Amount; count: number; }

export interface SessionBreakdown {
  grossSalesAmount: Amount;
  discountAmount: Amount;
  netSalesAmount: Amount;
  vatAmount: Amount;
  transactionCount: number;
  categories: SessionGroupLine[];
  departments: SessionGroupLine[];
  teamMembers: SessionGroupLine[];
}

export interface SessionZRead {
  openingFloatAmount: Amount | null;
  totalSalesAmount: Amount | null;
  cashTenderAmount: Amount | null;
  totalPayoutsNetAmount: Amount | null;
  expectedCashAmount: Amount | null;
  countedCashAmount: Amount | null;
  varianceAmount: Amount | null;
  invoiceCount: number;
  tenderSubtotals: SessionTender[];
  payoutSubtotals: SessionPayout[];
  breakdown: SessionBreakdown | null;
}

export interface SessionItem {
  productCode: string | null;
  productName: string | null;
  unitName: string | null;
  quantity: Amount;
  amount: Amount;
}

export interface SessionWaiter {
  name: string;
  amount: Amount;
  bills: number;
  averageBill: Amount;
  guests: number;
  complimentary: Amount;
  voidedItems: Amount;
}

export interface SessionOpenBill {
  orderNumber: string;
  table: string | null;
  waiter: string | null;
  openedAt: string | null;
  state: 'OPEN' | 'BILLED';
  billedAmount: Amount | null;
}

export interface SessionReport {
  sessionUid: string;
  sessionNumber: string;
  status: SessionStatus;
  branchName: string | null;
  tillName: string | null;
  cashierName: string | null;
  openedAt: string | null;
  closedAt: string | null;
  reconciledAt: string | null;
  /** True until the session is reconciled. */
  provisional: boolean;
  zRead: SessionZRead;
  items: SessionItem[];
  waiters: SessionWaiter[];
  openBills: { asAt: string; count: number; billedAmount: Amount; bills: SessionOpenBill[] } | null;
}
