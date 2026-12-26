/** ADR-0083 on a new delivery: chosen batches and the manager approval for expired stock. */
import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { ProductService } from '../products/product.service';
import { StockBatchService } from '../stock/batches/stock-batch.service';
import { DeliveryCreateComponent } from './delivery-create.component';
import { SalesOrdersService } from './sales-orders.service';

const LINE = {
  uid: 'SOL1', lineNo: 1, productId: '7', productCode: 'P002', productName: 'Panadol',
  unitName: 'Each', qtyOrdered: '5', qtyOrderedBase: '5', openQtyBase: '5',
};

describe('DeliveryCreateComponent — batches', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('sends the chosen batches and resends with the approver', async () => {
    const createDelivery = vi
      .fn()
      .mockImplementationOnce(() =>
        throwError(() => new HttpErrorResponse({
          status: 409, error: { errors: ['Batch LOT-1 of Panadol has expired.'] },
        })),
      )
      .mockReturnValue(of({ uid: 'D1', deliveryNumber: 'DN-1' }));
    TestBed.configureTestingModule({
      imports: [DeliveryCreateComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: { get: () => 'SO1' } } } },
        {
          provide: SalesOrdersService,
          useValue: {
            getOrderByUid: () => of({ uid: 'SO1', companyId: '10', orderNumber: 'SO-1', currency: 'TZS' }),
            listOrderLines: () => of([LINE]),
            createDelivery,
          },
        },
        { provide: ProductService, useValue: { list: () => of({ rows: [{ id: '7', uid: 'P7' }] }) } },
        {
          provide: StockBatchService,
          useValue: {
            choices: () => of({ allowChoice: true, expiredAction: 'APPROVE', nearExpiryDays: 90, unbatchedQty: 0, batches: [] }),
          },
        },
        { provide: AlertService, useValue: { success: vi.fn() } },
        { provide: SessionStore, useValue: { hasPermission: () => true, user: signal(null) } },
      ],
    });
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const fixture = TestBed.createComponent(DeliveryCreateComponent);
    fixture.detectChanges();
    const comp = fixture.componentInstance;
    comp.deliveryDate.set('2026-12-26');
    comp.setBatches(0, [{ lotNumber: 'LOT-1', quantity: '5' }]);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('LOT-1: 5');
    await assertA11y(fixture);

    comp.submit();
    expect(comp.expiredPrompt()?.message).toContain('has expired');
    comp.onExpiredApproved({ authoriserUid: 'MGR', authoriserName: 'Asha' });

    expect(createDelivery.mock.calls[1][0].lines[0]).toEqual({
      salesOrderLineUid: 'SOL1',
      qtyDelivered: '5',
      batches: [{ lotNumber: 'LOT-1', quantity: '5' }],
      expiredAuthorisedByUid: 'MGR',
    });
  }, 15_000);
});
