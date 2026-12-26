/** Batch fields on the adjust, opening and transfer forms: lot-tracked products only. */
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { assertA11y } from '../../../../../testing/a11y.helper';
import { SessionStore } from '../../../../core/auth/session.store';
import { AlertService } from '../../../../core/feedback/alert.service';
import { BranchService } from '../../branch/branch.service';
import { CompanyService } from '../../company/company.service';
import { OrganisationService } from '../../organisation/organisation.service';
import { ProductService } from '../../products/product.service';
import { StockListComponent } from '../stock-list.component';
import { StockTransferCreateComponent } from '../transfer/stock-transfer-create.component';
import { BatchFieldsComponent } from './batch-fields.component';

const PRODUCT = { uid: 'P1', id: '5', code: 'PAN', name: 'Panadol', status: 'ACTIVE', lotTracked: true };

function setup() {
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: OrganisationService, useValue: { current: () => of({ uid: 'ORG1' }) } },
      { provide: CompanyService, useValue: { list: () => of([{ uid: 'CO1', id: '10', name: 'Main' }]) } },
      { provide: BranchService, useValue: { list: () => of([]) } },
      {
        provide: ProductService,
        useValue: {
          list: () => of({ rows: [PRODUCT], meta: {} }),
          listProductUnits: () => of([]),
          listBulkPacks: () => of([]),
        },
      },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: SessionStore, useValue: { hasPermission: () => true, user: signal(null), activeBranchUid: signal(null) } },
    ],
  });
  return TestBed.inject(HttpTestingController);
}

describe('batch on stock forms', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('sends batch and expiry with an adjustment of a lot-tracked product', () => {
    const http = setup();
    const comp = TestBed.createComponent(StockListComponent).componentInstance;
    comp.selectedCompanyId.set('10');
    comp.selectAdjustProduct(PRODUCT as never);
    expect(comp.adjustLotTracked()).toBe(true);
    http.match((r) => r.url.includes('adjustments/reasons')).forEach((r) => {
      if (!r.cancelled) r.flush([{ code: 'COUNT_CORRECTION', allowIncrease: true, allowDecrease: true }]);
    });
    comp.adjustQty.set('2');
    comp.adjustExpiry.set('2027-05-01');
    comp.submitAdjust();
    expect(comp.adjustError()).toContain('batch number');

    comp.adjustLot.set('LOT-9');
    comp.submitAdjust();
    const body = http.expectOne((r) => r.method === 'POST' && r.url.includes('adjust')).request.body;
    expect(body.lotNumber).toBe('LOT-9');
    expect(body.expiryDate).toBe('2027-05-01');
  });

  it('keeps the adjust form unchanged for other products', () => {
    setup();
    const comp = TestBed.createComponent(StockListComponent).componentInstance;
    comp.selectAdjustProduct({ ...PRODUCT, lotTracked: false } as never);
    expect(comp.adjustLotTracked()).toBe(false);
  });

  it('offers the source location batches on a transfer line and refuses a repeat without batches', () => {
    const http = setup();
    const fixture = TestBed.createComponent(StockTransferCreateComponent);
    const comp = fixture.componentInstance;
    comp.onSourceLocationChange('L1');
    comp.updateLineProduct(0, 'P1');
    http.expectOne('/api/v1/stock-batches/choices?productUid=P1&locationUid=L1').flush({
      allowChoice: false, expiredAction: 'APPROVE', nearExpiryDays: 90, unbatchedQty: 0,
      batches: [{ uid: 'B1', lotNumber: 'LOT-1', expiryDate: null, qty: 4, expired: false, nearExpiry: false }],
    });
    expect(comp.lines()[0].batches.length).toBe(1);

    comp.sourceBranchUid.set('BR1');
    comp.destBranchUid.set('BR2');
    comp.destLocationUid.set('L2');
    comp.transferDate.set('2026-12-26');
    comp.addLine();
    comp.updateLineProduct(1, 'P1');
    comp.updateLineQty(0, 1);
    comp.updateLineQty(1, 1);
    comp.updateLineBatch(0, 'LOT-1');
    comp.submit();
    expect(comp.formError()).toContain('different batch');
  });

  it('labels the batch fields', async () => {
    setup();
    const fixture = TestBed.createComponent(BatchFieldsComponent);
    fixture.componentRef.setInput('fieldId', 'x');
    await assertA11y(fixture);
  }, 15_000);
});
