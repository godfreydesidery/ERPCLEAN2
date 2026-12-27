/** ADR-0083 on the draft invoice: choosing batches and the manager approval for expired stock. */
import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { DocumentsService } from '../documents/documents.service';
import { ProductService } from '../products/product.service';
import { StockBatchService } from '../stock/batches/stock-batch.service';
import { SalesInvoiceDetailComponent } from './sales-invoice-detail.component';
import { SalesService } from './sales.service';

const INVOICE = {
  uid: 'INV1', id: '1', companyId: '10', branchId: '1', invoiceNumber: null, status: 'DRAFT',
  currency: 'TZS', netTotalAmount: '0', vatTotalAmount: '0', grossTotalAmount: '0',
};
const LINE = {
  id: '1', uid: 'LN1', productId: '7', productCode: 'P002', productName: 'Panadol', unitName: 'Each',
  quantity: '10', qtyInBase: '10', requestedQuantity: 10, listPriceAmount: '100', unitPriceAmount: '100',
  vatStatus: 'STANDARD', vatRate: '0.18', netAmount: '1000', vatAmount: '180', grossAmount: '1180',
  batches: [{ lotNumber: 'LOT-1', expiryDate: '2026-01-01', quantity: 10, expired: true }],
};
const EXPIRED = () =>
  throwError(() => new HttpErrorResponse({
    status: 409, error: { errors: ['Batch LOT-1 of Panadol has expired.'] },
  }));

async function make(expiredAction: 'APPROVE' | 'BLOCK' = 'APPROVE') {
  const sales = {
    getByUid: vi.fn(() => of(INVOICE)),
    listLines: vi.fn(() => of([LINE])),
    listPayments: vi.fn(() => of([])),
    finalise: vi.fn().mockImplementationOnce(EXPIRED).mockReturnValue(of(undefined)),
    setLineBatches: vi.fn(() => of(LINE)),
    getFiscalReceipt: vi.fn(() => of(null)),
  };
  TestBed.configureTestingModule({
    imports: [SalesInvoiceDetailComponent],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: SalesService, useValue: sales },
      { provide: ProductService, useValue: { list: () => of({ rows: [{ id: '7', uid: 'P7' }] }) } },
      { provide: DocumentsService, useValue: {} },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      {
        provide: StockBatchService,
        useValue: {
          choices: () => of({
            allowChoice: true, expiredAction, nearExpiryDays: 90, unbatchedQty: 0,
            batches: [{ uid: 'B1', lotNumber: 'LOT-1', expiryDate: '2026-01-01', qty: 20, expired: true, nearExpiry: false }],
          }),
        },
      },
      {
        provide: SessionStore,
        useValue: { hasPermission: () => true, user: signal(null), activeBranchUid: signal(null) },
      },
    ],
  });
  const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
  fixture.componentRef.setInput('uid', 'INV1');
  fixture.detectChanges();
  await fixture.whenStable();
  fixture.detectChanges();
  return { fixture, comp: fixture.componentInstance, sales };
}

describe('SalesInvoiceDetailComponent — batches', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('saves the chosen batches on the line', async () => {
    const { fixture, comp, sales } = await make();
    comp.startBatches(LINE as never);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Use these batches');
    await assertA11y(fixture);
    comp.saveBatches(LINE as never, []);
    expect(sales.setLineBatches).toHaveBeenCalledWith('INV1', 'LN1', {
      batches: [], expiredAuthorisedByUid: undefined,
    });
  }, 15_000);

  it('asks a supervisor when finalise is refused for expired stock, then finalises', async () => {
    const { comp, sales } = await make();
    await comp.finalise();
    expect(comp.expiredPrompt()?.message).toContain('has expired');

    comp.onExpiredApproved({ authoriserUid: 'MGR', authoriserName: 'Asha' });
    expect(sales.setLineBatches).toHaveBeenCalledWith('INV1', 'LN1', {
      batches: [{ lotNumber: 'LOT-1', quantity: '10' }], expiredAuthorisedByUid: 'MGR',
    });
    expect(sales.finalise).toHaveBeenCalledTimes(2);
  });

  it('offers no approval when expired stock is not allowed', async () => {
    const { comp } = await make('BLOCK');
    await comp.finalise();
    expect(comp.expiredPrompt()).toBeNull();
    expect(comp.finaliseError()).toContain('has expired');
  });
});
