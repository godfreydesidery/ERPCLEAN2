import { TestBed } from '@angular/core/testing';
import { assertA11y } from '../../../../testing/a11y.helper';
import { answer, screenBed, textOf } from '../restaurant/service-screens.testing';
import { MedicineCardComponent } from './medicine-card.component';
import { expectPhoneSafe } from './pharmacy.testing';

const MEDICINE = {
  productUid: 'PR1', productName: 'Amoxil 500', genericName: 'Amoxicillin', strength: '500 mg',
  dosageForm: 'Capsule', medicineClass: 'PRESCRIPTION', controlledSince: null, batchTracked: true,
};
const EQUAL = { productUid: 'PR2', name: 'Moxacil', code: 'P-2', inDateQty: 40, baseUnitName: 'Capsule' };

function open(permissions: string[], hasDetails = false) {
  const http = screenBed(permissions);
  const fixture = TestBed.createComponent(MedicineCardComponent);
  fixture.componentRef.setInput('productUid', 'PR1');
  fixture.componentRef.setInput('companyId', '10');
  fixture.componentRef.setInput('hasDetails', hasDetails);
  fixture.detectChanges();
  return { http, fixture, c: fixture.componentInstance };
}

describe('MedicineCardComponent (ADR-0087)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('shows nothing, and asks nothing, for an ordinary product and an ordinary user', () => {
    const { http, fixture } = open(['PRODUCT.VIEW']);
    expect(textOf(fixture).trim()).toBe('');
    http.expectNone(() => true);
  });

  it('is read-only for someone who may not set the class', () => {
    const { http, fixture } = open(['PRODUCT.VIEW'], true);
    answer(http, '/pharmacy/medicines/product/uid/PR1', MEDICINE);
    answer(http, '/pharmacy/medicines/product/uid/PR1/equals', []);
    fixture.detectChanges();
    expect(textOf(fixture)).not.toContain('Save medicine details');
  });

  it('saves the fields and lists the same medicine under other names', async () => {
    const { http, fixture, c } = open(['PHARMACY.MEDICINE.CLASSIFY']);
    answer(http, '/pharmacy/medicines/product/uid/PR1', MEDICINE);
    answer(http, '/pharmacy/medicines/product/uid/PR1/equals', [EQUAL]);
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Moxacil (P-2): 40 Capsule in date');
    expectPhoneSafe(fixture);
    await assertA11y(fixture);

    c.medicineClass.set('CONTROLLED');
    c.strength.set(' 250 mg ');
    c.save();
    const sent = answer(http, '/pharmacy/medicines/product/uid/PR1', {
      ...MEDICINE, medicineClass: 'CONTROLLED', controlledSince: '2026-12-26T06:00:00Z',
    }, 'PUT').body;
    expect(sent).toEqual({
      genericName: 'Amoxicillin', strength: '250 mg', dosageForm: 'Capsule', medicineClass: 'CONTROLLED',
    });
  }, 20_000);

  it('shows the server’s sentence when saving is refused', () => {
    const { http, fixture, c } = open(['PHARMACY.MEDICINE.CLASSIFY']);
    answer(http, '/pharmacy/medicines/product/uid/PR1', { ...MEDICINE, genericName: null });
    fixture.detectChanges();
    c.save();
    http.expectOne((r) => r.method === 'PUT').flush(
      { errors: ['This item has stock without a batch.'] },
      { status: 409, statusText: 'Conflict' },
    );
    expect(c.error()).toBe('This item has stock without a batch.');
  });
});
