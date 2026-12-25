import { describe, it, expect } from 'vitest';
import { shortRef, sourceDocumentRoute } from './journal-source-link';

describe('journal source links (F-32)', () => {
  it('maps a sale journal to its sales invoice', () => {
    expect(sourceDocumentRoute('SALES', '01HABC')).toEqual(['/admin/sales-invoices/uid', '01HABC']);
  });

  it('maps a goods-receipt journal to the GRN and a bill journal to the bill', () => {
    expect(sourceDocumentRoute('STOCK_RECEIPT', 'G1')).toEqual(['/admin/goods-receipts/uid', 'G1']);
    expect(sourceDocumentRoute('AP_BILL', 'B1')).toEqual(['/admin/ap/supplier-bills/uid', 'B1']);
  });

  it('gives no link for ambiguous or manual sources, or a missing ref', () => {
    expect(sourceDocumentRoute('COGS', 'X')).toBeNull();
    expect(sourceDocumentRoute('CASH_DIRECT', 'X')).toBeNull();
    expect(sourceDocumentRoute('MANUAL', null)).toBeNull();
    expect(sourceDocumentRoute('SALES', null)).toBeNull();
  });

  it('shortens long refs for display', () => {
    expect(shortRef('01HZZZZZZZZZZZZZZZZZZZZZZZ')).toBe('01HZZZZZZZZZ…');
    expect(shortRef('INV-1')).toBe('INV-1');
    expect(shortRef(null)).toBe('—');
  });
});
