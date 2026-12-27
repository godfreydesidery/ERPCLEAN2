import { TestBed } from '@angular/core/testing';
import { assertA11y } from '../../../../testing/a11y.helper';
import { answer, screenBed, textOf } from '../restaurant/service-screens.testing';
import { PatientHistoryComponent } from './patient-history.component';
import { PatientListComponent } from './patient-list.component';
import { PATIENT, PRESCRIPTION, expectPhoneSafe, paged } from './pharmacy.testing';

const VIEW = 'PHARMACY.PRESCRIPTION.VIEW';
const RECORD = 'PHARMACY.PRESCRIPTION.RECORD';

describe('Patient screens (ADR-0087)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('finds, adds and changes a patient', async () => {
    const http = screenBed([VIEW, RECORD]);
    const fixture = TestBed.createComponent(PatientListComponent);
    fixture.detectChanges();
    answer(http, '/pharmacy/patients', paged([PATIENT]));
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Neema Juma');
    expectPhoneSafe(fixture);
    await assertA11y(fixture);

    const c = fixture.componentInstance;
    c.add();
    fixture.detectChanges();
    await assertA11y(fixture);
    c.save();
    expect(c.error()).toContain('name');
    c.edit(PATIENT);
    c.phone.set('0711000000');
    c.save();
    expect(answer(http, '/pharmacy/patients/uid/PT1', PATIENT, 'PUT').body).toEqual({
      companyId: '10', fullName: 'Neema Juma', phone: '0711000000', birthDate: '1990-03-04', status: 'ACTIVE',
    });
    expect(c.formOpen()).toBe(false);
    answer(http, '/pharmacy/patients', paged([PATIENT]));
  }, 30_000);

  it('shows the history, including a supply without a prescription', async () => {
    const http = screenBed([VIEW]);
    const fixture = TestBed.createComponent(PatientHistoryComponent);
    fixture.componentRef.setInput('uid', 'PT1');
    fixture.detectChanges();
    answer(http, '/pharmacy/patients/uid/PT1/history', {
      patient: PATIENT,
      prescriptions: [PRESCRIPTION],
      dispenses: [
        {
          uid: 'D1', kind: 'DISPENSE', dispensedAt: '2026-12-26T06:00:00Z', invoiceNumber: 'INV-1', productName: 'Amoxil 500',
          qtyInBase: 21, prescriptionNumber: null, noPrescriptionReason: 'Regular patient', authorisedByName: 'Asha',
          dispensedByName: 'Juma',
        },
      ],
    });
    fixture.detectChanges();
    const text = textOf(fixture);
    expect(text).toContain('Amoxil 500: 21 of 42 left');
    expect(text).toContain('Regular patient, allowed by Asha');
    expectPhoneSafe(fixture);
    await assertA11y(fixture);
    http.verify(); // one history request: each one is written to the audit log
  }, 20_000);

  it('says so when the history may not be read', () => {
    const http = screenBed([VIEW]);
    const fixture = TestBed.createComponent(PatientHistoryComponent);
    fixture.componentRef.setInput('uid', 'PT1');
    fixture.detectChanges();
    http.expectOne((r) => r.url.endsWith('/history')).flush({}, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('permission');
  });
});
