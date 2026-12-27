/**
 * ProductDetailComponent — Prices section specs (ADR-0048 multi-unit / per-pack pricing).
 *
 * Runs under @angular/build:unit-test with Vitest in zoneless mode. The component's
 * constructor defers init() via queueMicrotask — use vi.useFakeTimers() + vi.runAllTimersAsync()
 * (mirrors delivery-detail.component.spec.ts).
 *
 * Covers:
 *  1. The Unit select on "Set Price" renders "Base unit" plus each configured pack unit
 *     (sourced from ProductService.listBulkPacks — the product's own pack units).
 *  2. setPrice() omits unitUid from the request when Base unit is selected (back-compat).
 *  3. setPrice() includes unitUid when a pack unit is selected.
 *  4. removePrice() appends unitUid for a per-unit (pack) price row, and omits it for the
 *     base row (back-compatible).
 *  5. The prices table renders "Base" for a null-unit row and the unit name for a pack row.
 *  6. Weighed goods (ADR-0044 D-1b): toggle reveals/hides tare/scaleStep/maxSaleWeight inputs,
 *     saveWeighing() threads the request correctly (including the clear-on-off path), the
 *     read-back coerces wire numbers to strings, and a server validation error surfaces inline.
 *  7. Weighed goods client-side gate: toggle disabled + hint for a non-WEIGHT base unit,
 *     enabled for a WEIGHT base unit, and reset-on-base-unit-change.
 */
import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { SessionStore } from '../../../core/auth/session.store';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { BranchService } from '../branch/branch.service';
import { ProductService } from './product.service';
import { ProductDetailComponent } from './product-detail.component';
import type { ProductBulkPackDto, ProductPriceDto, UnitOfMeasureDto } from '../models/product.model';

// ── Fixtures ────────────────────────────────────────────────────────────────────

const ORG = { uid: 'ORG1', id: '1', name: 'Acme' };
const CO = { uid: 'CO1', id: '10', name: 'Main Co', organisationId: '1', code: 'CO1', legalName: null, taxId: null, timeZone: 'Africa/Dar_es_Salaam', status: 'ACTIVE' };

const PRODUCT = {
  id: '100', uid: 'PUID1', companyId: '10', code: 'PROD-0001', name: 'Widget',
  description: null, type: 'GOODS' as const, sellable: true, stockable: true,
  baseUnitUid: 'U1', baseUnitCode: 'PCS', baseUnitName: 'Pieces',
  cost: null, vatStatus: 'STANDARD' as const, status: 'ACTIVE' as const,
  version: null, createdAt: null, createdBy: null, updatedAt: null, updatedBy: null,
};

// PRODUCT's base unit (U1, PCS) is a COUNT unit; U3 (KG) is the WEIGHT unit used to enable
// the "Sold by weight" toggle in the client-side gating specs.
const UNIT_PCS: UnitOfMeasureDto = {
  id: '1', uid: 'U1', companyId: '10', code: 'PCS', name: 'Pieces', status: 'ACTIVE',
  dimensionType: 'COUNT', version: null, createdAt: null, createdBy: null, updatedAt: null, updatedBy: null,
};
const UNIT_KG: UnitOfMeasureDto = {
  id: '3', uid: 'U3', companyId: '10', code: 'KG', name: 'Kilograms', status: 'ACTIVE',
  dimensionType: 'WEIGHT', version: null, createdAt: null, createdBy: null, updatedAt: null, updatedBy: null,
};

const BULK_PACK_CARTON: ProductBulkPackDto = {
  id: '1', uid: 'BP1', productId: '100',
  unitUid: 'U2', unitCode: 'CTN', unitName: 'Carton', factorToBase: '12',
};

const PRICE_LIST = {
  id: '1', uid: 'PL1', companyId: '10', code: 'DEFAULT', name: 'Default List',
  isDefault: true, status: 'ACTIVE', version: null, createdAt: null, createdBy: null,
  updatedAt: null, updatedBy: null,
};

const BASE_PRICE_ROW: ProductPriceDto = {
  id: '1', productId: '100', priceListId: '1', priceListUid: 'PL1',
  priceListCode: 'DEFAULT', priceListName: 'Default List', companyId: '10',
  price: { amount: '1000.00', currency: 'TZS' },
  unitUid: null, unitCode: null, unitName: null,
};

