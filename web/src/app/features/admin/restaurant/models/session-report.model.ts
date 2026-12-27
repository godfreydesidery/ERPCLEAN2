/**
 * Session Report — mirrors SessionReportDto / SessionSearchRowDto (backend sales module).
 * Amounts (BigDecimal) arrive as JSON numbers; ids/uids and 64-bit counts (Java long) as strings.
 * Amount and count fields are typed `number | string` and read through Number(...).
 */

export type SessionStatus = 'OPEN' | 'CLOSED' | 'RECONCILED';
type Amount = number | string;
/** A Java long count: serialised as a JSON string by the server's global Long rule. */
type Count = number | string;

export interface SessionSearchRow {
  uid: string;
  sessionNumber: string;
  status: SessionStatus;
  branchName: string | null;
  tillName: string | null;
  cashierName: string | null;
  openedAt: string | null;
  closedAt: string | null;
  /** Null while the shift is unsettled and the reader counts blind. */
  salesAmount: Amount | null;
  salesCount: Count;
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
export interface SessionPayout { payoutType: string; amount: Amount; count: Count | null; }
export interface SessionGroupLine { name: string; amount: Amount; count: Count; }

export interface SessionBreakdown {
  grossSalesAmount: Amount;
  discountAmount: Amount;
  netSalesAmount: Amount;
  vatAmount: Amount;
  transactionCount: Count;
  categories: SessionGroupLine[];
  departments: SessionGroupLine[];
  teamMembers: SessionGroupLine[];
  /** G-29: the session's voided sales and refunded returns (absent from older servers). */
  voidCount?: Count;
  voidAmount?: Amount;
  returnCount?: Count;
  returnAmount?: Amount;
}

export interface SessionZRead {
  openingFloatAmount: Amount | null;
  /** Null when the takings are withheld: an unsettled shift, read by someone who counts blind. */
  totalSalesAmount: Amount | null;
  cashTenderAmount: Amount | null;
  totalPayoutsNetAmount: Amount | null;
  expectedCashAmount: Amount | null;
  countedCashAmount: Amount | null;
  varianceAmount: Amount | null;
  invoiceCount: Count;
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
  bills: Count;
  averageBill: Amount;
  guests: Count;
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

/** ADR-0076 D-6: offline sales posted into the shift after it closed (null/absent when none). */
export interface SessionLateSales {
  count: Count;
  grossTotalAmount: Amount;
  /** Their net cash: already in the counted drawer, so it explains part of the variance. */
  cashAmount: Amount;
  /** Variance minus {@link cashAmount}; null when the shift has no count. */
  adjustedVarianceAmount: Amount | null;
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
  /** ADR-0076 D-6: late synced sales of a closed shift. */
  lateSyncedSales?: SessionLateSales | null;
  openBills: { asAt: string; count: Count; billedAmount: Amount; bills: SessionOpenBill[] } | null;
}
