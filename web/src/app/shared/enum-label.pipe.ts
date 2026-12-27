import { Pipe, PipeTransform } from '@angular/core';

/**
 * Words that stay in capitals when a code is turned into a label. Business abbreviations the
 * users read as abbreviations (VAT, GRN, POS…), never as words.
 */
const ACRONYMS = new Set([
  'AP', 'AR', 'BOM', 'COGS', 'CRM', 'EFD', 'FX', 'GL', 'GRN', 'GRNI', 'HESLB', 'HQ', 'HR', 'ID', 'KPI', 'LPO', 'MPESA',
  'NSSF', 'OK', 'PAYE', 'PDF', 'PO', 'POS', 'SDL', 'SKU', 'SMS', 'TIN', 'TRA', 'TZS', 'UOM', 'USD',
  'VAT', 'VRN', 'WCF', 'WHT', 'WIP', 'Z',
]);

/** An enum-style code: capitals, digits and underscores only, with at least one letter. */
const CODE = /^[A-Z0-9_]*[A-Z][A-Z0-9_]*$/;

/**
 * Turns an enum code into a readable label: `PARTIALLY_RECEIVED` → "Partially received",
 * `CASH_WALK_IN` → "Cash walk in", `VAT_EXEMPT` → "VAT exempt".
 *
 * Anything that is not such a code (mixed case, free text, numbers, null) is returned unchanged,
 * so it is safe on any value that MIGHT be a code. The server's values are not altered — this is
 * display only, which is why filters, sorting and tests on the raw value keep working.
 */
export function enumLabel(value: unknown): string {
  if (value === null || value === undefined) return '';
  const text = String(value);
  if (!CODE.test(text)) return text;
  const words = text.split('_').filter((w) => w.length > 0);
  return words
    .map((w, i) => {
      if (ACRONYMS.has(w)) return w;
      const lower = w.toLowerCase();
      return i === 0 ? lower.charAt(0).toUpperCase() + lower.slice(1) : lower;
    })
    .join(' ');
}

/** Template form of {@link enumLabel}: `{{ order.status | enumLabel }}`. */
@Pipe({ name: 'enumLabel' })
export class EnumLabelPipe implements PipeTransform {
  transform(value: unknown): string {
    return enumLabel(value);
  }
}
