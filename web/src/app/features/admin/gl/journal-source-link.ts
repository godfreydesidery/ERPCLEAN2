import { enumLabel } from '../../../shared/enum-label.pipe';

/**
 * Drill-down from a journal to the business document that posted it (F-32).
 *
 * A journal's `sourceRef` is the uid of its source document. Only source types whose `sourceRef`
 * is ALWAYS the uid of one kind of document with a detail screen are mapped; the ambiguous ones
 * (COGS, CASH_DIRECT, POS_VARIANCE, SALES_REVERSAL — each posted from more than one kind of
 * document) and the ones without a detail screen are deliberately left out, so a link never opens
 * the wrong screen. Unmapped types fall back to plain text.
 */
const SOURCE_ROUTES: Readonly<Record<string, string>> = {
  SALES: '/admin/sales-invoices/uid',
  STOCK_RECEIPT: '/admin/goods-receipts/uid',
  AP_BILL: '/admin/ap/supplier-bills/uid',
  AP_PAYMENT: '/admin/ap/payments/uid',
  AR_RECEIPT: '/admin/ar/receipts/uid',
  CASH_TRANSFER: '/admin/cash/transfers/uid',
  FA_ACQUISITION: '/admin/fixed-assets/uid',
  DEPRECIATION: '/admin/depreciation-runs/uid',
  PAYROLL: '/admin/hr/payroll-runs/uid',
  PRODUCTION_ISSUE: '/admin/work-orders/uid',
  PRODUCTION_RECEIPT: '/admin/work-orders/uid',
  PRODUCTION_LABOUR: '/admin/work-orders/uid',
  PRODUCTION_VARIANCE: '/admin/work-orders/uid',
};

/** Router commands for the source document's detail screen, or null when there is none. */
export function sourceDocumentRoute(
  sourceType: string | null | undefined,
  sourceRef: string | null | undefined,
): string[] | null {
  if (!sourceType || !sourceRef) return null;
  const base = SOURCE_ROUTES[sourceType];
  return base ? [base, sourceRef] : null;
}

/** The 26-character id the system gives every record; it means nothing to staff (W19). */
const RECORD_ID = /\s*\[?\b[0-7][0-9A-HJKMNP-TV-Z]{25}\b\]?/g;

/** Server text without the record ids in it: "Return PR-7 [01J…]: torn" → "Return PR-7: torn". */
export function withoutIds(text: string | null | undefined): string {
  return (text ?? '').replace(RECORD_ID, '').trim();
}

/** The reference as staff know it; '—' when there is none or it is only a record id. */
export function shortRef(ref: string | null | undefined): string {
  return withoutIds(ref) || '—';
}

/** A journal source or posting account code in words; COGS and the like keep their capitals. */
export function ledgerLabel(code: string | null | undefined): string {
  return enumLabel(code).replace(/\b(cogs|grni|heslb)\b/gi, (w) => w.toUpperCase());
}
