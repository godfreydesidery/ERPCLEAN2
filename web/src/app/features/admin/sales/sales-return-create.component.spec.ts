/** SalesReturnCreateComponent — returning units delivered with an IMEI / serial number (ADR-0078). */
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { NEVER, of } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { SalesOrdersService } from './sales-orders.service';
import { SalesReturnCreateComponent } from './sales-return-create.component';

const LINE = {
  uid: 'DL1', id: '1', lineNo: 1, productId: '5', productCode: 'PH1', productName: 'Phone',
  unitName: 'PCS', qtyDelivered: '3', qtyDeliveredBase: '3', returnedQtyBase: '1', factorToBase: '1',
};
const SERIALS = [
  { serialNumber: 'A1', returned: true }, { serialNumber: 'A2', returned: false },
  { serialNumber: 'A3', returned: false },
];

function setup(line: Record<string, unknown>) {
  const createReturn = vi.fn(() => NEVER);
  TestBed.configureTestingModule({
    imports: [SalesReturnCreateComponent],
    providers: [
      provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
      { provide: SalesOrdersService, useValue: {
        getDeliveryByUid: vi.fn(() => of({ uid: 'D1', deliveryNumber: 'DN-1', status: 'CONFIRMED', lines: [line] })),
        listDeliveries: vi.fn(() => of({ rows: [], meta: {} })), createReturn } },
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1' })) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([])) } },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: SessionStore, useValue: { hasPermission: vi.fn(() => true), isAuthenticated: signal(true),
        user: signal(null), permissions: signal([]), activeBranchUid: signal(null) } },
    ],
  });
  const fixture = TestBed.createComponent(SalesReturnCreateComponent);
  fixture.componentRef.setInput('deliveryUid', 'D1');
  fixture.detectChanges();
  return { fixture, comp: fixture.componentInstance, createReturn, el: fixture.nativeElement as HTMLElement };
}

describe('SalesReturnCreateComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('offers the units still out, and returns the ticked ones', () => {
    const { comp, createReturn, el } = setup({ ...LINE, serials: SERIALS });
    const boxes = Array.from(el.querySelectorAll<HTMLInputElement>('fieldset input[type=checkbox]'));
    expect(boxes).toHaveLength(2);
    boxes[1].click();
    comp.submit();
    expect(createReturn).toHaveBeenCalledWith(expect.objectContaining({
      lines: [{ deliveryLineUid: 'DL1', qtyReturned: '1', serialNumbers: ['A3'] }] }));
  });

  it('keeps the quantity box, and the same request, for an item that is not tracked', () => {
    const { comp, createReturn, el } = setup(LINE);
    expect(el.querySelector('fieldset input[type=checkbox]')).toBeNull();
    comp.lineEntries.update((es) => es.map((e) => ({ ...e, qtyInput: '2' })));
    comp.submit();
    expect(createReturn).toHaveBeenCalledWith(expect.objectContaining({
      lines: [{ deliveryLineUid: 'DL1', qtyReturned: '2' }] }));
  });

  it('has no axe violations with the tick list on screen', async () => {
    await assertA11y(setup({ ...LINE, serials: SERIALS }).fixture);
  }, 20_000);
});
