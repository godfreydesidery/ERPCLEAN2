/**
 * Accessibility gate — PurchaseOrderDetailComponent "Change supplier" dialog: the search field,
 * the suggestion list, and the confirmation step.
 */
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { DocumentsService } from '../documents/documents.service';
import { SupplierService } from '../parties/supplier.service';
import { ProductService } from '../products/product.service';
import { StockService } from '../stock/stock.service';
import { PurchaseOrderDetailComponent } from './purchase-order-detail.component';
import { PurchaseSettingsService } from './settings/purchase-settings.service';
import { PurchasesService } from './purchases.service';

const PO = {
  uid: 'PO-UID-1', id: '1', companyId: '10', branchId: '1', orderNumber: 'PO-0001',
  status: 'DRAFT', supplierId: '2', supplierCode: 'SUP001', supplierName: 'Supplier A',
  currency: 'TZS', orderTotalAmount: '500000',
};
const SUPPLIER = { uid: 'SUP-UID-9', id: '9', code: 'SUP009', displayName: 'Supplier Nine', status: 'ACTIVE' };

describe('PurchaseOrderDetailComponent — a11y', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('has no axe violations with the Change supplier dialog open and confirming', async () => {
    TestBed.configureTestingModule({
      imports: [PurchaseOrderDetailComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: PurchasesService, useValue: {
          getOrderByUid: vi.fn(() => of(PO)), listOrderLines: vi.fn(() => of([])), updateOrder: vi.fn(),
        } },
        { provide: PurchaseSettingsService, useValue: { getByCompany: vi.fn(() => of({ poApprovalEnabled: false })) } },
        { provide: ProductService, useValue: { list: vi.fn(() => of({ rows: [], meta: {} })), listProductUnits: vi.fn(() => of([])) } },
        { provide: StockService, useValue: { listOnHandByProduct: vi.fn(() => of([])) } },
        { provide: SupplierService, useValue: { list: vi.fn(() => of({ rows: [SUPPLIER], meta: {} })) } },
        { provide: DocumentsService, useValue: {} },
        { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
        { provide: SessionStore, useValue: {
          hasPermission: vi.fn(() => true), isAuthenticated: signal(true),
          user: signal({ activeCompanyUid: 'CO-UID-1', isRoot: false }),
          permissions: signal([]), activeBranchUid: signal(null),
        } },
      ],
    });
    vi.useFakeTimers();
    const fixture = TestBed.createComponent(PurchaseOrderDetailComponent);
    fixture.componentRef.setInput('uid', 'PO-UID-1');
    await vi.runAllTimersAsync();
    const comp = fixture.componentInstance;
    comp.openChangeSupplier();
    comp.supplierResults.set([SUPPLIER as never]);
    vi.useRealTimers();
    fixture.detectChanges();
    await assertA11y(fixture);

    comp.pickSupplier(SUPPLIER as never);
    comp.askChangeSupplier();
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
