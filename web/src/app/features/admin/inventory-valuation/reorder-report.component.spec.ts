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
 *  6. G-51: velocity settings are sent as parameters; the velocity basis switches the quantities;
 *     ticked rows become DRAFT purchase orders (one per supplier, last cost) for the active branch
 *     only, or DRAFT transfers from a chosen source branch — each gated by its endpoint's code.
 */
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { firstValueFrom, of } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { ProductService } from '../products/product.service';
import { PurchaseRequisitionService } from '../purchases/requisition/purchase-requisition.service';
import { PurchasesService } from '../purchases/purchases.service';
import { StockTransferService } from '../stock/transfer/stock-transfer.service';
import { BranchService } from '../branch/branch.service';
import { AddPurchaseOrderLineRequest, CreatePurchaseOrderRequest } from '../models/purchases.model';
import { CreateStockTransferRequest } from '../stock/transfer/stock-transfer.model';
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
  branchUid: 'B1', locationUid: 'L-MAIN', unitUid: 'U-PCS',
  lastSupplierUid: 'S1', lastSupplierName: 'Mbasha Holdings',
  avgDailySales: 3, leadTimeDays: 5, coverDays: 12, branchOnHand: 25, onOrder: 0, inTransit: 0,
  velocitySuggestedQty: 11,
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
    velocityDays: 30,
    leadTimeDays: null,
    bufferDays: 7,
  };
}

