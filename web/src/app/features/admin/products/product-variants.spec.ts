/** Variant screens (#489): attributes, groups, one group; and axe on each. */
import { signal, Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import axe from 'axe-core';
import { of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { ProductAttributesComponent } from './product-attributes.component';
import { ProductAttribute, ProductVariantService, Variant, VariantGroup } from './product-variant.service';
import { ProductService } from './product.service';
import { VariantGroupDetailComponent } from './variant-group-detail.component';
import { VariantGroupsComponent } from './variant-groups.component';

const attribute = (uid: string, name: string, ...values: string[]): ProductAttribute => ({
  uid, name, status: 'ACTIVE',
  values: values.map((value, i) => ({ uid: `${uid}-${value}`, value, sortOrder: i, status: 'ACTIVE' })),
});
const storage = attribute('S', 'Storage', '64GB', '128GB');
const colour = attribute('C', 'Colour', 'Black', 'Blue');

const variant = (gb: string, shade: string, price: string, barcode: string | null = null): Variant => ({
  productUid: `P-${gb}-${shade}`, code: 'X', name: `Phone X ${gb} ${shade}`, status: 'ACTIVE', barcode,
  attributes: [
    { attributeUid: 'S', name: 'Storage', valueUid: `S-${gb}`, value: gb },
    { attributeUid: 'C', name: 'Colour', valueUid: `C-${shade}`, value: shade },
  ],
  prices: [{ priceListUid: 'RETAIL', price: { amount: price, currency: 'TZS' } }],
});
const group = (...variants: Variant[]): VariantGroup => ({
  uid: 'G', companyId: '10', name: 'Phone X', status: 'ACTIVE', variantCount: variants.length, variants,
  attributes: [{ uid: 'S', name: 'Storage' }, { uid: 'C', name: 'Colour' }],
});

function setup<T>(type: Type<T>, opts: { canManage?: boolean; group?: VariantGroup } = {}) {
  const g = opts.group ?? group(variant('64GB', 'Black', '100', '111'), variant('64GB', 'Blue', '200'));
  const service = {
    listAttributes: vi.fn(() => of([colour, storage])),
    createAttribute: vi.fn(() => of(attribute('Z', 'Size', 'S'))),
    updateAttribute: vi.fn(() => of(colour)),
    addValue: vi.fn(() => of(attribute('C', 'Colour', 'Black', 'Blue', 'Red'))),
    updateValue: vi.fn(() => of(colour)),
    listGroups: vi.fn(() => of({ rows: [g], total: 45 })),
    getGroup: vi.fn(() => of(g)),
    createGroup: vi.fn(() => of(g)),
    updateGroup: vi.fn(() => of(g)),
    generate: vi.fn(() => of(g)),
    link: vi.fn(() => of(g)),
    unlink: vi.fn(() => of(g)),
    saveGrid: vi.fn(() => of(g)),
  };
  const products = {
    listPriceLists: vi.fn(() => of([
      { uid: 'WS', name: 'Wholesale', status: 'ACTIVE', isDefault: false },
      { uid: 'RETAIL', name: 'Retail', status: 'ACTIVE', isDefault: true },
    ])),
    listUnits: vi.fn(() => of({ rows: [{ uid: 'PCS', name: 'Piece', status: 'ACTIVE' }] })),
    list: vi.fn(() => of({ rows: [{ uid: 'OLD', code: 'O', name: 'Old phone' }] })),
  };
  TestBed.configureTestingModule({
    imports: [type],
    providers: [
      provideRouter([]),
      { provide: ProductVariantService, useValue: service },
      { provide: ProductService, useValue: products },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: ConfirmService, useValue: { confirm: vi.fn(async () => true) } },
      { provide: OrganisationService, useValue: { current: () => of({ uid: 'ORG' }) } },
      { provide: CompanyService, useValue: { list: () => of([{ id: '10', uid: 'CO', name: 'Main' }]) } },
      { provide: SessionStore, useValue: { hasPermission: () => opts.canManage ?? true, user: signal(null) } },
    ],
  });
  const fixture = TestBed.createComponent(type);
  if (type === (VariantGroupDetailComponent as unknown)) fixture.componentRef.setInput('uid', 'G');
  fixture.detectChanges();
  return { fixture, c: fixture.componentInstance, service, products };
}

async function serious(el: HTMLElement) {
  const result = await axe.run(el, { rules: { 'color-contrast': { enabled: false } } });
  return result.violations.filter((v) => ['serious', 'critical'].includes(v.impact ?? '')).map((v) => v.id);
}

const refusal = (message: string) =>
  throwError(() => new HttpErrorResponse({ status: 409, error: { errors: [message] } }));

describe('ProductAttributesComponent', () => {
  it('splits the typed values and shows the new attribute in order', () => {
    const { c, service } = setup(ProductAttributesComponent);
    c.startCreate();
    c.newName.set(' Size ');
    c.newValues.set('S, M ,, L');
    c.create();
    expect(service.createAttribute).toHaveBeenCalledWith('CO', 'Size', ['S', 'M', 'L']);
    expect(c.creating()).toBe(false);
    expect(c.rows().map((r) => r.name)).toEqual(['Colour', 'Size', 'Storage']);
  });

  it('archives a value without renaming it, and shows the reason of a refusal', () => {
    const { c, service } = setup(ProductAttributesComponent);
    c.startEdit(colour);
    c.saveValue(colour.values[0], 'Black');
    expect(service.updateValue).not.toHaveBeenCalled();
    c.saveValue(colour.values[0], 'Black', 'ARCHIVED');
    expect(service.updateValue).toHaveBeenCalledWith('C-Black', 'Black', 'ARCHIVED');
    service.addValue.mockReturnValueOnce(refusal('Blue is already in the list.'));
    c.addedValue.set('blue');
    c.addValue(colour);
    expect(c.problem()).toBe('Blue is already in the list.');
  });

  it('offers no changes without PRODUCT.MANAGE', () => {
    const { fixture } = setup(ProductAttributesComponent, { canManage: false });
    expect(fixture.nativeElement.querySelectorAll('button').length).toBe(0);
  });

  it('has no serious accessibility problems, with the editor open', async () => {
    const { fixture, c } = setup(ProductAttributesComponent);
    c.startEdit(colour);
    fixture.detectChanges();
    expect(await serious(fixture.nativeElement)).toEqual([]);
  }, 20_000);
});

describe('VariantGroupsComponent', () => {
  it('creates a group with the attributes in the order they were ticked, then opens it', () => {
    const { c, service } = setup(VariantGroupsComponent);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    c.startCreate();
    c.name.set('Phone X');
    c.create();
    expect(service.createGroup).not.toHaveBeenCalled();
    c.toggle('S');
    c.toggle('C');
    expect(c.preview()).toBe('Phone X 64GB Black');
    c.create();
    expect(service.createGroup).toHaveBeenCalledWith('CO', 'Phone X', ['S', 'C']);
    expect(navigate).toHaveBeenCalledWith(['/admin/products/variants/uid', 'G']);
  });

  it('pages through the groups', () => {
    const { c, service } = setup(VariantGroupsComponent);
    expect(c.pages()).toBe(3);
    c.load(2);
    expect(service.listGroups).toHaveBeenLastCalledWith('10', '', 2, 20);
  });

  it('has no serious accessibility problems', async () => {
    const { fixture, c } = setup(VariantGroupsComponent);
    c.startCreate();
    fixture.detectChanges();
    expect(await serious(fixture.nativeElement)).toEqual([]);
  }, 20_000);
});

describe('VariantGroupDetailComponent', () => {
  it('starts on the default price list and saves only what changed', () => {
    const { c, service } = setup(VariantGroupDetailComponent);
    expect(c.priceListUid()).toBe('RETAIL');
    c.bulkPrice.set('200');
    c.applyPriceToAll();
    c.edit(c.variants()[1], { barcode: ' 222 ' });
    expect(c.changed()).toBe(2);
    c.saveGrid();
    expect(service.saveGrid).toHaveBeenCalledWith('G', 'RETAIL', [
      { productUid: 'P-64GB-Black', price: '200' },
      { productUid: 'P-64GB-Blue', barcode: '222' },
    ]);
    expect(c.changed()).toBe(0);
  });

  it('shows the currency, and refuses one price for variants in different currencies', () => {
    const usd = variant('64GB', 'Blue', '200');
    usd.prices[0].price.currency = 'USD';
    const { c, fixture } = setup(VariantGroupDetailComponent, {
      group: group(variant('64GB', 'Black', '100'), usd),
    });
    fixture.detectChanges();
    expect(c.variants().map((v) => c.currencyOf(v))).toEqual(['TZS', 'USD']);
    expect(fixture.nativeElement.textContent).toContain('USD');
    c.bulkPrice.set('300');
    c.applyPriceToAll();
    expect(c.changed()).toBe(0);
    expect(c.problem()).toContain('different currencies');
  });

  it('drops a price typed for one list when another is picked', () => {
    const { c } = setup(VariantGroupDetailComponent);
    c.edit(c.variants()[0], { price: '999' });
    c.pickPriceList('WS');
    expect(c.changed()).toBe(0);
  });

  it('refuses a price of zero', () => {
    const { c, service } = setup(VariantGroupDetailComponent);
    c.edit(c.variants()[0], { price: '0' });
    c.saveGrid();
    expect(service.saveGrid).not.toHaveBeenCalled();
    expect(c.problem()).toContain('above zero');
  });

  it('offers only the combinations not there yet, and lets a name be changed', () => {
    const { c, service } = setup(VariantGroupDetailComponent);
    c.openAdd();
    ['S-64GB', 'S-128GB', 'C-Black'].forEach((v) => c.toggleValue(v));
    expect(c.drafts().map((d) => d.autoName)).toEqual(['Phone X 128GB Black']);
    c.toggleValue('C-Blue');
    expect(c.drafts().length).toBe(2);
    c.type(c.drafts()[0], { name: 'Phone X big' });
    c.newPrice.set('300');
    c.priceNewOnes();
    c.generate();
    expect(service.generate).toHaveBeenCalledWith('G', {
      copyFromProductUid: 'P-64GB-Black', priceListUid: 'RETAIL',
      variants: [
        { valueUids: ['S-128GB', 'C-Black'], name: 'Phone X big', price: '300', barcode: undefined },
        { valueUids: ['S-128GB', 'C-Blue'], name: undefined, price: '300', barcode: undefined },
      ],
    });
    expect(c.dialog()).toBe('');
  });

  it('needs a source or a unit for a first variant, and keeps the form open on a refusal', () => {
    const { c, service } = setup(VariantGroupDetailComponent, { group: group() });
    c.openAdd();
    c.toggleValue('S-64GB');
    c.toggleValue('C-Black');
    c.generate();
    expect(c.problem()).toContain('Choose a product to copy from');
    c.unitUid.set('PCS');
    service.generate.mockReturnValueOnce(refusal('Your plan allows 500 products.'));
    c.generate();
    expect(c.problem()).toBe('Your plan allows 500 products.');
    expect(c.dialog()).toBe('add');
  });

  it('links an existing product once every value is chosen', () => {
    const { c, service } = setup(VariantGroupDetailComponent);
    c.openLink();
    c.productSearch.set('old');
    c.findProducts();
    c.pickProduct(c.found()[0]);
    c.setLinkValue('S', 'S-128GB');
    c.link();
    expect(service.link).not.toHaveBeenCalled();
    c.setLinkValue('C', 'C-Blue');
    c.link();
    expect(service.link).toHaveBeenCalledWith('G', 'OLD', ['S-128GB', 'C-Blue']);
  });

  it('shows a saved price without the extra decimals', () => {
    const { c } = setup(VariantGroupDetailComponent);
    const v = { ...c.variants()[0], prices: [{ priceListUid: c.priceListUid(), price: { amount: '265000.0000', currency: 'TZS' } }] };
    expect(c.priceOf(v)).toBe('265000');
    v.prices[0].price.amount = '99.5000';
    expect(c.priceOf(v)).toBe('99.5');
  });

  it('takes a product out after asking', async () => {
    const { c, service } = setup(VariantGroupDetailComponent);
    await c.unlink(c.variants()[0]);
    expect(service.unlink).toHaveBeenCalledWith('G', 'P-64GB-Black');
  });

  it('is read-only without PRODUCT.MANAGE', () => {
    const { fixture } = setup(VariantGroupDetailComponent, { canManage: false });
    expect(fixture.nativeElement.querySelectorAll('button, input').length).toBe(0);
    expect(fixture.nativeElement.textContent).toContain('Phone X 64GB Blue');
  });

  it('has no serious accessibility problems, on the page and in both forms', async () => {
    const { fixture, c } = setup(VariantGroupDetailComponent);
    expect(await serious(fixture.nativeElement)).toEqual([]);
    c.openAdd();
    ['S-128GB', 'C-Black'].forEach((v) => c.toggleValue(v));
    fixture.detectChanges();
    expect(await serious(fixture.nativeElement)).toEqual([]);
    c.openLink();
    fixture.detectChanges();
    expect(await serious(fixture.nativeElement)).toEqual([]);
  }, 20_000);
});
