import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { assertA11y } from '../../../../../testing/a11y.helper';
import { SessionStore } from '../../../../core/auth/session.store';
import { AlertService } from '../../../../core/feedback/alert.service';
import { ConfirmService } from '../../../../core/feedback/confirm.service';
import { SupplierService } from '../../parties/supplier.service';
import { BatchContextService } from '../batches/batch-context.service';
import { StockLocationService } from '../locations/stock-location.service';
import { WriteOffDetailComponent } from './write-off-detail.component';
import { WriteOffEditComponent } from './write-off-edit.component';
import { WriteOffListComponent } from './write-off-list.component';
import { WriteOffDto } from './write-off.model';

const DOC: WriteOffDto = {
  uid: 'W1', number: 'WO-1', status: 'SUBMITTED', reason: 'EXPIRY', note: null, branchName: 'Main',
  locationUid: 'L1', locationName: 'Shop', createdAt: '2026-12-01T08:00:00Z', createdByName: 'Juma',
  submittedByName: 'Juma', submittedByMe: false, decidedByName: null, decidedAt: null, decisionNote: null,
  claimSupplierUid: null, claimSupplierName: null, claimStatus: 'NONE', claimReference: null, totalValue: 500,
  lines: [{
    uid: 'WL1', productUid: 'P1', productCode: 'P001', productName: 'Panadol', unitName: 'Each',
    batchUid: null, lotNumber: null, expiryDate: null, quantity: 2, unitCost: 250, value: 500,
  }],
};

const KITCHEN_LACKS = ['INVENTORY.EXPIRY.VIEW', 'STOCK.LOCATION.VIEW', 'STOCK.VAN_RECON.MANAGE'];
const isList = (r: { method: string; url: string }) => r.method === 'GET' && r.url === '/api/v1/stock-write-offs';
const confirm = vi.fn(() => Promise.resolve(true));

const activeForBranch = vi.fn(() => of([{ uid: 'L1', name: 'Shop', code: 'S' }]));

/** `without` = the permissions this person does not have. */
function setup(without: readonly string[] = []) {
  activeForBranch.mockClear();
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      {
        provide: BatchContextService,
        useValue: { company: () => of({ id: '10', uid: 'CO1' }), searchProducts: () => of([]), activeBranchUid: () => 'BR1' },
      },
      { provide: StockLocationService, useValue: { activeForBranch } },
      { provide: SupplierService, useValue: {} },
      { provide: ConfirmService, useValue: { confirm } },
      { provide: AlertService, useValue: { success: vi.fn() } },
      { provide: SessionStore, useValue: { hasPermission: (code: string) => !without.includes(code), user: signal({ displayName: 'Asha', username: 'x' }) } },
    ],
  });
  return TestBed.inject(HttpTestingController);
}

function detail(http: HttpTestingController, doc: WriteOffDto) {
  const fixture = TestBed.createComponent(WriteOffDetailComponent);
  fixture.componentRef.setInput('uid', 'W1');
  fixture.detectChanges();
  http.expectOne('/api/v1/stock-write-offs/uid/W1').flush(doc);
  fixture.detectChanges();
  return fixture;
}

