import { describe, it, expect } from 'vitest';
import { ledgerLabel, shortRef, sourceDocumentRoute, withoutIds } from './journal-source-link';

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

  it('never shows a record id, and keeps the words around it', () => {
    const id = '01HZZZZZZZZZZZZZZZZZZZZZZZ';
    expect(withoutIds(`Purchase return PR-7 [${id}]: torn bags`)).toBe('Purchase return PR-7: torn bags');
    expect(withoutIds(`Reversal of entry ${id} — wrong account`)).toBe('Reversal of entry — wrong account');
    expect(withoutIds('Sale INV-1')).toBe('Sale INV-1');
    expect(withoutIds(null)).toBe('');
  });

  it('puts ledger codes in words', () => {
    expect(ledgerLabel('COGS')).toBe('COGS');
    expect(ledgerLabel('UNREALIZED_FX_LOSS')).toBe('Unrealized FX loss');
  });

  it('shows a reference only when staff would know it', () => {
    expect(shortRef('01HZZZZZZZZZZZZZZZZZZZZZZZ')).toBe('—');
    expect(shortRef('INV-1')).toBe('INV-1');
    expect(shortRef(null)).toBe('—');
  });
});
