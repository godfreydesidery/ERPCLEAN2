import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { vi } from 'vitest';
import { assertA11y } from '../../../../testing/a11y.helper';
import { answer, screenBed, textOf } from '../restaurant/service-screens.testing';
import { PATIENT, PRESCRIPTION, expectPhoneSafe, paged } from './pharmacy.testing';
import { PrescriptionDetailComponent } from './prescription-detail.component';
import { PrescriptionFormComponent } from './prescription-form.component';
import { PrescriptionListComponent } from './prescription-list.component';

const VIEW = 'PHARMACY.PRESCRIPTION.VIEW';
const RECORD = 'PHARMACY.PRESCRIPTION.RECORD';

describe('Prescription screens (ADR-0087)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('lists prescriptions and searches them', async () => {
    const http = screenBed([VIEW]);
    const fixture = TestBed.createComponent(PrescriptionListComponent);
    fixture.detectChanges();
    const first = answer(http, '/pharmacy/prescriptions', paged([PRESCRIPTION]));
    fixture.detectChanges();
    expect(first.params.get('companyId')).toBe('10');
    expect(textOf(fixture)).toContain('RX-0001');
    expect(textOf(fixture)).not.toContain('New prescription');
    expectPhoneSafe(fixture);
    await assertA11y(fixture);

    fixture.componentInstance.q.set(' neema ');
    fixture.componentInstance.load(0);
    expect(answer(http, '/pharmacy/prescriptions', paged([])).params.get('q')).toBe('neema');
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Nothing matches your search');
  }, 20_000);

  it('records a new prescription and adds the patient on the way', async () => {
    const http = screenBed([VIEW, RECORD]);
    const fixture = TestBed.createComponent(PrescriptionFormComponent);
    fixture.componentRef.setInput('companyId', '10');
    fixture.detectChanges();
    const c = fixture.componentInstance;
    expectPhoneSafe(fixture);
    await assertA11y(fixture);

    c.save();
    expect(c.error()).toBe('Choose the patient.');
    c.newPatient.set(true);
    fixture.detectChanges();
    await assertA11y(fixture);
    c.newName.set('Neema Juma');
    c.prescriberName.set('Dr Asha');
    c.prescribedOn.set('2026-12-20');
    c.validUntil.set('2026-12-01');
    c.save();
    expect(c.error()).toContain('Valid until');
    c.validUntil.set('');
    c.save();
    expect(c.error()).toContain('item');
    c.patchLine(c.lines()[0].key, { productUid: 'PR1', qty: '21', directions: ' twice ' });
    c.repeats.set('1');
    c.interval.set('30');
    let saved = '';
    c.saved.subscribe((rx) => (saved = rx.uid));
    c.save();
    expect(answer(http, '/pharmacy/patients', PATIENT, 'POST').body).toEqual({
      companyId: '10', fullName: 'Neema Juma', phone: null, birthDate: null, status: 'ACTIVE',
    });
    expect(answer(http, '/pharmacy/prescriptions', PRESCRIPTION, 'POST').body).toEqual({
      companyId: '10', patientUid: 'PT1', paperNumber: null, prescriberName: 'Dr Asha', prescriberRegNo: null,
      facilityName: null, prescribedOn: '2026-12-20', validUntil: null, repeatsAllowed: 1, repeatIntervalDays: 30,
      lines: [{ productUid: 'PR1', directions: 'twice', qtyInBase: 21, allowEqual: true }],
    });
    expect(saved).toBe('RX1');
  }, 30_000);

  it('W21: marks every missing field when saved empty', async () => {
    screenBed([VIEW, RECORD]);
    const fixture = TestBed.createComponent(PrescriptionFormComponent);
    fixture.componentRef.setInput('companyId', '10');
    fixture.detectChanges();
    const form = (fixture.nativeElement as HTMLElement).querySelector('form')!;
    const wanted = [...form.querySelectorAll<HTMLInputElement>('input, select, textarea')].filter(
      (c) => !c.disabled && (c.required || c.getAttribute('aria-required') === 'true') && !c.value.trim(),
    );
    expect(wanted.length).toBeGreaterThan(1);

    form.dispatchEvent(new Event('submit', { cancelable: true }));

    expect(wanted.every((c) => c.getAttribute('aria-invalid') === 'true')).toBe(true);
    expect(form.querySelectorAll('.invalid-feedback').length).toBe(wanted.length);
  });

  it('changes one with its patient and items filled in', async () => {
    const http = screenBed([VIEW, RECORD]);
    const fixture = TestBed.createComponent(PrescriptionFormComponent);
    fixture.componentRef.setInput('companyId', '10');
    fixture.componentRef.setInput('prescription', PRESCRIPTION);
    fixture.detectChanges();
    await fixture.whenStable(); // ngModel writes the pickers a tick later
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Neema Juma');
    expect(textOf(fixture)).toContain('Amoxil 500');
    fixture.componentInstance.save();
    const sent = answer(http, '/pharmacy/prescriptions/uid/RX1', PRESCRIPTION, 'PUT').body as { lines: unknown[] };
    expect(sent.lines).toEqual([
      { productUid: 'PR1', directions: '1 three times a day', qtyInBase: 21, allowEqual: true },
    ]);
  });

  it('searches items by generic name too', () => {
    const http = screenBed([VIEW, RECORD]);
    const fixture = TestBed.createComponent(PrescriptionFormComponent);
    fixture.componentRef.setInput('companyId', '10');
    fixture.detectChanges();
    const c = fixture.componentInstance;
    let labels: string[] = [];
    c.searchItems('amox').subscribe((rows) => (labels = rows.map((r) => `${r.label}|${r.hint}`)));
    const req = answer(http, '/products', paged([
      { uid: 'PR1', name: 'Amoxil', code: 'P-1', status: 'ACTIVE', baseUnitName: 'Capsule',
        medicine: { genericName: 'Amoxicillin', strength: '500 mg', dosageForm: null, medicineClass: 'PRESCRIPTION' } },
    ]));
    expect(req.params.get('includeGeneric')).toBe('true');
    expect(labels).toEqual(['Amoxil|Amoxicillin 500 mg']);
    expect(c.unitName('PR1')).toBe('Capsule');
  });

  function detail(permissions: string[], rx = PRESCRIPTION) {
    const http = screenBed(permissions);
    const fixture = TestBed.createComponent(PrescriptionDetailComponent);
    fixture.componentRef.setInput('uid', 'RX1');
    fixture.detectChanges();
    answer(http, '/pharmacy/prescriptions/uid/RX1', rx);
    fixture.detectChanges();
    return { http, fixture, c: fixture.componentInstance };
  }

  it('shows what is left and when the next repeat is due, then cancels with a reason', async () => {
    const { http, fixture, c } = detail([VIEW, RECORD]);
    const text = textOf(fixture);
    expect(text).toContain('Next from 19-Jan-2027');
    expect(text).toContain('Change');
    expectPhoneSafe(fixture);
    await assertA11y(fixture);

    c.startCancel();
    fixture.detectChanges();
    await assertA11y(fixture);
    c.cancel();
    expect(c.error()).toBe('Give a reason.');
    c.reason.set('Written twice');
    c.cancel();
    expect(
      answer(http, '/pharmacy/prescriptions/uid/RX1/cancel', { ...PRESCRIPTION, status: 'CANCELLED', cancelReason: 'Written twice' }, 'POST').body,
    ).toEqual({ reason: 'Written twice' });
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Cancelled: Written twice');
  }, 20_000);

  it('offers no change once something was given, and nothing to a viewer', () => {
    const { fixture } = detail([VIEW, RECORD], { ...PRESCRIPTION, editable: false });
    const buttons = () => Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button')).map((b) => b.textContent?.trim());
    expect(buttons()).toEqual(['Cancel prescription']);
    TestBed.resetTestingModule();
    const viewer = detail([VIEW]);
    expect((viewer.fixture.nativeElement as HTMLElement).querySelectorAll('button').length).toBe(0);
  });

  it('opens a saved prescription', () => {
    const http = screenBed([VIEW, RECORD]);
    const fixture = TestBed.createComponent(PrescriptionListComponent);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fixture.detectChanges();
    answer(http, '/pharmacy/prescriptions', paged([]));
    fixture.componentInstance.onSaved(PRESCRIPTION);
    expect(navigate).toHaveBeenCalledWith(['/admin/pharmacy/prescriptions/uid', 'RX1']);
  });
});