describe('stock write-offs', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('does not offer approval to the person who submitted', () => {
    const fixture = detail(setup(), { ...DOC, submittedByMe: true });
    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('Approve');
  });

  it('approves with a note after confirming', async () => {
    const http = setup();
    const fixture = detail(http, DOC);
    await assertA11y(fixture);
    fixture.componentInstance.decisionNote.set('Checked');
    fixture.componentInstance.approve();
    await Promise.resolve();
    expect(confirm).toHaveBeenCalled();
    expect(http.expectOne('/api/v1/stock-write-offs/uid/W1/approve').request.body).toEqual({ note: 'Checked' });
  }, 15_000);

  it('needs a supplier before a claim is opened', async () => {
    const http = setup();
    const fixture = detail(http, { ...DOC, status: 'POSTED' });
    fixture.componentInstance.claimStatus.set('OPEN');
    fixture.componentInstance.saveClaim();
    http.expectNone('/api/v1/stock-write-offs/uid/W1/claim');
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 15_000);

  it('saves a new draft with "no batch" as null', async () => {
    const http = setup();
    const fixture = TestBed.createComponent(WriteOffEditComponent);
    fixture.detectChanges();
    const comp = fixture.componentInstance;
    comp.onLocation('L1');
    const key = comp.lines()[0].key;
    comp.onProduct(key, 'P1');
    http.expectOne('/api/v1/stock-batches/choices?productUid=P1&locationUid=L1').flush({
      allowChoice: false, expiredAction: 'APPROVE', nearExpiryDays: 90, unbatchedQty: 5, batches: [],
    });
    comp.patch(key, { quantity: '2' });
    fixture.detectChanges();
    await assertA11y(fixture);
    comp.save();
    expect(http.expectOne('/api/v1/stock-write-offs').request.body).toEqual({
      locationUid: 'L1', reason: 'EXPIRY', note: null,
      lines: [{ productUid: 'P1', batchUid: null, quantity: '2' }],
    });
  }, 15_000);

  it('sends a kitchen entry for approval at once, and changes the same draft on a retry', async () => {
    const http = setup(KITCHEN_LACKS);
    const fixture = TestBed.createComponent(WriteOffEditComponent);
    fixture.componentRef.setInput('kitchen', true);
    fixture.detectChanges();
    const comp = fixture.componentInstance;
    expect(comp.reasons().map((r) => r.value)).toEqual(['WASTE', 'STAFF_MEAL']);
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('You can choose a dish');
    expect(activeForBranch).not.toHaveBeenCalled();
    expect(page.querySelector('#woLocation')).toBeNull();
    expect(comp.error()).toBeNull();
    http.expectOne(isList).flush({ data: [], errors: [] });
    const key = comp.lines()[0].key;
    comp.onProduct(key, 'DISH1');
    comp.patch(key, { quantity: '2' });
    fixture.detectChanges();
    await assertA11y(fixture);

    comp.save();
    const created = http.expectOne('/api/v1/stock-write-offs');
    expect(created.request.body).toStrictEqual({
      reason: 'WASTE', note: null, lines: [{ productUid: 'DISH1', batchUid: null, quantity: '2' }],
    });
    created.flush({ ...DOC, status: 'DRAFT', reason: 'WASTE' });
    http.expectOne('/api/v1/stock-write-offs/uid/W1/submit').flush({}, { status: 500, statusText: 'x' });
    expect(comp.error()).toContain('Could not send it');

    comp.save();
    const again = http.expectOne('/api/v1/stock-write-offs/uid/W1');
    expect(again.request.method).toBe('PUT');
    again.flush({ ...DOC, status: 'DRAFT' });
    http.expectOne('/api/v1/stock-write-offs/uid/W1/submit').flush({});
    expect(comp.lines()).toHaveLength(1);
    expect(comp.lines()[0].productUid).toBe('');
    fixture.detectChanges();
    http.expectOne((r) => isList(r) && r.params.get('size') === '10')
      .flush({ data: [{ ...DOC, reason: 'WASTE', status: 'REJECTED', decisionNote: 'Count again' }], errors: [] });
    fixture.detectChanges();
    expect(page.textContent).toContain('My recent entries');
    expect(page.textContent).toContain('WO-1');
    expect(page.textContent).toContain('Rejected');
    expect(page.textContent).toContain('Count again');
    await assertA11y(fixture);
  }, 20_000);

  it('keeps the location for a manager in the kitchen, and lists only their own entries', () => {
    const http = setup();
    const fixture = TestBed.createComponent(WriteOffEditComponent);
    fixture.componentRef.setInput('kitchen', true);
    fixture.detectChanges();
    http.expectOne(isList).flush({
      data: [{ ...DOC, submittedByMe: true }, { ...DOC, uid: 'W2', number: 'WO-2' }], errors: [],
    });
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    expect(page.querySelector('#woLocation')).not.toBeNull();
    expect(page.textContent).toContain('WO-1');
    expect(page.textContent).not.toContain('WO-2');
  });

  it('saves a draft without a location for someone who cannot read the locations', () => {
    const http = setup(KITCHEN_LACKS);
    const fixture = TestBed.createComponent(WriteOffEditComponent);
    fixture.detectChanges();
    const comp = fixture.componentInstance;
    const key = comp.lines()[0].key;
    comp.onProduct(key, 'P1');
    comp.patch(key, { quantity: '1' });
    comp.save();
    expect(comp.error()).toBeNull();
    expect(Object.keys(http.expectOne('/api/v1/stock-write-offs').request.body as object)).not.toContain('locationUid');
    http.expectNone(isList);
  });

  it('says when the person’s own entries could not be read', () => {
    const http = setup(KITCHEN_LACKS);
    const fixture = TestBed.createComponent(WriteOffEditComponent);
    fixture.componentRef.setInput('kitchen', true);
    fixture.detectChanges();
    http.expectOne(isList).flush({}, { status: 500, statusText: 'x' });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Could not load your entries');
  });

  it('does not ask for the summary when the person sees only their own write-offs', () => {
    const http = setup(KITCHEN_LACKS);
    TestBed.createComponent(WriteOffListComponent).detectChanges();
    http.expectOne(isList);
    http.expectNone('/api/v1/stock-write-offs/summary');
  });

  it('lists write-offs and the summary by reason', async () => {
    const http = setup();
    const fixture = TestBed.createComponent(WriteOffListComponent);
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/stock-write-offs').flush({ data: [DOC], errors: [] });
    http.expectOne('/api/v1/stock-write-offs/summary')
      .flush([{ reason: 'EXPIRY', documents: 1, quantity: 2, value: null }]);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('WO-1');
    await assertA11y(fixture);
  }, 15_000);
});