const PACK_PRICE_ROW: ProductPriceDto = {
  id: '2', productId: '100', priceListId: '1', priceListUid: 'PL1',
  priceListCode: 'DEFAULT', priceListName: 'Default List', companyId: '10',
  price: { amount: '11000.00', currency: 'TZS' },
  unitUid: 'U2', unitCode: 'CTN', unitName: 'Carton',
};

type MockSvc = Record<string, ReturnType<typeof vi.fn>>;

function makeSessionStore() {
  return {
    hasPermission: vi.fn(() => true),
    isAuthenticated: signal(true),
    user: signal(null),
    permissions: signal([]),
    activeBranchUid: signal<string | null>(null),
  };
}

function makeProductService(overrides: Partial<MockSvc> = {}): MockSvc {
  return {
    getByUid: vi.fn(() => of(PRODUCT)),
    listUnits: vi.fn(() => of({ rows: [UNIT_PCS, UNIT_KG], meta: { page: 0, size: 200, totalElements: 2, totalPages: 1, hasNext: false } })),
    listBarcodes: vi.fn(() => of([])),
    listBulkPacks: vi.fn(() => of([BULK_PACK_CARTON])),
    listPrices: vi.fn(() => of([BASE_PRICE_ROW, PACK_PRICE_ROW])),
    listPriceLists: vi.fn(() => of([PRICE_LIST])),
    listComponents: vi.fn(() => of([])),
    recipeCard: vi.fn(() => of({
      productUid: 'PUID1', productName: 'Widget', sellingPrice: null, currency: null, netPrice: null, cost: null,
      marginAmount: null, foodCostPercent: null, components: [], missingCost: [],
    })),
    listBranches: vi.fn(() => of([])),
    setPrice: vi.fn(() => of(BASE_PRICE_ROW)),
    removePrice: vi.fn(() => of(undefined)),
    setWeighing: vi.fn(() => of(PRODUCT)),
    ...overrides,
  };
}

function asMock(token: unknown): MockSvc {
  return token as unknown as MockSvc;
}

function makeBed(productServiceOverrides: Partial<MockSvc> = {}) {
  TestBed.configureTestingModule({
    imports: [ProductDetailComponent],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: ProductService, useValue: makeProductService(productServiceOverrides) },
      { provide: OrganisationService, useValue: { current: vi.fn(() => of(ORG)) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([CO])) } },
      { provide: BranchService, useValue: { list: vi.fn(() => of([])) } },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: SessionStore, useValue: makeSessionStore() },
    ],
  });
}

async function createDetail() {
  const fixture = TestBed.createComponent(ProductDetailComponent);
  fixture.componentRef.setInput('uid', 'PUID1');
  await vi.runAllTimersAsync();
  fixture.detectChanges();
  return fixture;
}

// ── 1 + 5. Unit select + table rendering ────────────────────────────────────────

describe('ProductDetailComponent — Prices: unit select + table rendering', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('renders "Base unit" plus each configured pack unit in the Unit select', async () => {
    makeBed();
    const fixture = await createDetail();

    const select: HTMLSelectElement | null = fixture.nativeElement.querySelector('#newPriceUnit');
    expect(select).toBeTruthy();
    const optionLabels = Array.from(select!.options).map((o) => o.textContent?.trim());
    expect(optionLabels).toContain('Base unit');
    expect(optionLabels).toContain('Carton');
  });

  it('labels the Unit select for accessibility', async () => {
    makeBed();
    const fixture = await createDetail();

    const label: HTMLLabelElement | null = fixture.nativeElement.querySelector('label[for="newPriceUnit"]');
    expect(label?.textContent?.trim()).toBe('Unit');
  });

  it('renders "Base" for a null-unit price row and the unit name for a pack row', async () => {
    makeBed();
    const fixture = await createDetail();

    const cells: string[] = Array.from(fixture.nativeElement.querySelectorAll('.erp-table tbody tr'))
      .map((row) => (row as HTMLElement).textContent ?? '');
    expect(cells.some((t) => t.includes('Base'))).toBe(true);
    expect(cells.some((t) => t.includes('Carton'))).toBe(true);
  });
});

// ── Way to the full form, the only place that switches lot, serial and expiry tracking ──

