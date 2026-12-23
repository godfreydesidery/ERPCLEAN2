/**
 * Accessibility gate — ReorderReportComponent: filter bar (incl. the server-search supplier
 * picker), the populated table with cost columns and the never-received banner, and the empty state.
 */
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { provideRouter } from '@angular/router';
import { AlertService } from '../../../core/feedback/alert.service';
import { ProductService } from '../products/product.service';
import { PurchaseRequisitionService } from '../purchases/requisition/purchase-requisition.service';
import { PurchasesService } from '../purchases/purchases.service';
import { StockTransferService } from '../stock/transfer/stock-transfer.service';
import { BranchService } from '../branch/branch.service';
import { SupplierService } from '../parties/supplier.service';
import { ReportFilterOptionsService } from '../reporting/report-filter-options.service';
import { ReorderReportDto } from './models/reorder-report.model';
import { ReorderReportComponent } from './reorder-report.component';
import { StockReorderAgeingService } from './stock-reorder-ageing.service';

const REPORT: ReorderReportDto = {
  company: {
    name: 'Kilimanjaro Star', legalName: null, addressLine1: null, addressLine2: null,
    city: null, region: null, country: null, contactPhone: null, contactEmail: null,
    taxId: null, vrn: null,
  },
  branchName: null,
  supplierName: null,
  currency: 'TZS',
  costVisible: true,
  rows: [
    {
      productUid: 'P1', productCode: 'KON500', productName: 'Konyagi 500ml', unitName: 'PCS',
      branchName: 'Head Office', locationCode: 'MAIN', locationName: 'Main store',
      onHand: 25, reorderLevel: 30, maxQty: 50, shortfall: 5, suggestedOrderQty: 25,
      supplierUid: 'S1', supplierName: 'Mbasha Holdings', lastCost: 110, estimatedOrderValue: 2750,
      branchUid: 'B1', locationUid: 'L1', unitUid: 'U1', lastSupplierUid: 'S1',
      lastSupplierName: 'Mbasha Holdings', avgDailySales: 3, leadTimeDays: 5, coverDays: 12,
      branchOnHand: 25, onOrder: 0, inTransit: 0, velocitySuggestedQty: 11,
    },
    {
      productUid: 'P2', productCode: 'NEW01', productName: 'New line', unitName: 'PCS',
      branchName: 'Head Office', locationCode: 'MAIN', locationName: 'Main store',
      onHand: 0, reorderLevel: 5, maxQty: null, shortfall: 5, suggestedOrderQty: 5,
      supplierUid: null, supplierName: null, lastCost: null, estimatedOrderValue: null,
      branchUid: 'B1', locationUid: 'L1', unitUid: 'U1', lastSupplierUid: 'S2',
      lastSupplierName: 'Last Co', avgDailySales: null, leadTimeDays: null, coverDays: null,
      branchOnHand: null, onOrder: null, inTransit: null, velocitySuggestedQty: null,
    },
  ],
  itemCount: 2,
  estimatedOrderValue: 2750,
  rowsWithoutCost: 1,
  generatedAt: '2026-10-02T08:00:00Z',
  velocityDays: 30,
  leadTimeDays: null,
  bufferDays: 7,
};

function makeBed(dto: ReorderReportDto) {
  TestBed.configureTestingModule({
    imports: [ReorderReportComponent],
    providers: [
      {
        provide: StockReorderAgeingService,
        useValue: { reorder: vi.fn(() => of(dto)), exportReorder: vi.fn(() => of(new Blob())) },
      },
      {
        provide: ReportFilterOptionsService,
        useValue: {
          company: vi.fn(() => of({ id: '10', uid: 'CO1' })),
          branchOptions: vi.fn(() => of([])),
        },
      },
      { provide: SupplierService, useValue: { list: vi.fn(() => of({ rows: [], meta: {} })) } },
      provideRouter([]),
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: ProductService, useValue: { getByUid: vi.fn(), listProductUnits: vi.fn() } },
      { provide: PurchaseRequisitionService, useValue: { create: vi.fn() } },
      { provide: PurchasesService, useValue: { createOrder: vi.fn(), addLine: vi.fn(), costSuggestion: vi.fn() } },
      { provide: StockTransferService, useValue: { activeLocations: vi.fn(), create: vi.fn() } },
      {
        provide: BranchService,
        useValue: { list: vi.fn(() => of([{ uid: 'B2', name: 'Arusha', code: 'AR', status: 'ACTIVE' }])) },
      },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: vi.fn(() => true),
          user: signal({ isRoot: false }),
          activeBranchUid: signal('B1'),
        },
      },
    ],
  });
}

describe('ReorderReportComponent — a11y', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('has no axe violations with cost columns and the never-received banner', async () => {
    makeBed(REPORT);
    const fixture = TestBed.createComponent(ReorderReportComponent);
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);

  it('has no axe violations when nothing needs reordering', async () => {
    makeBed({ ...REPORT, rows: [], itemCount: 0, rowsWithoutCost: 0 });
    const fixture = TestBed.createComponent(ReorderReportComponent);
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
