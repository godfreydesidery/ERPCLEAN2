import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { assertA11y } from '../../../../testing/a11y.helper';
import { alerts, answer, screenBed, textOf } from '../restaurant/service-screens.testing';
import { ControlledRegisterComponent } from './controlled-register.component';
import { expectPhoneSafe, paged } from './pharmacy.testing';
import { SalesToCheckComponent } from './sales-to-check.component';

const PRODUCT = {
  productId: '1', productUid: 'PR9', code: 'P-9', name: 'Morphine 10', genericName: 'Morphine', strength: '10 mg',
  dosageForm: 'Tablet', baseUnitName: 'Tablet', onHandQty: 90,
};
const ROW = {
  postedAt: '2026-12-02T06:00:00Z', locationUid: 'LOC1', locationName: 'Dispensary', lotNumber: 'A1',
  expiryDate: '2027-05-01', movementType: 'SALE', documentType: 'INVOICE', documentNumber: 'INV-1', quantity: -10,
  balance: 90, patientName: 'Neema Juma', prescriberName: 'Dr Asha', prescriberRegNo: 'MC-1',
  prescriptionNumber: 'RX-0001', customerName: null, dispensedByName: 'Juma', witnessedByName: 'Asha',
};
const REGISTER = {
  product: PRODUCT,
  rows: [ROW, { ...ROW, lotNumber: null, expiryDate: null, quantity: 5, balance: 5, documentNumber: 'GRN-2' }],
  balances: [{ locationUid: 'LOC1', locationName: 'Dispensary', lotNumber: 'A1', expiryDate: '2027-05-01', quantity: 90 }],
  waiting: [{ invoiceUid: 'IV9', invoiceNumber: 'INV-9', finalisedAt: '2026-12-26T06:00:00Z', qtyInBase: 2 }],
};

function open() {
  const http = screenBed(['PHARMACY.CONTROLLED.VIEW']);
  const fixture = TestBed.createComponent(ControlledRegisterComponent);
  fixture.detectChanges();
  answer(http, '/pharmacy/controlled/products', [PRODUCT]);
  answer(http, '/pharmacy/controlled/register', REGISTER);
  answer(http, '/pharmacy/controlled/checks', []);
  fixture.detectChanges();
  return { http, fixture, c: fixture.componentInstance };
}

describe('ControlledRegisterComponent (ADR-0087)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('keeps each batch apart with its balance and shows sales still waiting', async () => {
    const { fixture, c } = open();
    expect(c.blocks().map((b) => [b.title, b.balance, b.rows.length])).toEqual([
      ['Dispensary, batch A1, expires 01-May-2027', 90, 1],
      ['Dispensary, no batch', null, 1],
    ]);
    const text = textOf(fixture);
    expect(text).toContain('Sold but not yet taken from stock');
    expect(text).toContain('INV-9');
    expectPhoneSafe(fixture);
    await assertA11y(fixture);
  }, 20_000);

  it('prints one batch only', () => {
    vi.useFakeTimers();
    const { fixture, c } = open();
    const print = vi.fn(() => {
      fixture.detectChanges();
      expect(document.body.classList.contains('print-region')).toBe(true);
      const hidden = (fixture.nativeElement as HTMLElement).querySelectorAll('.print-area > section.no-print');
      expect(hidden.length).toBe(2); // the other batch and the shelf counts
    });
    window.print = print;
    c.print(c.blocks()[0].key);
    vi.runAllTimers();
    expect(print).toHaveBeenCalled();
    expect(document.body.classList.contains('print-region')).toBe(false);
    vi.useRealTimers();
  });

  it('records a count only after the second person signs', async () => {
    const { http, fixture, c } = open();
    c.startCount();
    http.expectOne((r) => r.url === '/api/v1/stock-locations/active').flush([{ uid: 'LOC2', name: 'Store' }]);
    fixture.detectChanges();
    await assertA11y(fixture);
    c.askWitness();
    expect(c.error()).toContain('batch');
    c.batch.set('LOC1|A1');
    c.askWitness();
    expect(c.error()).toContain('quantity');
    c.counted.set(88);
    c.askWitness();
    expect(c.signing()).toBe(true);
    http.expectNone((r) => r.method === 'POST');
    c.onWitness({ authoriserUid: 'U2', authoriserName: 'Asha' });
    expect(answer(http, '/pharmacy/controlled/checks', { difference: -2 }, 'POST').body).toEqual({
      productUid: 'PR9', locationUid: 'LOC1', lotNumber: 'A1', countedQty: 88, note: null, witnessUid: 'U2',
    });
    expect(alerts.success).toHaveBeenCalledWith('Count recorded', 'Difference: -2');
    answer(http, '/pharmacy/controlled/checks', []);
  }, 30_000);

  it('explains where the class is set when nothing is controlled', () => {
    const http = screenBed(['PHARMACY.CONTROLLED.VIEW']);
    const fixture = TestBed.createComponent(ControlledRegisterComponent);
    fixture.detectChanges();
    answer(http, '/pharmacy/controlled/products', []);
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('No medicine is marked as controlled');
  });
});

describe('SalesToCheckComponent (ADR-0087)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('starts with the sales without a prescription and can show all', async () => {
    const http = screenBed(['PHARMACY.PRESCRIPTION.VIEW']);
    const fixture = TestBed.createComponent(SalesToCheckComponent);
    fixture.detectChanges();
    const first = answer(http, '/pharmacy/dispenses', paged([
      { uid: 'D1', kind: 'DISPENSE', dispensedAt: '2026-12-26T06:00:00Z', invoiceUid: 'IV1', invoiceNumber: 'INV-1',
        productName: 'Amoxil', medicineClass: 'PRESCRIPTION', qtyInBase: 21, patientName: null, prescriptionUid: null,
        noPrescriptionReason: 'Regular patient', dispensedByName: 'Juma' },
    ]));
    fixture.detectChanges();
    expect(first.params.get('withoutPrescription')).toBe('true');
    expect(textOf(fixture)).toContain('Regular patient');
    // Without SALES.INVOICE.VIEW the sale number is text, not a link.
    expect((fixture.nativeElement as HTMLElement).querySelector('tbody a')).toBeNull();
    expectPhoneSafe(fixture);
    await assertA11y(fixture);

    fixture.componentInstance.withoutPrescription.set(false);
    fixture.componentInstance.load(0);
    expect(answer(http, '/pharmacy/dispenses', paged([])).params.get('withoutPrescription')).toBe('false');
  }, 20_000);
});