describe('ProductDetailComponent — full product form link', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  const link = (el: HTMLElement) => el.querySelector('a[href="/admin/products/master/uid/PUID1"]');

  it('opens this product in the full form', async () => {
    makeBed();
    const fixture = await createDetail();
    expect(link(fixture.nativeElement)?.textContent?.trim()).toBe('Full product form');
  });

  it('is not offered to someone who may not change products', async () => {
    makeBed();
    vi.mocked(TestBed.inject(SessionStore).hasPermission).mockReturnValue(false);
    const fixture = await createDetail();
    expect(link(fixture.nativeElement)).toBeNull();
  });
});

// ── 2 + 3. setPrice() unitUid threading ─────────────────────────────────────────

describe('ProductDetailComponent — setPrice() unitUid threading', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('omits unitUid from the request when Base unit is selected (back-compat)', async () => {
    makeBed();
    const fixture = await createDetail();
    const comp = fixture.componentInstance;
    const svc = asMock(TestBed.inject(ProductService));

    comp.newPriceListUid.set('PL1');
    comp.newPriceAmount.set('1500.00');
    // newPriceUnitUid left at its default '' (Base unit).
    comp.setPrice();
    await vi.runAllTimersAsync();

    expect(svc['setPrice']).toHaveBeenCalledTimes(1);
    const [, request] = svc['setPrice'].mock.calls[0];
    expect(request.priceListUid).toBe('PL1');
    expect('unitUid' in request).toBe(false);
  });

  it('includes unitUid in the request when a pack unit is selected', async () => {
    makeBed();
    const fixture = await createDetail();
    const comp = fixture.componentInstance;
    const svc = asMock(TestBed.inject(ProductService));

    comp.newPriceListUid.set('PL1');
    comp.newPriceAmount.set('11000.00');
    comp.newPriceUnitUid.set('U2');
    comp.setPrice();
    await vi.runAllTimersAsync();

    expect(svc['setPrice']).toHaveBeenCalledTimes(1);
    const [, request] = svc['setPrice'].mock.calls[0];
    expect(request.priceListUid).toBe('PL1');
    expect(request.unitUid).toBe('U2');
  });

  it('resets newPriceUnitUid to Base after a successful set', async () => {
    makeBed();
    const fixture = await createDetail();
    const comp = fixture.componentInstance;

    comp.newPriceListUid.set('PL1');
    comp.newPriceAmount.set('11000.00');
    comp.newPriceUnitUid.set('U2');
    comp.setPrice();
    await vi.runAllTimersAsync();

    expect(comp.newPriceUnitUid()).toBe('');
  });
});

// ── 4. removePrice() unitUid query param ────────────────────────────────────────

describe('ProductDetailComponent — removePrice() unitUid threading', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('calls removePrice with the unitUid for a per-unit (pack) price row', async () => {
    makeBed();
    const fixture = await createDetail();
    const comp = fixture.componentInstance;
    const svc = asMock(TestBed.inject(ProductService));

    comp.removePrice(PACK_PRICE_ROW);
    await vi.runAllTimersAsync();

    expect(svc['removePrice']).toHaveBeenCalledWith('PUID1', 'PL1', 'U2');
  });

  it('calls removePrice without a unitUid for the base price row (back-compatible)', async () => {
    makeBed();
    const fixture = await createDetail();
    const comp = fixture.componentInstance;
    const svc = asMock(TestBed.inject(ProductService));

    comp.removePrice(BASE_PRICE_ROW);
    await vi.runAllTimersAsync();

    expect(svc['removePrice']).toHaveBeenCalledWith('PUID1', 'PL1', undefined);
  });
});

// ── Weighed goods (ADR-0044 D-1b) ───────────────────────────────────────────────
// PRODUCT's base unit (U1) is PCS/COUNT, so the toggle is disabled by default in this fixture —
// tests that need it "on" first call onBaseUnitChange('U3') to select the KG/WEIGHT unit.

