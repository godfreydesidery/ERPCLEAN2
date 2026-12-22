/**
 * ReorderReportComponent — behaviour specs.
 *
 *  1. Runs on open; never calls the API without STOCK.VIEW.
 *  2. With costVisible the cost columns and the order-value foot appear; without it they are
 *     LEFT OUT (not shown blank, which would read as "no cost on record").
 *  3. The supplier picker searches the server, scoped to the caller's company.
 *  4. Export sends the same filter.
 *  5. B-13: ticked rows become a DRAFT requisition (base unit, summed per product), gated
 *     PURCHASE.REQUISITION.CREATE.
 */
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { firstValueFrom, of } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { ProductService } from '../products/product.service';
import { PurchaseRequisitionService } from '../purchases/requisition/purchase-requisition.service';
import { SessionStore } from '../../../core/auth/session.store';
import { SupplierService } from '../parties/supplier.service';
import { ReportFilterOptionsService } from '../reporting/report-filter-options.service';
import { ReorderReportDto } from './models/reorder-report.model';
import { ReorderReportComponent } from './reorder-report.component';
import { StockReorderAgeingService } from './stock-reorder-ageing.service';

const ROW = {
  productUid: 'P1', productCode: 'KON500', productName: 'Konyagi 500ml', unitName: 'PCS',
  branchName: 'Head Office', locationCode: 'MAIN', locationName: 'Main store',
  onHand: 25, reorderLevel: 30, maxQty: 50, shortfall: 5, suggestedOrderQty: 25,
  supplierUid: 'S1', supplierName: 'Mbasha Holdings', lastCost: 110, estimatedOrderValue: 2750,
};

function report(costVisible: boolean): ReorderReportDto {
  return {
    company: {
      name: 'Kilimanjaro Star', legalName: null, addressLine1: null, addressLine2: null,
      city: null, region: null, country: null, contactPhone: null, contactEmail: null,
      taxId: null, vrn: null,
    },
    branchName: null,
    supplierName: null,
    currency: 'TZS',
    costVisible,
    rows: [costVisible ? ROW : { ...ROW, lastCost: null, estimatedOrderValue: null }],
    itemCount: 1,
    estimatedOrderValue: costVisible ? 2750 : null,
    rowsWithoutCost: 0,
    generatedAt: '2026-10-02T08:00:00Z',
  };
}

function makeBed(o: {
  reportSpy?: ReturnType<typeof vi.fn>;
  exportSpy?: ReturnType<typeof vi.fn>;
  supplierList?: ReturnType<typeof vi.fn>;
  hasPermission?: (code: string) => boolean;
  createSpy?: ReturnType<typeof vi.fn>;
} = {}) {
  const createSpy = o.createSpy ?? vi.fn(() => of({ uid: 'REQ1', requisitionNumber: null }));
  const reportSpy = o.reportSpy ?? vi.fn(() => of(report(true)));
  const exportSpy = o.exportSpy ?? vi.fn(() => of(new Blob(['x'])));
  const supplierList = o.supplierList ?? vi.fn(() => of({
    rows: [{ uid: 'S1', displayName: 'Mbasha Holdings', code: 'SUP1', status: 'ACTIVE' }],
    meta: {},
  }));
  TestBed.configureTestingModule({
    imports: [ReorderReportComponent],
    providers: [
      { provide: StockReorderAgeingService, useValue: { reorder: reportSpy, exportReorder: exportSpy } },
      {
        provide: ReportFilterOptionsService,
        useValue: {
          company: vi.fn(() => of({ id: '10', uid: 'CO1' })),
          branchOptions: vi.fn(() => of([])),
        },
      },
      { provide: SupplierService, useValue: { list: supplierList } },
      provideRouter([]),
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      {
        provide: ProductService,
        useValue: {
          getByUid: vi.fn(() => of({ id: '77', uid: 'P1', baseUnitUid: 'U-PCS' })),
          listProductUnits: vi.fn(() => of([
            { id: '5', uid: 'U-CASE', name: 'CASE' },
            { id: '6', uid: 'U-PCS', name: 'PCS' },
          ])),
        },
      },
      { provide: PurchaseRequisitionService, useValue: { create: createSpy } },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: vi.fn(o.hasPermission ?? (() => true)),
          user: signal({ isRoot: false }),
        },
      },
    ],
  });
  return { reportSpy, exportSpy, supplierList, createSpy };
}

