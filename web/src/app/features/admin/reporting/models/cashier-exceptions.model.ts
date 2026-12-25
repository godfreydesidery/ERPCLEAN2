import { ReportCompanyHeaderDto } from '../../models/report-company-header.model';

/**
 * Cashier exceptions (G-29) — mirrors `GET /api/v1/reports/cashier-exceptions`. Amounts arrive as
 * JSON numbers (BigDecimal), positive; a short till is a positive `shortAmount`.
 */

export type CashierExceptionType =
  | 'VOID_SALE'
  | 'RETURN'
  | 'DISCOUNT'
  | 'COMPLIMENTARY'
  | 'PAID_OUT'
  | 'TILL_OVER'
  | 'TILL_SHORT'
  | 'KITCHEN_VOID';

export interface CashierExceptionRowDto {
  cashierUid: string | null;
  cashierName: string | null;
  voidCount: number;
  voidAmount: number;
  returnCount: number;
  returnAmount: number;
  discountCount: number;
  discountAmount: number;
  compCount: number;
  compAmount: number;
  paidOutCount: number;
  paidOutAmount: number;
  overCount: number;
  overAmount: number;
  shortCount: number;
  shortAmount: number;
  kitchenVoids: number;
}

export interface CashierExceptionEventDto {
  at: string;
  type: CashierExceptionType | string;
  cashierName: string | null;
  branchName: string | null;
  reference: string | null;
  amount: number | null;
  quantity: number | null;
  reason: string | null;
  actorName: string | null;
  authorisedBy: string | null;
}

export interface CashierExceptionsReportDto {
  company: ReportCompanyHeaderDto;
  fromDate: string;
  toDate: string;
  branchName: string | null;
  cashierName: string | null;
  rows: CashierExceptionRowDto[];
  totals: CashierExceptionRowDto;
  events: CashierExceptionEventDto[];
  eventLimit: number;
  eventsTruncated: boolean;
  cashiers: { uid: string; name: string }[];
  generatedAt: string;
}

export interface CashierExceptionsFilter {
  fromDate: string;
  toDate: string;
  branchUid: string | null;
  cashierUid: string | null;
}

export const EXCEPTION_TYPE_LABELS: Record<string, string> = {
  VOID_SALE: 'Voided sale',
  RETURN: 'Return',
  DISCOUNT: 'Discount',
  COMPLIMENTARY: 'Complimentary',
  PAID_OUT: 'Paid out',
  TILL_OVER: 'Till over',
  TILL_SHORT: 'Till short',
  KITCHEN_VOID: 'Kitchen void',
};