describe('ProductDetailComponent — Weighed goods', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('hides the tare/scale-step/max-weight inputs until "Sold by weight" is toggled on', async () => {
    makeBed();
    const fixture = await createDetail();
    const comp = fixture.componentInstance;
    comp.onBaseUnitChange('U3'); // KG/WEIGHT — enables the toggle
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('#fWeighed')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('#fTareWeight')).toBeNull();
    expect(fixture.nativeElement.querySelector('#fScaleStep')).toBeNull();
    expect(fixture.nativeElement.querySelector('#fMaxSaleWeight')).toBeNull();

    comp.onWeighedToggle(true);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('#fTareWeight')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('#fScaleStep')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('#fMaxSaleWeight')).toBeTruthy();

    comp.onWeighedToggle(false);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('#fTareWeight')).toBeNull();
  });

  it('saveWeighing() posts weighed=true with the trimmed tare/scaleStep/maxSaleWeight', async () => {
    makeBed();
    const fixture = await createDetail();
    const comp = fixture.componentInstance;
    const svc = asMock(TestBed.inject(ProductService));

    comp.onBaseUnitChange('U3'); // KG/WEIGHT
    comp.onWeighedToggle(true);
    comp.fTareWeight.set(' 0.050 ');
    comp.fScaleStep.set(' 0.005 ');
    comp.fMaxSaleWeight.set(' 25 ');
    comp.saveWeighing();
    await vi.runAllTimersAsync();

    expect(svc['setWeighing']).toHaveBeenCalledWith('PUID1', {
      weighed: true,
      tareWeight: '0.050',
      scaleStep: '0.005',
      maxSaleWeight: '25',
    });
  });

  it('saveWeighing() sends nulls for tare/scaleStep/maxSaleWeight when unmarking as weighed', async () => {
    makeBed();
    const fixture = await createDetail();
    const comp = fixture.componentInstance;
    const svc = asMock(TestBed.inject(ProductService));

    // Leftover text in the fields must not leak through once weighed is turned off.
    comp.fTareWeight.set('0.050');
    comp.onWeighedToggle(false);
    comp.saveWeighing();
    await vi.runAllTimersAsync();

    expect(svc['setWeighing']).toHaveBeenCalledWith('PUID1', {
      weighed: false,
      tareWeight: null,
      scaleStep: null,
      maxSaleWeight: null,
    });
  });

  it('reflects the returned values after a successful save, coercing the wire numbers to strings', async () => {
    // Real wire shape: BigDecimal fields come back as JSON numbers, not strings — patchWeighingForm
    // must String()-coerce them or a later .trim() on the signal would throw (wire-number-vs-string).
    const updated = {
      ...PRODUCT,
      baseUnitUid: 'U3', baseUnitCode: 'KG', baseUnitName: 'Kilograms',
      weighed: true,
      tareWeight: 0.05 as unknown as string,
      scaleStep: 0.005 as unknown as string,
      maxSaleWeight: 25 as unknown as string,
    };
    makeBed({ setWeighing: vi.fn(() => of(updated)) });
    const fixture = await createDetail();
    const comp = fixture.componentInstance;

    comp.onBaseUnitChange('U3'); // KG/WEIGHT
    comp.onWeighedToggle(true);
    comp.saveWeighing();
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect(comp.fWeighed()).toBe(true);
    expect(comp.fTareWeight()).toBe('0.05');
    expect(comp.fScaleStep()).toBe('0.005');
    expect(comp.fMaxSaleWeight()).toBe('25');
    // Must not throw when trimmed again (e.g. a subsequent save without editing the field).
    expect(() => comp.fTareWeight().trim()).not.toThrow();
  });

  it('surfaces the server validation message inline on a failed save', async () => {
    const error = new HttpErrorResponse({
      status: 422,
      error: { errors: ['A weighed product must use a weight base unit such as kilograms.'] },
    });
    makeBed({ setWeighing: vi.fn(() => throwError(() => error)) });
    const fixture = await createDetail();
    const comp = fixture.componentInstance;

    comp.onBaseUnitChange('U3'); // KG/WEIGHT — otherwise onWeighedToggle(true) would no-op
    comp.onWeighedToggle(true);
    comp.saveWeighing();
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect(comp.weighingError()).toBe('A weighed product must use a weight base unit such as kilograms.');
    expect(comp.savingWeighing()).toBe(false);
    const alertEl = fixture.nativeElement.querySelector('form[aria-label="Configure weighed goods"] [role="alert"]');
    expect(alertEl?.textContent).toContain('A weighed product must use a weight base unit');
  });
});

// ── Weighed goods: client-side base-unit gate ───────────────────────────────────

