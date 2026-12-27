import { expect } from 'vitest';
import { PatientDto, PrescriptionDto } from './pharmacy.model';

/** Sample data the pharmacy specs share. */
export const PATIENT: PatientDto = {
  id: '5', uid: 'PT1', fullName: 'Neema Juma', phone: '0700000000', birthDate: '1990-03-04', status: 'ACTIVE',
};

export const PRESCRIPTION: PrescriptionDto = {
  id: '9', uid: 'RX1', prescriptionNumber: 'RX-0001', paperNumber: 'P-7', status: 'ACTIVE', cancelReason: null,
  patientUid: 'PT1', patientName: 'Neema Juma', prescriberName: 'Dr Asha', prescriberRegNo: 'MC-1',
  facilityName: 'Town Clinic', prescribedOn: '2026-12-20', validUntil: null, repeatsAllowed: 1,
  repeatIntervalDays: 30, editable: true, createdAt: '2026-12-20T08:00:00Z',
  lines: [
    {
      uid: 'L1', lineNo: 1, productId: '100', productUid: 'PR1', productName: 'Amoxil 500', genericName: 'Amoxicillin',
      strength: '500 mg', dosageForm: 'Capsule', medicineClass: 'PRESCRIPTION', directions: '1 three times a day',
      qtyInBase: 21, baseUnitName: 'Capsule', allowEqual: true, allowedQty: 42, dispensedQty: 21,
      remainingQty: 21, availableNowQty: 0, nextSupplyFrom: '2027-01-19',
    },
  ],
};

export function paged<T>(data: T[]) {
  return { data, meta: { page: 0, size: 20, totalElements: data.length, totalPages: 1, hasNext: false } };
}

/**
 * Phone width. jsdom has no layout, so this checks what keeps a screen inside a narrow one: every
 * table scrolls inside its own wrapper, and no grid column keeps, on the narrowest screens, a width
 * other than full or half (`col-sm-*` and `col-md-*` alone are full width there).
 */
export function expectPhoneSafe(fixture: { nativeElement: unknown }): void {
  const el = fixture.nativeElement as HTMLElement;
  for (const table of Array.from(el.querySelectorAll('table'))) {
    expect(table.closest('.erp-table-wrap'), 'table without a scroll wrapper').not.toBeNull();
  }
  for (const column of Array.from(el.querySelectorAll('.row > [class*="col-"]'))) {
    const classes = Array.from(column.classList);
    const narrow = classes.filter((c) => c === 'col' || /^col-\d+$/.test(c));
    expect(narrow.every((c) => c === 'col-12' || c === 'col-6'), `column ${classes.join(' ')} on a phone`).toBe(true);
  }
}