describe('ReorderReportComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('runs on open', () => {
    const { reportSpy } = makeBed();
    const fixture = TestBed.createComponent(ReorderReportComponent);
    fixture.detectChanges();
    expect(reportSpy).toHaveBeenCalledTimes(1);
  });

  it('never calls the API without STOCK.VIEW', () => {
    const { reportSpy } = makeBed({ hasPermission: () => false });
    const fixture = TestBed.createComponent(ReorderReportComponent);
    fixture.detectChanges();

    expect(reportSpy).not.toHaveBeenCalled();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain("don't have permission");
  });

  it('shows the cost columns and the order value when cost is visible', () => {
    makeBed();
    const fixture = TestBed.createComponent(ReorderReportComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;

    expect(el.querySelectorAll('thead th').length).toBe(11); // + the selection column
    const cells = el.querySelectorAll('tbody tr')[0].querySelectorAll('td');
    expect(cells[7].textContent?.trim()).toBe('25');
    expect(cells[9].textContent?.trim()).toBe('110.00');
    expect(el.querySelector('tfoot')?.textContent).toContain('2,750.00');
  });

  it('leaves the cost columns out entirely when cost is withheld', () => {
    makeBed({ reportSpy: vi.fn(() => of(report(false))) });
    const fixture = TestBed.createComponent(ReorderReportComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;

    expect(el.querySelectorAll('thead th').length).toBe(9);
    expect(el.textContent).not.toContain('Last cost');
    expect(el.querySelector('tfoot')).toBeNull();
  });

  it('searches suppliers on the server within the company', async () => {
    const { supplierList } = makeBed();
    const fixture = TestBed.createComponent(ReorderReportComponent);
    fixture.detectChanges();

    const found = await firstValueFrom(fixture.componentInstance.searchSuppliers('mba'));
    expect(supplierList).toHaveBeenCalledWith('10', 'mba', 0, 20);
    expect(found[0].label).toBe('Mbasha Holdings');
  });

  it('exports with the same filter', () => {
    const { exportSpy } = makeBed();
    const fixture = TestBed.createComponent(ReorderReportComponent);
    const comp = fixture.componentInstance;
    fixture.detectChanges();

    comp.supplierUid.set('S1');
    comp.export('CSV');

    const [f, fmt] = exportSpy.mock.calls[0] as [{ supplierUid: string }, string];
    expect(f.supplierUid).toBe('S1');
    expect(fmt).toBe('CSV');
  });

  it('B-13: creates a DRAFT requisition from the ticked rows in the base unit, then opens it', () => {
    const { createSpy } = makeBed();
    const fixture = TestBed.createComponent(ReorderReportComponent);
    const comp = fixture.componentInstance;
    const router = TestBed.inject(Router);
    const nav = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    fixture.detectChanges();

    expect(comp.selectedCount()).toBe(0);
    comp.toggleAll(true);
    expect(comp.selectedCount()).toBe(1);
    comp.createRequisition();

    expect(createSpy).toHaveBeenCalledOnce();
    const req = createSpy.mock.calls[0][0];
    expect(req.companyUid).toBe('CO1');
    expect(req.lines).toEqual([
      { productId: '77', unitId: '6', requestedQty: '25', estimatedUnitCost: '110' },
    ]);
    expect(nav).toHaveBeenCalledWith(['/admin/purchase-requisitions/uid', 'REQ1']);
  });

  it('B-13: no checkboxes or action without PURCHASE.REQUISITION.CREATE', () => {
    makeBed({ hasPermission: (c) => c !== 'PURCHASE.REQUISITION.CREATE' });
    const fixture = TestBed.createComponent(ReorderReportComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('tbody input[type=checkbox]')).toBeNull();
    expect(el.textContent).not.toContain('Create purchase requisition');
    expect(el.querySelectorAll('thead th').length).toBe(10);
  });

  it('B-13: creates nothing when no row is ticked', () => {
    const { createSpy } = makeBed();
    const fixture = TestBed.createComponent(ReorderReportComponent);
    fixture.detectChanges();
    fixture.componentInstance.createRequisition();
    expect(createSpy).not.toHaveBeenCalled();
  });
});