describe('ProductDetailComponent — Weighed goods base-unit gate', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('disables the toggle and shows a hint for the product\'s default (COUNT) base unit', async () => {
    makeBed();
    const fixture = await createDetail();
    const comp = fixture.componentInstance;

    expect(comp.baseUnitIsWeight()).toBe(false);
    const toggle: HTMLInputElement | null = fixture.nativeElement.querySelector('#fWeighed');
    expect(toggle?.disabled).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('Choose a weight base unit');
  });

  it('enables the toggle once a WEIGHT base unit is selected', async () => {
    makeBed();
    const fixture = await createDetail();
    const comp = fixture.componentInstance;

    comp.onBaseUnitChange('U3'); // KG/WEIGHT
    fixture.detectChanges();

    // baseUnitIsWeight is what drives the toggle's [disabled]; assert the gate signal + that the hint
    // is gone. (The rendered `disabled` on the [ngModel] control also folds in forms/CD timing, so it
    // isn't a clean synchronous read of the gate.)
    expect(comp.baseUnitIsWeight()).toBe(true);
    expect(fixture.nativeElement.textContent).not.toContain('Choose a weight base unit');
  });

  it('ignores onWeighedToggle(true) while the base unit is not a WEIGHT unit (backstop)', async () => {
    makeBed();
    const fixture = await createDetail();
    const comp = fixture.componentInstance;

    comp.onWeighedToggle(true); // base unit is still U1/PCS/COUNT
    expect(comp.fWeighed()).toBe(false);
  });

  it('resets "Sold by weight" off when the base unit changes away from WEIGHT', async () => {
    makeBed();
    const fixture = await createDetail();
    const comp = fixture.componentInstance;

    comp.onBaseUnitChange('U3'); // KG/WEIGHT
    comp.onWeighedToggle(true);
    expect(comp.fWeighed()).toBe(true);

    comp.onBaseUnitChange('U1'); // back to PCS/COUNT
    expect(comp.fWeighed()).toBe(false);
  });
});

// ── Bulk packs: correcting a mistyped pack size in place ────────────────────────
// The client set CARTON = 48 and OUTER = 4 and had no way to fix either from this screen —
// Remove + re-add was the only route, and it takes the pack's prices with it.

