/** ProductLabelsComponent (#493): picking items, copies, missing barcodes, printing, and axe. */
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import axe from 'axe-core';
import { of, throwError } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { PurchasesService } from '../purchases/purchases.service';
import { ProductLabelsComponent } from './product-labels.component';
import { ProductLabelsService } from './product-labels.service';
import { ProductService } from './product.service';

const row = (id: string, barcode: string | null) => ({
  productId: id, productUid: `P${id}`, code: `C${id}`, name: `Item ${id}`, unit: 'Piece',
  price: 'TZS 590', barcode,
});

function setup(opts: { total?: number; canManage?: boolean; grn?: string } = {}) {
  const products = {
    listCategories: vi.fn(() => of(['Drinks'])),
    list: vi.fn(() => of({ rows: [{ id: '1' }, { id: '2' }], meta: { totalElements: opts.total ?? 2 } })),
    generateBarcode: vi.fn((uid: string) =>
      uid === 'P3' ? throwError(() => new Error('x')) : of({ barcode: '2900000000025' })),
  };
  const labels = {
    rows: vi.fn((_c: string, ids: string[]) => of(ids.map((id) => row(id, id === '1' ? '6001087340014' : null)))),
    pdf: vi.fn(() => of(new Blob(['%PDF']))),
    changedSince: vi.fn((_c: string, _s: string, after: string | null, _l: number) =>
      of(after ? { productIds: ['3'], nextAfterId: null } : { productIds: ['1', '2'], nextAfterId: '2' })),
  };
  const purchases = {
    getReceiptByUid: vi.fn(() => of({
      companyId: '10',
      lines: [{ productId: '1', qtyInBase: '24' }, { productId: '1', qtyInBase: '6' }, { productId: '2', qtyInBase: '1.5' }],
    })),
  };
  const alerts = { error: vi.fn(), success: vi.fn() };
  TestBed.configureTestingModule({
    imports: [ProductLabelsComponent],
    providers: [
      provideRouter([]),
      { provide: ProductService, useValue: products },
      { provide: ProductLabelsService, useValue: labels },
      { provide: PurchasesService, useValue: purchases },
      { provide: AlertService, useValue: alerts },
      { provide: OrganisationService, useValue: { current: () => of({ uid: 'ORG' }) } },
      { provide: CompanyService, useValue: { list: () => of([{ id: '10', uid: 'CO', name: 'Main' }]) } },
      { provide: SessionStore, useValue: { hasPermission: () => opts.canManage ?? true, user: signal(null) } },
    ],
  });
  const fixture = TestBed.createComponent(ProductLabelsComponent);
  if (opts.grn) fixture.componentRef.setInput('grn', opts.grn);
  fixture.detectChanges();
  return { fixture, c: fixture.componentInstance, products, labels, alerts };
}

describe('ProductLabelsComponent', () => {
  it('adds matching products once, one copy each, and says when the list was cut', () => {
    const { c, products } = setup({ total: 900 });
    c.search.set('item');
    c.addBySearch();
    c.addBySearch();
    expect(products.list).toHaveBeenCalledWith('10', 'item', 0, 200, false, undefined);
    expect(c.rows().map((r) => r.copies)).toEqual([1, 1]);
    expect(c.message()).toContain('first 2 of 900');
  });

  it('takes the copies from a goods receipt in base units, rounding a part unit up', () => {
    const { c } = setup({ grn: 'GRN1' });
    expect(c.kind()).toBe('BARCODE');
    expect(c.rows().map((r) => [r.productId, r.copies])).toEqual([['1', 30], ['2', 2]]);
  });

  it('adds items whose price changed, and a long list in parts', () => {
    const { fixture, c, labels } = setup();
    c.setSince('2026-12-01');
    c.addChanged();
    expect(labels.changedSince).toHaveBeenCalledWith('10', '2026-12-01', null, 500);
    expect(c.rows().map((r) => r.productId)).toEqual(['1', '2']);
    expect(c.message()).toContain('more changed prices');
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Add next changed prices');
    c.rows.set([]);
    c.addChanged();
    expect(labels.changedSince).toHaveBeenLastCalledWith('10', '2026-12-01', '2', 500);
    expect(c.rows().map((r) => r.productId)).toEqual(['3']);
    expect(c.message()).toBe('');
    c.setSince('2026-11-01');
    c.addChanged();
    expect(labels.changedSince).toHaveBeenLastCalledWith('10', '2026-11-01', null, 499);
  });

  it('says when no price changed, and starts again if the items could not be loaded', () => {
    const { c, labels } = setup();
    c.setSince('2026-12-01');
    labels.rows.mockReturnValueOnce(throwError(() => new Error('x')));
    c.addChanged();
    expect(c.changedAfter()).toBeNull();
    expect(c.message()).toContain('Could not load prices');
    labels.changedSince.mockReturnValueOnce(of({ productIds: [], nextAfterId: null }));
    c.addChanged();
    expect(c.message()).toContain('No prices changed');
    expect(c.busy()).toBe(false);
  });

  it('will not print barcode labels until every item has a barcode', () => {
    const { c, labels, products } = setup();
    c.category.set('Drinks');
    c.addByCategory();
    c.kind.set('BARCODE');
    c.print();
    expect(labels.pdf).not.toHaveBeenCalled();
    c.giveBarcodes();
    expect(products.generateBarcode).toHaveBeenCalledTimes(1);
    expect(c.problem()).toBe('');
  });

  it('keeps an item that could not be given a barcode and says so', () => {
    const { c, alerts } = setup();
    c.rows.set([{ ...row('3', null), copies: 1 }]);
    c.giveBarcodes();
    expect(c.rows()[0].barcode).toBeNull();
    expect(alerts.error).toHaveBeenCalled();
  });

  it('keeps copies between 1 and 1000 and refuses more than 1200 labels', () => {
    const { c } = setup();
    c.rows.set([{ ...row('1', 'x'), copies: 1 }, { ...row('2', 'y'), copies: 1 }]);
    c.setCopies('P1', 0);
    expect(c.rows()[0].copies).toBe(1);
    c.setCopies('P1', 5000);
    expect(c.rows()[0].copies).toBe(1000);
    c.setCopies('P2', 500);
    expect(c.problem()).toContain('at most 1200');
  });

  it('sends exactly what is listed', () => {
    const { c, labels } = setup();
    URL.createObjectURL = vi.fn(() => 'blob:x');
    URL.revokeObjectURL = vi.fn();
    c.rows.set([{ ...row('1', 'x'), copies: 3 }]);
    c.print();
    expect(labels.pdf).toHaveBeenCalledWith('10', 'SHELF', [{ productUid: 'P1', copies: 3 }]);
  });

  it('hides "give a barcode" from someone who cannot change products', () => {
    const { fixture, c } = setup({ canManage: false });
    c.rows.set([{ ...row('2', null), copies: 1 }]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).not.toContain('a barcode');
  });

  it('has no serious accessibility problems', async () => {
    const { fixture, c } = setup();
    c.rows.set([{ ...row('1', 'x'), copies: 3 }]);
    fixture.detectChanges();
    const result = await axe.run(fixture.nativeElement, { rules: { 'color-contrast': { enabled: false } } });
    expect(result.violations.filter((v) => ['serious', 'critical'].includes(v.impact ?? ''))).toEqual([]);
  });
});
