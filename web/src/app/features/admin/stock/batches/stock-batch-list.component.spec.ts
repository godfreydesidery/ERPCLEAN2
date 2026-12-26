import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { assertA11y } from '../../../../../testing/a11y.helper';
import { SessionStore } from '../../../../core/auth/session.store';
import { ReportFilterOptionsService } from '../../reporting/report-filter-options.service';
import { BatchContextService } from './batch-context.service';
import { StockBatchListComponent } from './stock-batch-list.component';

const ROW = {
  batchUid: 'B1', productUid: 'P1', productCode: 'P001', productName: 'Panadol',
  branchName: 'Main', locationName: 'Shop floor', lotNumber: 'LOT-1',
  manufactureDate: null, expiryDate: '2026-01-01', daysLeft: -3, qty: 5, unitName: 'Each',
  unitCost: null, value: null, status: 'EXPIRED',
};

function makeBed(permissions: string[] = ['INVENTORY.BATCH.VIEW', 'STOCK.ADJUST']) {
  TestBed.configureTestingModule({
    imports: [StockBatchListComponent],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: ReportFilterOptionsService, useValue: { branchOptions: () => of([{ uid: 'BR1', label: 'Main' }]) } },
      {
        provide: BatchContextService,
        useValue: { company: () => of({ id: '10', uid: 'CO1' }), searchProducts: () => of([]), activeBranchUid: () => null },
      },
      {
        provide: SessionStore,
        useValue: { hasPermission: (c: string) => permissions.includes(c), user: signal(null) },
      },
    ],
  });
}

function load(value: number | null) {
  const fixture = TestBed.createComponent(StockBatchListComponent);
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne((r) => r.url === '/api/v1/stock-batches/report')
    .flush({ data: [{ ...ROW, value }], errors: [] });
  http.expectOne('/api/v1/stock-batches/report/summary')
    .flush({ nearQtyCount: 2, nearValue: value, expiredCount: 1, expiredValue: value });
  fixture.detectChanges();
  return { fixture, http };
}

describe('StockBatchListComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('hides values when the server sends none', () => {
    makeBed();
    const { fixture } = load(null);
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('LOT-1');
    expect(text).not.toContain('Value');
  });

  it('asks the server again for the chosen branch and status', () => {
    makeBed();
    const { fixture, http } = load(100);
    fixture.componentInstance.onBranch('BR1');
    http.expectOne((r) => r.params.get('branchUid') === 'BR1');
    fixture.componentInstance.onStatus('NEAR');
    http.expectOne((r) => r.params.get('status') === 'NEAR' && r.params.get('branchUid') === 'BR1');
  });

  it('offers "Give a batch" only with STOCK.ADJUST', () => {
    makeBed([]);
    const { fixture } = load(null);
    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('Give a batch');
  });

  it('has no axe violations', async () => {
    makeBed();
    const { fixture } = load(100);
    await assertA11y(fixture);
  }, 15_000);
});