describe('ProductDetailComponent — Bulk pack inline size edit', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  function bedWithUpdate(updateBulkPack: ReturnType<typeof vi.fn>) {
    makeBed({ updateBulkPack, removeBulkPack: vi.fn(() => of(undefined)) });
  }

  it('offers an "Edit size" action on every pack row', async () => {
    bedWithUpdate(vi.fn(() => of({ ...BULK_PACK_CARTON, factorToBase: '48' })));
    const fixture = await createDetail();

    const labels = Array.from(fixture.nativeElement.querySelectorAll('button'))
      .map((b) => (b as HTMLButtonElement).textContent?.trim());
    expect(labels).toContain('Edit size');
  });

  it('opens the row for editing seeded with the stored factor, and coerces a wire number', async () => {
    bedWithUpdate(vi.fn(() => of(BULK_PACK_CARTON)));
    const fixture = await createDetail();
    const comp = fixture.componentInstance;

    // factorToBase is BigDecimal on the wire ⇒ a JSON number, not a string.
    comp.startEditBulkPack({ ...BULK_PACK_CARTON, factorToBase: 12 as unknown as string });
    fixture.detectChanges();

    expect(comp.editingBulkPackUid()).toBe('BP1');
    expect(comp.editBulkPackFactor()).toBe('12');
    const input: HTMLInputElement | null = fixture.nativeElement.querySelector(
      'input[aria-label="How many Pieces make one Carton"]',
    );
    expect(input).toBeTruthy();
  });

  it('reads the typed correction back in words so a reversed entry is obvious', async () => {
    bedWithUpdate(vi.fn(() => of(BULK_PACK_CARTON)));
    const fixture = await createDetail();
    const comp = fixture.componentInstance;

    comp.startEditBulkPack(BULK_PACK_CARTON);
    comp.editBulkPackFactor.set('48');
    expect(comp.editBulkPackSizeInWords()).toBe('1 Carton = 48 Pieces');
  });

  it('saves the corrected factor and re-reads the list from the server', async () => {
    const updateBulkPack = vi.fn(() => of({ ...BULK_PACK_CARTON, factorToBase: '48' }));
    bedWithUpdate(updateBulkPack);
    const fixture = await createDetail();
    const comp = fixture.componentInstance;
    const svc = asMock(TestBed.inject(ProductService));
    const readsBefore = svc['listBulkPacks'].mock.calls.length;

    comp.startEditBulkPack(BULK_PACK_CARTON);
    comp.editBulkPackFactor.set('48');
    comp.saveBulkPackFactor(BULK_PACK_CARTON);
    await vi.runAllTimersAsync();

    expect(updateBulkPack).toHaveBeenCalledWith('PUID1', 'BP1', '48');
    expect(svc['listBulkPacks'].mock.calls.length).toBe(readsBefore + 1);
    expect(comp.editingBulkPackUid()).toBeNull();
  });

  it('renders the SOFT warnings the save response carries', async () => {
    bedWithUpdate(
      vi.fn(() =>
        of({
          ...BULK_PACK_CARTON,
          factorToBase: '0.25',
          warnings: ['A Carton smaller than one Piece is unusual — check the direction.'],
        }),
      ),
    );
    const fixture = await createDetail();
    const comp = fixture.componentInstance;

    comp.startEditBulkPack(BULK_PACK_CARTON);
    comp.editBulkPackFactor.set('0.25');
    comp.saveBulkPackFactor(BULK_PACK_CARTON);
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect(comp.bulkPackEditWarnings().length).toBe(1);
    expect(fixture.nativeElement.textContent).toContain('check the direction');
  });

  it('rejects a zero or non-numeric factor without calling the server', async () => {
    const updateBulkPack = vi.fn(() => of(BULK_PACK_CARTON));
    bedWithUpdate(updateBulkPack);
    const fixture = await createDetail();
    const comp = fixture.componentInstance;

    comp.startEditBulkPack(BULK_PACK_CARTON);
    comp.editBulkPackFactor.set('0');
    comp.saveBulkPackFactor(BULK_PACK_CARTON);

    expect(updateBulkPack).not.toHaveBeenCalled();
    expect(comp.bulkPackEditError()).toBe('The pack size must be a number greater than zero.');
  });

  it('surfaces a server rejection inline and keeps the row open to retry', async () => {
    const updateBulkPack = vi.fn(() =>
      throwError(() => new HttpErrorResponse({
        status: 400,
        error: { data: null, errors: ['This pack unit is in use on an unposted document.'] },
      })),
    );
    bedWithUpdate(updateBulkPack);
    const fixture = await createDetail();
    const comp = fixture.componentInstance;

    comp.startEditBulkPack(BULK_PACK_CARTON);
    comp.editBulkPackFactor.set('48');
    comp.saveBulkPackFactor(BULK_PACK_CARTON);
    await vi.runAllTimersAsync();

    expect(comp.bulkPackEditError()).toBe('This pack unit is in use on an unposted document.');
    expect(comp.editingBulkPackUid()).toBe('BP1');
    expect(comp.savingBulkPackEdit()).toBe(false);
  });

  it('cancel closes the editor without touching the server', async () => {
    const updateBulkPack = vi.fn(() => of(BULK_PACK_CARTON));
    bedWithUpdate(updateBulkPack);
    const fixture = await createDetail();
    const comp = fixture.componentInstance;

    comp.startEditBulkPack(BULK_PACK_CARTON);
    comp.editBulkPackFactor.set('999');
    comp.cancelEditBulkPack();

    expect(comp.editingBulkPackUid()).toBeNull();
    expect(updateBulkPack).not.toHaveBeenCalled();
  });
});

// ── PRD-05 / PRD-33: saving must not wipe planning fields or the 18+ flag ───────