function makeBed(o: {
  reportSpy?: ReturnType<typeof vi.fn>;
  exportSpy?: ReturnType<typeof vi.fn>;
  supplierList?: ReturnType<typeof vi.fn>;
  hasPermission?: (code: string) => boolean;
  createSpy?: ReturnType<typeof vi.fn>;
  activeBranchUid?: string | null;
} = {}) {
  const createSpy = o.createSpy ?? vi.fn(() => of({ uid: 'REQ1', requisitionNumber: null }));
  const reportSpy = o.reportSpy ?? vi.fn(() => of(report(true)));
  const exportSpy = o.exportSpy ?? vi.fn(() => of(new Blob(['x'])));
  const supplierList = o.supplierList ?? vi.fn(() => of({
    rows: [{ uid: 'S1', displayName: 'Mbasha Holdings', code: 'SUP1', status: 'ACTIVE' }],
    meta: {},
  }));
  let poSeq = 0;
  const purchases = {
    createOrder: vi.fn((_req: CreatePurchaseOrderRequest) => of({ uid: `PO${++poSeq}` })),
    addLine: vi.fn((_uid: string, _req: AddPurchaseOrderLineRequest) => of({ uid: 'L' })),
    costSuggestion: vi.fn(() => of({ amount: 95, currency: 'TZS', source: 'LAST_PURCHASE', asOf: null })),
  };
  const transfers = {
    activeLocations: vi.fn(() => of([
      { uid: 'L-TR', code: 'TRANSIT-AR', isDefault: false },
      { uid: 'L-AR', code: 'AR-MAIN', isDefault: true },
    ])),
    create: vi.fn((_req: CreateStockTransferRequest) => of({ uid: 'T1' })),
  };
  const branches = {
    list: vi.fn(() => of([
      { uid: 'B1', name: 'Head Office', code: 'HO', status: 'ACTIVE' },
      { uid: 'B2', name: 'Arusha', code: 'AR', status: 'ACTIVE' },
    ])),
  };
  TestBed.configureTestingModule({
    imports: [ReorderReportComponent],
    providers: [
      { provide: StockReorderAgeingService, useValue: { reorder: reportSpy, exportReorder: exportSpy } },
      { provide: PurchasesService, useValue: purchases },
      { provide: StockTransferService, useValue: transfers },
      { provide: BranchService, useValue: branches },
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
          activeBranchUid: signal(o.activeBranchUid === undefined ? 'B1' : o.activeBranchUid),
        },
      },
    ],
  });
  return { reportSpy, exportSpy, supplierList, createSpy, purchases, transfers, branches };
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

    expect(el.querySelectorAll('thead th').length).toBe(13); // + the selection column
    const cells = el.querySelectorAll('tbody tr')[0].querySelectorAll('td');
    expect(cells[7].textContent?.trim()).toBe('25');
    expect(cells[8].textContent?.trim()).toBe('3');
    expect(cells[9].textContent?.trim()).toBe('11');
    expect(cells[11].textContent?.trim()).toBe('110.00');
    expect(el.querySelector('tfoot')?.textContent).toContain('2,750.00');
  });

  it('leaves the cost columns out entirely when cost is withheld', () => {
    makeBed({ reportSpy: vi.fn(() => of(report(false))) });
    const fixture = TestBed.createComponent(ReorderReportComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;

    expect(el.querySelectorAll('thead th').length).toBe(11);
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

  it('B-13: no checkboxes or action without any document create code', () => {
    const denied = ['PURCHASE.REQUISITION.CREATE', 'PURCHASE.ORDER.CREATE', 'STOCK.TRANSFER.CREATE'];
    makeBed({ hasPermission: (c) => !denied.includes(c) });
    const fixture = TestBed.createComponent(ReorderReportComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('tbody input[type=checkbox]')).toBeNull();
    expect(el.textContent).not.toContain('Create purchase requisition');
    expect(el.textContent).not.toContain('Create purchase orders');
    expect(el.textContent).not.toContain('Request transfer');
    expect(el.querySelectorAll('thead th').length).toBe(12);
  });

  it('G-51: each document button follows its own endpoint code', () => {
    makeBed({ hasPermission: (c) => c !== 'PURCHASE.REQUISITION.CREATE' && c !== 'STOCK.LOCATION.VIEW' });
    const fixture = TestBed.createComponent(ReorderReportComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).not.toContain('Create purchase requisition');
    expect(el.textContent).toContain('Create purchase orders');
    expect(el.textContent).not.toContain('Request transfer');
  });

  it('G-51: sends the velocity settings, a blank lead time meaning "each item\'s own"', () => {
    const { reportSpy } = makeBed();
    const fixture = TestBed.createComponent(ReorderReportComponent);
    const comp = fixture.componentInstance;
    fixture.detectChanges();
    expect(reportSpy.mock.calls[0][0]).toMatchObject({ velocityDays: 30, leadTimeDays: null, bufferDays: 7 });

    comp.velocityDays.set(60);
    comp.leadTimeDays.set(4);
    comp.bufferDays.set(10);
    comp.run();
    expect(reportSpy.mock.calls[1][0]).toMatchObject({ velocityDays: 60, leadTimeDays: 4, bufferDays: 10 });
  });

  it('G-51: the velocity basis switches the quantity raised and clears the selection', () => {
    const { createSpy } = makeBed();
    const fixture = TestBed.createComponent(ReorderReportComponent);
    const comp = fixture.componentInstance;
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fixture.detectChanges();

    comp.toggleAll(true);
    comp.setQtyBasis('VELOCITY');
    expect(comp.selectedCount()).toBe(0);
    comp.toggleAll(true);
    comp.createRequisition();
    expect(createSpy.mock.calls[0][0].lines[0].requestedQty).toBe('11');
  });

  it('G-51: creates one DRAFT purchase order per supplier at the last cost, then opens it', () => {
    const { purchases } = makeBed();
    const fixture = TestBed.createComponent(ReorderReportComponent);
    const comp = fixture.componentInstance;
    const nav = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fixture.detectChanges();

    comp.toggleAll(true);
    comp.createPurchaseOrders();

    expect(purchases.createOrder).toHaveBeenCalledOnce();
    expect(purchases.createOrder.mock.calls[0][0]).toMatchObject({
      companyUid: 'CO1', supplierUid: 'S1', currency: 'TZS', lines: [],
    });
    expect(purchases.costSuggestion).not.toHaveBeenCalled(); // the report's last cost is known
    expect(purchases.addLine).toHaveBeenCalledWith('PO1', {
      productUid: 'P1', unitUid: 'U-PCS', orderedQty: '25', unitCostAmount: '110',
    });
    expect(nav).toHaveBeenCalledWith(['/admin/purchase-orders/uid', 'PO1']);
  });

  it('G-51: without cost rights the PO line takes the PO cost suggestion; falls back to the last supplier', () => {
    const noPreferred = { ...ROW, supplierUid: null, supplierName: null, lastSupplierUid: 'S9' };
    const dto = { ...report(false), rows: [{ ...noPreferred, lastCost: null, estimatedOrderValue: null }] };
    const { purchases } = makeBed({ reportSpy: vi.fn(() => of(dto)) });
    const fixture = TestBed.createComponent(ReorderReportComponent);
    const comp = fixture.componentInstance;
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fixture.detectChanges();

    comp.toggleAll(true);
    comp.createPurchaseOrders();
    expect(purchases.createOrder.mock.calls[0][0].supplierUid).toBe('S9');
    expect(purchases.costSuggestion).toHaveBeenCalledWith('PO1', 'P1', 'U-PCS');
    expect(purchases.addLine.mock.calls[0][1].unitCostAmount).toBe('95');
  });

  it('G-51: refuses to order rows of another branch into the active one', () => {
    const { purchases } = makeBed({ activeBranchUid: 'B2' });
    const fixture = TestBed.createComponent(ReorderReportComponent);
    const comp = fixture.componentInstance;
    fixture.detectChanges();

    comp.toggleAll(true);
    comp.createPurchaseOrders();
    expect(purchases.createOrder).not.toHaveBeenCalled();
    expect(comp.documentError()).toContain('branch you are working in');
  });

  it('G-51: refuses an item with no preferred and no previous supplier', () => {
    const dto = { ...report(true), rows: [{ ...ROW, supplierUid: null, lastSupplierUid: null }] };
    const { purchases } = makeBed({ reportSpy: vi.fn(() => of(dto)) });
    const fixture = TestBed.createComponent(ReorderReportComponent);
    const comp = fixture.componentInstance;
    fixture.detectChanges();

    comp.toggleAll(true);
    comp.createPurchaseOrders();
    expect(purchases.createOrder).not.toHaveBeenCalled();
    expect(comp.documentError()).toContain('has no preferred supplier');
  });

  it('G-51: requests a DRAFT in-transit transfer from the chosen branch default location', () => {
    const { transfers } = makeBed();
    const fixture = TestBed.createComponent(ReorderReportComponent);
    const comp = fixture.componentInstance;
    const nav = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fixture.detectChanges();

    expect(comp.sourceBranchOptions().map((b) => b.uid)).toEqual(['B1', 'B2']);
    comp.toggleAll(true);
    comp.createTransfers();
    expect(transfers.create).not.toHaveBeenCalled();
    expect(comp.documentError()).toContain('Choose the branch');

    comp.sourceBranchUid.set('B2');
    comp.createTransfers();
    expect(transfers.activeLocations).toHaveBeenCalledWith('B2');
    const req = transfers.create.mock.calls[0][0];
    expect(req).toMatchObject({
      sourceLocationUid: 'L-AR', destLocationUid: 'L-MAIN', transferMode: 'IN_TRANSIT',
      lines: [{ productUid: 'P1', qty: '25', unitUid: 'U-PCS' }],
    });
    expect(nav).toHaveBeenCalledWith(['/admin/stock-transfers/uid', 'T1']);
  });

  it('B-13: creates nothing when no row is ticked', () => {
    const { createSpy } = makeBed();
    const fixture = TestBed.createComponent(ReorderReportComponent);
    fixture.detectChanges();
    fixture.componentInstance.createRequisition();
    expect(createSpy).not.toHaveBeenCalled();
  });
});
