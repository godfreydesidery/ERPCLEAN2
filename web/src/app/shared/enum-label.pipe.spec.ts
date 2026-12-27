import { enumLabel, EnumLabelPipe } from './enum-label.pipe';

describe('enumLabel', () => {
  it.each([
    ['PARTIALLY_RECEIVED', 'Partially received'],
    ['RECEIVED', 'Received'],
    ['CASH_WALK_IN', 'Cash walk in'],
    ['CREDIT_ACCOUNT', 'Credit account'],
    ['VAT_EXEMPT', 'VAT exempt'],
    ['POS_SALE', 'POS sale'],
    ['GRN', 'GRN'],
    ['COGS', 'COGS'],
    ['GRNI', 'GRNI'],
    ['OVER_90', 'Over 90'],
  ])('%s → %s', (code, label) => {
    expect(enumLabel(code)).toBe(label);
  });

  it('leaves anything that is not a code untouched', () => {
    expect(enumLabel('Mlimani Grocers')).toBe('Mlimani Grocers');
    expect(enumLabel('Already posted')).toBe('Already posted');
    expect(enumLabel('2026')).toBe('2026');
    expect(enumLabel(42)).toBe('42');
  });

  it('renders null and undefined as empty text', () => {
    expect(enumLabel(null)).toBe('');
    expect(enumLabel(undefined)).toBe('');
  });

  it('is exposed as a pipe', () => {
    expect(new EnumLabelPipe().transform('IN_TRANSIT')).toBe('In transit');
  });
});
