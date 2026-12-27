/** Line batch picker, batch trace and "Give a batch". */
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { assertA11y } from '../../../../../testing/a11y.helper';
import { AlertService } from '../../../../core/feedback/alert.service';
import { ProductService } from '../../products/product.service';
import { StockLocationService } from '../locations/stock-location.service';
import { BatchContextService } from './batch-context.service';
import { BatchTraceComponent } from './batch-trace.component';
import { GiveBatchComponent } from './give-batch.component';
import { LineBatchesComponent } from './line-batches.component';
import { BatchPick } from './stock-batch.model';

const CHOICES = {
  allowChoice: true, expiredAction: 'APPROVE', nearExpiryDays: 90, unbatchedQty: 3,
  batches: [{ uid: 'B1', lotNumber: 'LOT-1', expiryDate: '2027-01-01', qty: 4, expired: false, nearExpiry: true }],
};

function setup() {
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      {
        provide: BatchContextService,
        useValue: { company: () => of({ id: '10', uid: 'CO1' }), searchProducts: () => of([]), activeBranchUid: () => 'BR1' },
      },
      { provide: ProductService, useValue: { getByUid: () => of({ uid: 'P1', name: 'Panadol', code: 'P001' }) } },
      { provide: StockLocationService, useValue: { activeForBranch: () => of([{ uid: 'L1', name: 'Shop', code: 'S' }]) } },
      { provide: AlertService, useValue: { success: vi.fn() } },
    ],
  });
  return TestBed.inject(HttpTestingController);
}

describe('batch screens', () => {
  afterEach(() => TestBed.resetTestingModule());

  function picker(http: HttpTestingController) {
    const fixture = TestBed.createComponent(LineBatchesComponent);
    fixture.componentRef.setInput('fieldId', 'x');
    fixture.componentRef.setInput('product', 'Panadol');
    fixture.componentRef.setInput('productUid', 'P1');
    fixture.componentRef.setInput('quantity', 5);
    fixture.detectChanges();
    http.expectOne('/api/v1/stock-batches/choices?productUid=P1').flush(CHOICES);
    fixture.detectChanges();
    return fixture;
  }

  it('sends batches only when they add up to the line, with "no batch" as null', async () => {
    const fixture = picker(setup());
    const comp = fixture.componentInstance;
    let picked: BatchPick[] | undefined;
    comp.picked.subscribe((p) => (picked = p));

    comp.setQuantity(0, '4');
    comp.save();
    expect(picked).toBeUndefined();
    expect(comp.problem()).toContain('needs 5');

    comp.setQuantity(1, '1');
    comp.save();
    expect(picked).toEqual([{ lotNumber: 'LOT-1', quantity: '4' }, { lotNumber: null, quantity: '1' }]);
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 15_000);

  it('refuses more than a batch holds', () => {
    const fixture = picker(setup());
    fixture.componentInstance.setQuantity(0, '5');
    fixture.componentInstance.save();
    expect(fixture.componentInstance.problem()).toContain('has only 4');
  });

  it('traces the batch named in the address', async () => {
    const http = setup();
    const fixture = TestBed.createComponent(BatchTraceComponent);
    fixture.componentRef.setInput('productUid', 'P1');
    fixture.componentRef.setInput('lotNumber', 'LOT-1');
    fixture.detectChanges();
    http.expectOne('/api/v1/stock-batches/trace?productUid=P1&lotNumber=LOT-1').flush({
      product: { code: 'P001', name: 'Panadol' }, lotNumber: 'LOT-1', expiryDate: '2027-01-01',
      onHand: 2, received: 10, sold: 8,
      movements: [{
        occurredAt: '2026-12-01T08:00:00Z', type: 'SALE', documentType: 'SALES_INVOICE', documentUid: 'D1',
        documentNumber: 'INV-1', partyName: 'Asha', partyPhone: '0700000000', branchName: 'Main',
        locationName: 'Shop', quantity: -8,
      }],
    });
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('P001 Panadol');
    expect(text).toContain('Asha');
    await assertA11y(fixture);
  }, 15_000);

  it('will not give a batch to more stock than has none', async () => {
    const http = setup();
    const fixture = TestBed.createComponent(GiveBatchComponent);
    fixture.componentRef.setInput('companyId', '10');
    fixture.detectChanges();
    const comp = fixture.componentInstance;
    comp.onProduct('P1');
    comp.onLocation('L1');
    http.expectOne((r) => r.url === '/api/v1/stock-batches/choices').flush(CHOICES);
    comp.lotNumber.set('NEW');
    comp.quantity.set('4');
    comp.save();
    expect(comp.error()).toContain('Only 3');

    comp.quantity.set('3');
    comp.save();
    const req = http.expectOne('/api/v1/stock-batches/assign');
    expect(req.request.body).toEqual({
      productUid: 'P1', locationUid: 'L1', lotNumber: 'NEW', manufactureDate: null,
      expiryDate: null, quantity: '3', note: null,
    });
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 15_000);
});