describe('ProductDetailComponent — save() keeps loaded fields (PRD-05, PRD-33)', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('sends the restriction and passes loaded reorder/supplier/lead-time through', async () => {
    const loaded = {
      ...PRODUCT, restrictedKind: 'AGE_18' as const, reorderLevel: 12 as unknown as string,
      leadTimeDays: 5, preferredSupplierId: '77', purchasable: true,
    };
    makeBed({ getByUid: vi.fn(() => of(loaded)), update: vi.fn(() => of(loaded)) });
    const fixture = await createDetail();
    const comp = fixture.componentInstance;
    const svc = asMock(TestBed.inject(ProductService));

    expect(comp.fRestrictedKind()).toBe('AGE_18');
    comp.fName.set('Widget renamed');
    comp.save();
    await vi.runAllTimersAsync();

    const [, request] = svc['update'].mock.calls[0];
    expect(request.restrictedKind).toBe('AGE_18');
    expect(request.reorderLevel).toBe('12');
    expect(request.leadTimeDays).toBe(5);
    expect(request.preferredSupplierId).toBe('77');
  });

  it('offers a labelled age-restriction select', async () => {
    makeBed();
    const fixture = await createDetail();
    expect(fixture.nativeElement.querySelector('label[for="fRestrictedKind"]')).toBeTruthy();
    expect(fixture.nativeElement.querySelector('#fRestrictedKind')).toBeTruthy();
  });
});

// ── ADR-0085 B-3: usable part and made in batches ───────────────────────────────

describe('ProductDetailComponent — recipe yield and batches (ADR-0085)', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  const COMPONENT = {
    id: '1', composedProductId: '100', componentProductId: '9', componentProductUid: 'I1',
    componentProductCode: 'BEEF', componentProductName: 'Beef', quantity: '0.2', yieldPercent: 80,
  };

  it('offers "Made in batches" only with a recipe, and saves it', async () => {
    makeBed({ listComponents: vi.fn(() => of([COMPONENT])), update: vi.fn(() => of(PRODUCT)) });
    const fixture = await createDetail();
    const svc = asMock(TestBed.inject(ProductService));
    expect(fixture.nativeElement.querySelector('#fMadeInBatches')).toBeTruthy();
    expect(fixture.nativeElement.textContent).toContain('80%');
    expect(svc['recipeCard']).toHaveBeenCalledWith('PUID1', null);
    fixture.componentInstance.fMadeInBatches.set(true);
    fixture.componentInstance.save();
    expect(svc['update'].mock.calls[0][1].madeInBatches).toBe(true);
  });

  it('leaves the flag out for a product without a recipe', async () => {
    makeBed({ update: vi.fn(() => of(PRODUCT)) });
    const fixture = await createDetail();
    expect(fixture.nativeElement.querySelector('#fMadeInBatches')).toBeNull();
    fixture.componentInstance.save();
    expect(asMock(TestBed.inject(ProductService))['update'].mock.calls[0][1]).not.toHaveProperty('madeInBatches');
  });

  it('adds and changes a component with its usable part, refusing one outside 0 to 100', async () => {
    makeBed({
      listComponents: vi.fn(() => of([COMPONENT])),
      addComponent: vi.fn(() => of(COMPONENT)),
      updateComponent: vi.fn(() => of(COMPONENT)),
    });
    const fixture = await createDetail();
    const comp = fixture.componentInstance;
    const svc = asMock(TestBed.inject(ProductService));
    comp.selectedComponent.set({ uid: 'I2', label: 'Rice' });
    comp.newComponentQuantity.set('1');
    comp.newComponentYield.set('120');
    comp.addComponent();
    expect(comp.componentFormError()).toContain('at most 100');
    comp.newComponentYield.set('');
    comp.addComponent();
    expect(svc['addComponent']).toHaveBeenCalledWith('PUID1', { componentProductUid: 'I2', quantity: '1' });

    comp.startComponentEdit(COMPONENT);
    fixture.detectChanges();
    expect(comp.editComponentYield()).toBe('80');
    comp.editComponentYield.set('75');
    comp.saveComponentEdit();
    expect(svc['updateComponent']).toHaveBeenCalledWith('PUID1', 'I1', { quantity: '0.2', yieldPercent: 75 });
    expect(comp.editingComponentUid()).toBeNull();
  });
});

// ── PRD-06: a crate barcode must carry its unit ─────────────────────────────────

