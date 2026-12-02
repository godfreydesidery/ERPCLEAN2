/**
 * StockCountDetailComponent — finding items (code / barcode / description), adding an item found
 * on the shelf, the blind count, and the count export.
 */
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AlertService } from '../../../../core/feedback/alert.service';
import { SessionStore } from '../../../../core/auth/session.store';
import { ProductService } from '../../products/product.service';
import { StockCountDto, StockCountLineDto } from './stock-count.model';
import { StockCountService } from './stock-count.service';
import { StockCountDetailComponent, lineIsExactly, lineMatches } from './stock-count-detail.component';

function line(id: string, code: string, name: string, barcodes: string[]): StockCountLineDto {
  return {
    id, uid: `L${id}`, lineNo: Number(id), productId: id, productCode: code, productName: name,
    unitName: 'Pieces', systemQty: '10', countedQty: null, varianceQty: null,
    unitCostAmount: '100', varianceValue: null, reasonCode: null, movementUid: null,
    currency: 'TZS', productUid: `PU-${code}`, barcodes,
  };
}

function count(overrides: Partial<StockCountDto> = {}): StockCountDto {
  return {
    uid: 'CNT1', id: '1', companyId: '10', branchId: '20', countNumber: 'SC-0001',
    status: 'COUNTING', countType: 'FULL', locationId: '5', countDate: '2026-12-01',
    frozenAt: null, postedAt: null, cancelledAt: null, varianceGlEntryUid: null, notes: null,
    lines: [
      line('1', 'SODA', 'Soda 500ml', ['6001111111111']),
      line('2', 'BEER', 'Lager Beer', ['6002222222222', '12345']),
      line('3', 'WATER', 'Still Water 1L', []),
    ],
    valuesHidden: false,
    ...overrides,
  };
}

const FOUND = {
  uid: 'PU-JUICE', code: 'JUICE', name: 'Mango Juice', status: 'ACTIVE', stockable: true,
};

function setup(c: StockCountDto = count(), permissions: string[] = ['STOCK.COUNT.CREATE',
  'STOCK.COUNT.POST', 'REPORT.EXPORT']) {
  const withFound = count({
    ...c,
    lines: [...c.lines, line('4', 'JUICE', 'Mango Juice', [])],
  });
  const svc = {
    getByUid: vi.fn(() => of(c)),
    enterCount: vi.fn(() => of(c)),
    addLine: vi.fn(() => of(withFound)),
    export: vi.fn(() => of(new Blob(['x']))),
  };
  const products = {
    list: vi.fn(() => of({ rows: [FOUND], meta: {} })),
    listProductUnits: vi.fn(() => of([])),
    listBulkPacks: vi.fn(() => of([])),
  };
  TestBed.configureTestingModule({
    imports: [StockCountDetailComponent],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: StockCountService, useValue: svc },
      { provide: ProductService, useValue: products },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: vi.fn((code: string) => permissions.includes(code)),
          user: signal(null),
          permissions: signal(permissions),
        },
      },
    ],
  });
  const fixture = TestBed.createComponent(StockCountDetailComponent);
  fixture.componentRef.setInput('uid', 'CNT1');
  return { fixture, comp: fixture.componentInstance, svc, products };
}

describe('stock count line search helpers', () => {
  const beer = line('2', 'BEER', 'Lager Beer', ['6002222222222', '12345']);

  it('matches code, description or any barcode, ignoring case', () => {
    expect(lineMatches(beer, 'bee')).toBe(true);
    expect(lineMatches(beer, 'lager')).toBe(true);
    expect(lineMatches(beer, '12345')).toBe(true);
    expect(lineMatches(beer, '600222')).toBe(true);
    expect(lineMatches(beer, 'soda')).toBe(false);
  });

  it('treats only a whole code or barcode as an exact (scanned) match', () => {
    expect(lineIsExactly(beer, '6002222222222')).toBe(true);
    expect(lineIsExactly(beer, 'beer')).toBe(true);
    expect(lineIsExactly(beer, '600222')).toBe(false);
    expect(lineIsExactly(beer, 'Lager Beer')).toBe(false);
  });
});

describe('StockCountDetailComponent — find, add, blind, export', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('filters the lines by code, barcode or description', async () => {
    const { fixture, comp } = setup();
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    comp.onLineQuery('6001111111111');
    expect(comp.filteredLines().map((l) => l.productCode)).toEqual(['SODA']);
    comp.onLineQuery('water');
    expect(comp.filteredLines().map((l) => l.productCode)).toEqual(['WATER']);
    comp.onLineQuery('');
    expect(comp.filteredLines()).toHaveLength(3);
  });

  it('jumps to the counted-qty field of a scanned barcode', async () => {
    const { fixture, comp } = setup();
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    comp.onLineQuery('12345');
    fixture.detectChanges();
    comp.onLineQueryEnter(new KeyboardEvent('keydown', { key: 'Enter' }));
    await vi.runAllTimersAsync();

    expect(document.activeElement?.id).toBe('count-qty-2');
  });

  it('offers to add an item that is not on the count, and keeps quantities already typed', async () => {
    const { fixture, comp, svc, products } = setup();
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    comp.onQtyChange('1', 7); // typed, not saved yet
    comp.onLineQuery('mango');
    expect(comp.offerFind()).toBe(true);
    await vi.runAllTimersAsync();
    expect(products.list).toHaveBeenCalledWith('10', 'mango', 0, 10);
    expect(comp.findResults().map((p) => p.code)).toEqual(['JUICE']);

    comp.addFoundItem(comp.findResults()[0]);
    await vi.runAllTimersAsync();

    expect(svc.addLine).toHaveBeenCalledWith('CNT1', { productUid: 'PU-JUICE' });
    expect(comp.count()?.lines.map((l) => l.productCode)).toContain('JUICE');
    expect(comp.editedQtys()['1']).toBe('7');
    expect(comp.editedQtys()['4']).toBe('');
    expect(comp.lineQuery()).toBe('JUICE');
  });

  it('does not offer to add items once the count is posted', async () => {
    const { fixture, comp } = setup(count({ status: 'POSTED' }));
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    comp.onLineQuery('mango');
    expect(comp.offerFind()).toBe(false);
  });

  it('hides the system qty column on a blind count', async () => {
    const blind = count({
      valuesHidden: true,
      lines: count().lines.map((l) => ({ ...l, systemQty: null, unitCostAmount: null })),
    });
    const { fixture } = setup(blind, ['STOCK.COUNT.CREATE']);
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    const headers = Array.from(
      (fixture.nativeElement as HTMLElement).querySelectorAll('thead th'),
    ).map((th) => th.textContent?.trim());
    expect(headers).not.toContain('System Qty');
    expect(headers).toContain('Counted Qty');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Blind count');
  });

  it('exports the count as Excel', async () => {
    const createObjectURL = vi.fn(() => 'blob:x');
    const revokeObjectURL = vi.fn();
    Object.assign(URL, { createObjectURL, revokeObjectURL });
    const { fixture, comp, svc } = setup(count({ status: 'POSTED' }));
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    comp.exportCount('XLSX');

    expect(svc.export).toHaveBeenCalledWith('CNT1', 'XLSX');
    expect(createObjectURL).toHaveBeenCalled();
  });

  it('offers no export without REPORT.EXPORT', async () => {
    const { fixture } = setup(count(), ['STOCK.COUNT.CREATE']);
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('(Excel)');
  });
});
