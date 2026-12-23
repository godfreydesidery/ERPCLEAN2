import { ReportCompanyHeaderDto } from '../../models/report-company-header.model';

/**
 * Leakage feed (G-29) — mirrors `GET /api/v1/reports/leakage`. Amounts arrive as JSON numbers
 * (BigDecimal), positive. For a price or cost change `amount` is the NEW price or cost (null when
 * it was removed) and `previousAmount` the old one.
 */

export type LeakageEventType =
  | 'VOID_SALE'
  | 'RETURN'
  | 'DISCOUNT'
  | 'COMPLIMENTARY'
  | 'PAID_OUT'
  | 'TILL_OVER'
  | 'TILL_SHORT'
  | 'KITCHEN_VOID'
  | 'PRICE_CHANGE'
  | 'COST_CHANGE'
  | 'STOCK_WRITE_OFF';

export interface LeakageTypeTotalDto {
  type: LeakageEventType | string;
  count: number;
  /** Null for price and cost changes: a sum of new prices means nothing. */
  amount: number | null;
}

export interface LeakageEventDto {
  at: string;
  type: LeakageEventType | string;
  personName: string | null;
  branchName: string | null;
  reference: string | null;
  amount: number | null;
  previousAmount: number | null;
  quantity: number | null;
  reason: string | null;
  actorName: string | null;
  authorisedBy: string | null;
}

export interface LeakageFeedDto {
  company: ReportCompanyHeaderDto;
  fromDate: string;
  toDate: string;
  scope: string | null;
  type: string | null;
  totals: LeakageTypeTotalDto[];
  events: LeakageEventDto[];
  eventLimit: number;
  eventsTruncated: boolean;
  generatedAt: string;
}

export interface LeakageFeedFilter {
  fromDate: string;
  toDate: string;
  branchUid: string | null;
  type: string | null;
}

export const LEAKAGE_TYPE_LABELS: Record<string, string> = {
  VOID_SALE: 'Voided sale',
  RETURN: 'Return',
  DISCOUNT: 'Discount',
  COMPLIMENTARY: 'Complimentary',
  PAID_OUT: 'Paid out',
  TILL_OVER: 'Till over',
  TILL_SHORT: 'Till short',
  KITCHEN_VOID: 'Kitchen void',
  PRICE_CHANGE: 'Price change',
  COST_CHANGE: 'Cost change',
  STOCK_WRITE_OFF: 'Stock written off',
};
