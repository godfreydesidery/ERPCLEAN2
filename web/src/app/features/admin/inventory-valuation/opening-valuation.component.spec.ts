/**
 * OpeningValuationComponent — every unvalued on-hand row must be offered, however many pages the
 * on-hand list spans (client defect 2026-12-24: only the first 500 of 618 rows were read, so most
 * uncosted products never appeared).
 */
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { StockService } from '../stock/stock.service';
import { assertA11y } from '../../../../testing/a11y.helper';
import { InventoryValuationService } from './inventory-valuation.service';
import { OpeningValuationComponent } from './opening-valuation.component';

const TOTAL = 618;
const PAGE = 500;

function onHandRow(i: number) {
  return { id: `oh${i}`, uid: `OH-${i}`, productId: `${i}`, productCode: `P${i}`, productName: `Prod ${i}`, quantity: '5' };
}
const ALL = Array.from({ length: TOTAL }, (_, i) => onHandRow(i + 1));
// Every product from 450 up is uncosted — spans the page boundary at 500.
const REPORT_ROWS = ALL.map((r, i) => ({
  productId: r.productId, productCode: r.productCode, productName: r.productName,
  quantity: 5, avgCost: i + 1 >= 450 ? null : 10,
}));

function listOnHand(_q: string | undefined, page = 0, size = PAGE) {
  const rows = ALL.slice(page * size, page * size + size);
  const totalPages = Math.ceil(TOTAL / size);
  return of({ rows, meta: { page, size, totalElements: TOTAL, totalPages, hasNext: page + 1 < totalPages } });
}

function makeBed() {
  const listSpy = vi.fn(listOnHand);
  TestBed.configureTestingModule({
    imports: [OpeningValuationComponent],
    providers: [
      provideRouter([]),
      { provide: InventoryValuationService, useValue: { report: vi.fn(() => of({ rows: REPORT_ROWS })), setOpening: vi.fn() } },
      { provide: StockService, useValue: { listOnHand: listSpy } },
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1' })) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([{ uid: 'CO1', id: '10', name: 'Co' }])) } },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: SessionStore, useValue: { hasPermission: vi.fn(() => true), isAuthenticated: signal(true) } },
    ],
  });
  return { listSpy };
}

describe('OpeningValuationComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('offers every unvalued row, reading every on-hand page', async () => {
    const { listSpy } = makeBed();
    const fixture = TestBed.createComponent(OpeningValuationComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    const comp = fixture.componentInstance;

    expect(listSpy).toHaveBeenCalledTimes(2);
    // products 450..618 inclusive
    expect(comp.unvaluedRows().length).toBe(TOTAL - 449);
    expect(comp.productOptions().length).toBe(comp.unvaluedRows().length);
    // one that sits beyond the first 500 on-hand rows
    expect(comp.unvaluedRows().some((r) => r.stockOnHandUid === 'OH-600')).toBe(true);

    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain(`${comp.unvaluedRows().length} product(s) need an opening cost`);
  });

  it('has no axe violations with the searchable picker', async () => {
    makeBed();
    const fixture = TestBed.createComponent(OpeningValuationComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