describe('ProductDetailComponent — addBarcode() unit binding (PRD-06)', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('offers the pack units in a labelled "Rings up as" select', async () => {
    makeBed({ addBarcode: vi.fn(() => of({})) });
    const fixture = await createDetail();
    const select: HTMLSelectElement | null = fixture.nativeElement.querySelector('#newBarcodeUnit');
    expect(select).toBeTruthy();
    const labels = Array.from(select!.options).map((o) => o.textContent?.trim());
    expect(labels).toContain('Base unit');
    expect(labels.some((l) => l?.startsWith('Carton'))).toBe(true);
    expect(fixture.nativeElement.querySelector('label[for="newBarcodeUnit"]')).toBeTruthy();
  });

  it('sends unitUid (not uomUid) when a pack unit is chosen', async () => {
    makeBed({ addBarcode: vi.fn(() => of({})) });
    const fixture = await createDetail();
    const comp = fixture.componentInstance;
    const svc = asMock(TestBed.inject(ProductService));

    comp.newBarcode.set('6001234567890');
    comp.newBarcodeUnitUid.set('U2');
    comp.addBarcode();
    await vi.runAllTimersAsync();

    const [, request] = svc['addBarcode'].mock.calls[0];
    expect(request.unitUid).toBe('U2');
    expect('uomUid' in request).toBe(false);
  });

  it('omits unitUid for a base-unit barcode', async () => {
    makeBed({ addBarcode: vi.fn(() => of({})) });
    const fixture = await createDetail();
    const comp = fixture.componentInstance;
    const svc = asMock(TestBed.inject(ProductService));

    comp.newBarcode.set('6001234567890');
    comp.addBarcode();
    await vi.runAllTimersAsync();

    const [, request] = svc['addBarcode'].mock.calls[0];
    expect('unitUid' in request).toBe(false);
  });
});

describe('ProductDetailComponent — branch menu card (ADR-0073)', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  const BRANCH = { id: '5', uid: 'B5', code: 'BR5', name: 'Mikocheni' };

  async function setup(setBranchMenu: ReturnType<typeof vi.fn>) {
    makeBed({
      listBranches: vi.fn(() => of([{ branchId: '5', assignedAt: null, assignedBy: null, active: true, branchPrice: 2500 }])),
      setBranchMenu,
    });
    TestBed.overrideProvider(BranchService, { useValue: { list: vi.fn(() => of([BRANCH])) } });
    return createDetail();
  }

  it('labels the Sold here / Price here inputs and shows the saved price', async () => {
    const fixture = await setup(vi.fn(() => of([])));
    const price: HTMLInputElement | null = fixture.nativeElement.querySelector('#priceHere_5');
    expect(price?.value).toBe('2500');
    expect(fixture.nativeElement.querySelector('label[for="priceHere_5"]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('label[for="soldHere_5"]')).not.toBeNull();
  });

  it('saves through PUT branch-menu, clearing the price when emptied', async () => {
    const setBranchMenu = vi.fn(() => of([{ branchId: '5', assignedAt: null, assignedBy: null, active: false }]));
    const fixture = await setup(setBranchMenu);
    const comp = fixture.componentInstance;
    const pb = comp.branches()[0]!;

    comp.editBranch(pb, { sold: false, price: '' });
    comp.saveBranchMenu(pb);

    expect(setBranchMenu).toHaveBeenCalledWith(expect.any(String), { branchUid: 'B5', soldHere: false, clearPrice: true });
    expect(comp.branches()[0]!.active).toBe(false);
    expect(comp.branchDirty(comp.branches()[0]!)).toBe(false);
  });

  it('sends the typed price', async () => {
    const setBranchMenu = vi.fn(() => of([]));
    const fixture = await setup(setBranchMenu);
    const comp = fixture.componentInstance;
    comp.editBranch(comp.branches()[0]!, { price: '3000' });
    comp.saveBranchMenu(comp.branches()[0]!);
    expect(setBranchMenu).toHaveBeenCalledWith(expect.any(String), { branchUid: 'B5', soldHere: true, price: '3000' });
  });
});

// ── Archive confirmation ────────────────────────────────────────────────────────

describe('ProductDetailComponent — archive() confirmation', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('does not archive when the user answers "no" to the confirmation', async () => {
    makeBed({ archive: vi.fn(() => of(PRODUCT)) } as Partial<MockSvc>);
    TestBed.overrideProvider(ConfirmService, { useValue: { confirm: () => Promise.resolve(false) } });
    const fixture = await createDetail();
    const comp = fixture.componentInstance;
    const svc = asMock(TestBed.inject(ProductService));

    await comp.archive();

    expect(svc['archive']).not.toHaveBeenCalled();
    expect(comp.archiving()).toBe(false);
  });
});
