/**
 * ProductMasterComponent — unit tests.
 *
 * Runs under @angular/build:unit-test with Vitest in zoneless mode.
 * Angular fakeAsync is unavailable — uses vi.useFakeTimers() + vi.runAllTimersAsync()
 * (mirrors the pattern in agent-list.component.spec.ts and product-list.component.spec.ts).
 *
 * Covers:
 *  1. Create mode: calls productService.create (anchor) on save, then sub-resource calls.
 *  2. Default price-list resolution: 'DEFAULT' code wins; single list wins; else empty.
 *  3. All-branches toggle: assigns every branch; when deselected a branch the toggle clears.
 *  4. BR-PROD-01: SERVICE forces stockable=false on the create payload.
 *  5. Anchor failure stops the sequence — no sub-steps called.
 *  6. Sub-step (price) failure: section marked failed, product uid still present.
 *  7. Edit mode: calls productService.update (not create).
 *  8. Opening stock: skipped when qty is blank / non-positive / type=SERVICE.
 *  9. Barcode primary enforcement: first row auto-primary; setPrimaryBarcode transfers flag.
 * 10. Form validation: name required; base unit required.
 * 11. Full happy-path: all sections done.
 * 12. Weighed goods (ADR-0044 D-1b): setWeighing is skipped when the toggle is off; called with
 *     the newly-created uid when it's on; a weighing-only failure doesn't undo/hide the already-
 *     saved product (fails only that section).
 */

import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { delay, of, throwError } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { BranchService } from '../branch/branch.service';
import { SupplierService } from '../parties/supplier.service';
import { StockService } from '../stock/stock.service';
import { RestaurantService } from '../restaurant/restaurant.service';
import { ProductService } from './product.service';
import { ProductMasterComponent } from './product-master.component';
import type { PriceListDto, UnitOfMeasureDto } from '../models/product.model';
import type { Branch } from '../models/branch.model';

// ── Stubs ─────────────────────────────────────────────────────────────────────

type MockSvc = Record<string, ReturnType<typeof vi.fn>>;

const ORG = { uid: 'ORG1', id: '1', name: 'Acme' };
const CO  = { uid: 'CO1', id: '10', name: 'Main Co' };

function makeUnit(uid: string, code: string, dimensionType: UnitOfMeasureDto['dimensionType'] = 'COUNT'): UnitOfMeasureDto {
  return { id: uid, uid, companyId: '10', code, name: code, status: 'ACTIVE', dimensionType,
    version: null, createdAt: null, createdBy: null, updatedAt: null, updatedBy: null };
}
function makePriceList(uid: string, code: string, isDefault = false): PriceListDto {
  return { id: uid, uid, companyId: '10', code, name: code, priceIncludesVat: true, isDefault,
    status: 'ACTIVE', version: null, createdAt: null, createdBy: null, updatedAt: null, updatedBy: null };
}
function makeBranch(uid: string, code: string): Branch {
  return { id: uid, uid, companyId: '10', companyUid: 'CO1', code, name: code,
    timeZone: 'Africa/Dar_es_Salaam', isDefault: false, status: 'ACTIVE' };
}

const UNIT_PCS          = makeUnit('U1', 'PCS');           // COUNT — the default create-mode base unit
const UNIT_CTN          = makeUnit('U2', 'CTN');
const UNIT_KG           = makeUnit('U3', 'KG', 'WEIGHT');   // WEIGHT — enables "Sold by weight"
const PRICE_LIST_DEFAULT = makePriceList('PL1', 'DEFAULT', false);
const PRICE_LIST_RETAIL  = makePriceList('PL2', 'RETAIL', false);
const PRICE_LIST_ONLY    = makePriceList('PL3', 'STANDARD', false);
const BRANCH_A           = makeBranch('B1', 'BR-A');
const BRANCH_B           = makeBranch('B2', 'BR-B');

const CREATED_PRODUCT = {
  id: '100', uid: 'PUID1', companyId: '10', code: 'PROD-0001', name: 'Widget',
  type: 'GOODS' as const, sellable: true, stockable: true,
  baseUnitUid: 'U1', baseUnitCode: 'PCS', baseUnitName: 'Pieces',
  cost: null, vatStatus: 'STANDARD' as const, status: 'ACTIVE' as const,
  version: null, createdAt: null, createdBy: null, updatedAt: null, updatedBy: null,
};

function makeSessionStore(activeBranchUid = 'B1') {
  return {
    hasPermission: vi.fn(() => true),
    isAuthenticated: signal(true),
    user: signal(null),
    permissions: signal([]),
    activeBranchUid: signal<string | null>(activeBranchUid),
  };
}

function makeProductService(overrides: Partial<MockSvc> = {}): MockSvc {
  return {
    create:         vi.fn(() => of(CREATED_PRODUCT)),
    update:         vi.fn(() => of(CREATED_PRODUCT)),
    getByUid:       vi.fn(() => of(CREATED_PRODUCT)),
    listUnits:      vi.fn(() => of({ rows: [UNIT_PCS, UNIT_CTN, UNIT_KG],
      meta: { page: 0, size: 200, totalElements: 3, totalPages: 1, hasNext: false } })),
    listPriceLists: vi.fn(() => of([PRICE_LIST_DEFAULT, PRICE_LIST_RETAIL])),
    listCategories: vi.fn(() => of([])),
    listBarcodes:   vi.fn(() => of([])),
    listBulkPacks:  vi.fn(() => of([])),
    listPrices:     vi.fn(() => of([])),
    listBranches:   vi.fn(() => of([])),
    setPrice:       vi.fn(() => of({})),
    addBarcode:     vi.fn(() => of({})),
    addBulkPack:    vi.fn(() => of({})),
    assignBranch:   vi.fn(() => of({})),
    setWeighing:    vi.fn(() => of(CREATED_PRODUCT)),
    ...overrides,
  };
}

/** Cast an injected token to MockSvc for assertion. */
function asMock(token: unknown): MockSvc {
  return token as unknown as MockSvc;
}

interface BedOptions {
  productServiceOverrides?: Partial<MockSvc>;
  activeBranchUid?: string;
  openingBalance?: ReturnType<typeof vi.fn>;
  /** Restaurant stations/routes of the active branch; absent = a shop (no stations). */
  restaurant?: Partial<MockSvc>;
  /** Permissions the session holds; absent = all of them. */
  permissions?: string[];
}

/** Configure TestBed and return the openingBalance spy for assertions. */
function makeBed(opts: BedOptions = {}): ReturnType<typeof vi.fn> {
  const openingBalance = opts.openingBalance ?? vi.fn(() => of({}));
  TestBed.configureTestingModule({
    imports: [ProductMasterComponent],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: ProductService,
        useValue: makeProductService(opts.productServiceOverrides ?? {}) },
      { provide: OrganisationService,
        useValue: { current: vi.fn(() => of(ORG)) } },
      { provide: CompanyService,
        useValue: { list: vi.fn(() => of([CO])) } },
      { provide: BranchService,
        useValue: { list: vi.fn(() => of([BRANCH_A, BRANCH_B])) } },
      { provide: SupplierService,
        useValue: { list: vi.fn(() => of({ rows: [], meta: {} })) } },
      { provide: StockService,
        useValue: { openingBalance } },
      { provide: AlertService,
        useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: SessionStore,
        useValue: {
          ...makeSessionStore(opts.activeBranchUid ?? 'B1'),
          hasPermission: vi.fn((code: string) => !opts.permissions || opts.permissions.includes(code)),
        } },
      { provide: RestaurantService,
        useValue: {
          listStations:       vi.fn(() => of([])),
          listCategoryRoutes: vi.fn(() => of([])),
          setCategoryRoute:   vi.fn(() => of({})),
          ...(opts.restaurant ?? {}),
        } },
    ],
  });
  return openingBalance;
}

// ── 1. Create mode — anchor call ──────────────────────────────────────────────

describe('ProductMasterComponent — create mode anchor', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('calls productService.create on save with required fields', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    expect(svc['create']).toHaveBeenCalledOnce();
    const req = (svc['create'].mock.calls[0] as unknown[])[0] as Record<string, unknown>;
    expect(req['name']).toBe('Widget');
    expect(req['baseUnitUid']).toBe('U1');
    expect(req['companyUid']).toBe('CO1');
  });

  it('BR-PROD-01: SERVICE type sends stockable=false regardless of checkbox', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Consulting');
    comp.fBaseUnitUid.set('U1');
    comp.onTypeChange('SERVICE');
    comp.fStockable.set(true); // overridden by BR-PROD-01

    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    const req = (svc['create'].mock.calls[0] as unknown[])[0] as Record<string, unknown>;
    expect(req['stockable']).toBe(false);
    expect(req['type']).toBe('SERVICE');
  });

  it('sends category / brand / manufacturer / purchasable in payload', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.fCategory.set('Electronics');
    comp.fBrand.set('Acme');
    comp.fManufacturer.set('ACME Corp');
    comp.fPurchasable.set(false);

    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    const req = (svc['create'].mock.calls[0] as unknown[])[0] as Record<string, unknown>;
    expect(req['category']).toBe('Electronics');
    expect(req['brand']).toBe('Acme');
    expect(req['manufacturer']).toBe('ACME Corp');
    expect(req['purchasable']).toBe(false);
  });
});

// ── 2. Validation ─────────────────────────────────────────────────────────────

describe('ProductMasterComponent — form validation', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('sets formError and does not call create when name is blank', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('');
    comp.fBaseUnitUid.set('U1');
    comp.save();

    expect(comp.formError()).toBeTruthy();
    expect(asMock(TestBed.inject(ProductService))['create']).not.toHaveBeenCalled();
  });

  it('sets formError and does not call create when base unit is blank', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('');
    comp.save();

    expect(comp.formError()).toBeTruthy();
    expect(asMock(TestBed.inject(ProductService))['create']).not.toHaveBeenCalled();
  });
});

// ── 3. Anchor failure stops sequence ─────────────────────────────────────────

describe('ProductMasterComponent — anchor failure', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    makeBed({
      productServiceOverrides: {
        create: vi.fn(() => throwError(() => new HttpErrorResponse({
          status: 400, error: { errors: ['Name already taken'] },
        }))),
      },
    });
  });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('marks anchor section failed; setPrice and assignBranch not called', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.save();
    await vi.runAllTimersAsync();

    const sections = comp.sectionResults();
    expect(sections[0].status).toBe('failed');
    expect(sections[0].error).toBe('Name already taken');

    const svc = asMock(TestBed.inject(ProductService));
    expect(svc['setPrice']).not.toHaveBeenCalled();
    expect(svc['assignBranch']).not.toHaveBeenCalled();
  });

  it('surfaces the anchor failure on-screen instead of a silent no-op: saveComplete + formError set, saving reset, no product uid', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.save();
    await vi.runAllTimersAsync();

    // Visible feedback: the result panel renders (Product section failed) and/or the inline
    // form banner is set — either way, the screen must show something, and the button must
    // become clickable again (not stuck spinning).
    expect(comp.saveComplete()).toBe(true);
    expect(comp.sectionResults()[0].status).toBe('failed');
    expect(comp.anchorFailed()).toBe(true);
    expect(comp.formError()).toBe('Name already taken');
    expect(comp.saving()).toBe(false);
    // No product was actually created — savedUid must stay null so "Open product" can't be a
    // dead link and a retry re-attempts a real create.
    expect(comp.savedUid()).toBeNull();

    fixture.detectChanges();
    const html = (fixture.nativeElement as HTMLElement).innerHTML;
    expect(html).toContain('Name already taken');
    // "Open product" must not render when nothing was saved.
    expect(html).not.toContain('Open product');
    // "Continue editing" must be available to get back to an editable form.
    expect(html).toContain('Continue editing');
  });
});

// ── 4. Sub-step price failure ─────────────────────────────────────────────────

describe('ProductMasterComponent — price sub-step failure', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    makeBed({
      productServiceOverrides: {
        setPrice: vi.fn(() => throwError(() => new HttpErrorResponse({
          status: 422, error: { errors: ['Invalid amount'] },
        }))),
      },
    });
  });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('product section=done, price section=failed, savedUid captured', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.priceRows.set([{ priceListUid: 'PL1', amount: '1500', currency: 'TZS', effectiveFrom: '2026-07-01' }]);

    comp.save();
    await vi.runAllTimersAsync();

    const sections = comp.sectionResults();
    expect(sections[0].status).toBe('done');
    expect(sections[1].status).toBe('failed');
    expect(comp.savedUid()).toBe('PUID1');
  });
});

// ── 5. Default price-list resolution ─────────────────────────────────────────

describe('ProductMasterComponent — default price-list resolution', () => {
  afterEach(() => { TestBed.resetTestingModule(); });

  it('picks the list with code=DEFAULT', async () => {
    vi.useFakeTimers();
    makeBed(); // lists: [DEFAULT, RETAIL]
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    expect(comp.defaultPriceListUid()).toBe('PL1');
    vi.useRealTimers();
  });

  it('picks the only list when exactly one exists', async () => {
    vi.useFakeTimers();
    makeBed({ productServiceOverrides: { listPriceLists: vi.fn(() => of([PRICE_LIST_ONLY])) } });
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    expect(comp.defaultPriceListUid()).toBe('PL3');
    vi.useRealTimers();
  });

  it('returns empty string when multiple lists and none named DEFAULT/STANDARD', async () => {
    vi.useFakeTimers();
    makeBed({
      productServiceOverrides: {
        listPriceLists: vi.fn(() => of([
          makePriceList('PLA', 'WHOLESALE'),
          makePriceList('PLB', 'EXPORT'),
        ])),
      },
    });
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    expect(comp.defaultPriceListUid()).toBe('');
    vi.useRealTimers();
  });

  it('prefers isDefault=true over code-name heuristic for auto-selected selling price', async () => {
    // WHOLESALE has no DEFAULT/STANDARD code but isDefault=true — must win.
    vi.useFakeTimers();
    makeBed({
      productServiceOverrides: {
        listPriceLists: vi.fn(() => of([
          makePriceList('PLA', 'WHOLESALE', true),  // isDefault flag
          makePriceList('PLB', 'STANDARD', false),  // would win on code alone
        ])),
      },
    });
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    // defaultPriceListUid should be the isDefault list, not the STANDARD-coded one.
    expect(comp.defaultPriceListUid()).toBe('PLA');
    // The auto-initialised price row should carry that uid.
    expect(comp.priceRows()[0]?.priceListUid).toBe('PLA');
    vi.useRealTimers();
  });
});

// ── 6. All-branches toggle ────────────────────────────────────────────────────

describe('ProductMasterComponent — all-branches toggle', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('initialises with all branches active (toggle=true)', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    expect(comp.allBranchesToggle()).toBe(true);
    expect(comp.branchRows().every((r) => r.active)).toBe(true);
    expect(comp.branchRows().length).toBe(2);
  });

  it('writes NO branch rows for a new item on "All branches" with nothing branch-specific (ADR-0073 D-1)', async () => {
    // No rows = sold at every branch, including branches opened later. A row per existing branch
    // would hide the item at the next branch opened.
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    expect(svc['assignBranch']).not.toHaveBeenCalled();
    expect(comp.sectionResults().find((s) => s.status === 'failed')).toBeUndefined();
  });

  it('still sends every branch on "All branches" when a branch price is entered', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.updateBranchRow(1, { branchPrice: '9000' });
    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    const calls = svc['assignBranch'].mock.calls as unknown[][];
    expect(calls.length).toBe(2);
    expect(calls.every((c) => (c[1] as Record<string, unknown>)['active'] === true)).toBe(true);
  });

  it('still sends every branch on "All branches" when a reorder level is entered', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.updateBranchRow(0, { reorderLevel: '5' });
    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    expect(svc['assignBranch'].mock.calls.length).toBe(2);
  });

  it('keeps sending rows for an item that already has branch rows on the server', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.savedBranchRows.set(true);   // as loaded for an item restricted earlier
    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    expect(svc['assignBranch'].mock.calls.length).toBe(2);
  });

  it('clears allBranchesToggle when a branch is deselected', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.updateBranchRow(0, { active: false });
    expect(comp.allBranchesToggle()).toBe(false);
  });

  it('sends EVERY branch row when toggle=false, the unticked one with active=false (ADR-0073)', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.updateBranchRow(0, { active: false }); // deselect B1

    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    const calls = svc['assignBranch'].mock.calls as unknown[][];
    expect(calls.length).toBe(2);
    const byUid = new Map(calls.map((c) => [(c[1] as Record<string, unknown>)['branchUid'], c[1] as Record<string, unknown>]));
    expect(byUid.get('B1')!['active']).toBe(false);
    expect(byUid.get('B2')!['active']).toBe(true);
  });

  it('sends clearBranchPrice when a saved branch price is emptied', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.branchRows.update((rows) => rows.map((r, i) => (i === 0 ? { ...r, hadPrice: true, branchPrice: '' } : r)));
    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    const calls = svc['assignBranch'].mock.calls as unknown[][];
    const b1 = calls.map((c) => c[1] as Record<string, unknown>).find((r) => r['branchUid'] === 'B1')!;
    const b2 = calls.map((c) => c[1] as Record<string, unknown>).find((r) => r['branchUid'] === 'B2')!;
    expect(b1['clearBranchPrice']).toBe(true);
    expect(b2['clearBranchPrice']).toBeUndefined();
  });
});

// ── 7. Opening stock ──────────────────────────────────────────────────────────

describe('ProductMasterComponent — opening stock', () => {
  afterEach(() => { TestBed.resetTestingModule(); });

  it('does NOT call openingBalance when qty is blank', async () => {
    vi.useFakeTimers();
    const obs = makeBed();
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.openingQty.set('');
    comp.save();
    await vi.runAllTimersAsync();

    expect(obs).not.toHaveBeenCalled();
    vi.useRealTimers();
  });

  it('does NOT call openingBalance when type=SERVICE', async () => {
    vi.useFakeTimers();
    const obs = makeBed();
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Consulting');
    comp.fBaseUnitUid.set('U1');
    comp.onTypeChange('SERVICE');
    comp.openingQty.set('10');
    comp.save();
    await vi.runAllTimersAsync();

    expect(obs).not.toHaveBeenCalled();
    vi.useRealTimers();
  });

  it('calls openingBalance with productUid when stockable + qty > 0', async () => {
    vi.useFakeTimers();
    const obs = vi.fn(() => of({ id: 'M1', uid: 'MV1' }));
    makeBed({ openingBalance: obs });
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.fStockable.set(true);
    comp.openingQty.set('50');
    comp.save();
    await vi.runAllTimersAsync();

    expect(obs).toHaveBeenCalledOnce();
    const req = (obs.mock.calls[0] as unknown[])[0] as Record<string, unknown>;
    expect(req['productUid']).toBe('PUID1');
    expect(req['quantity']).toBe('50');
    vi.useRealTimers();
  });

  it('marks opening-stock section failed when no active branch uid', async () => {
    vi.useFakeTimers();
    makeBed({ activeBranchUid: '' });
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.fStockable.set(true);
    comp.openingQty.set('10');
    comp.save();
    await vi.runAllTimersAsync();

    expect(comp.sectionResults()[5]!.status).toBe('failed');
    vi.useRealTimers();
  });
});

// ── 8. Edit mode ──────────────────────────────────────────────────────────────

describe('ProductMasterComponent — edit mode', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('calls productService.update (not create) when uid input is set', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    fixture.componentRef.setInput('uid', 'PUID1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget Updated');
    comp.fBaseUnitUid.set('U1');
    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    expect(svc['update']).toHaveBeenCalledOnce();
    expect(svc['create']).not.toHaveBeenCalled();
  });

  // PRD-03/04/05/33: the update carries every field the master shows, an emptied planning field is
  // named in clearFields (the server treats an omitted one as unchanged), and a BigDecimal that
  // arrived as a JSON number does not crash .trim().
  it('sends descriptive fields, tracking, restriction and clearFields on update', async () => {
    const svc0 = { getByUid: vi.fn(() => of({ ...CREATED_PRODUCT, reorderLevel: 12 as unknown as string })) };
    const fixture = TestBed.createComponent(ProductMasterComponent);
    asMock(TestBed.inject(ProductService))['getByUid'] = svc0.getByUid;
    fixture.componentRef.setInput('uid', 'PUID1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget Updated');
    comp.fBaseUnitUid.set('U1');
    comp.fCategory.set('Beers');
    comp.fBrand.set('');
    comp.fSerialTracked.set(true);
    comp.fRestrictedKind.set('AGE_18');
    comp.fReorderQty.set('');
    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    const [, req] = svc['update'].mock.calls[0];
    expect(req.category).toBe('Beers');
    expect(req.brand).toBe('');
    expect(req.serialTracked).toBe(true);
    expect(req.lotTracked).toBe(false);
    expect(req.restrictedKind).toBe('AGE_18');
    expect(req.clearFields).toContain('reorderQty');
  });
});

// ── 9. Barcode primary enforcement ───────────────────────────────────────────

describe('ProductMasterComponent — barcode primary flag', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('first barcode row is automatically primary even if newBarcodePrimary=false', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.newBarcodeValue.set('1234567890123');
    comp.newBarcodePrimary.set(false);
    comp.addBarcodeRow();

    expect(comp.barcodeRows()[0]?.isPrimary).toBe(true);
  });

  it('setPrimaryBarcode moves primary flag to the target row', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.newBarcodeValue.set('1111111111111');
    comp.addBarcodeRow();
    const id1 = comp.barcodeRows()[0]!.localId;

    comp.newBarcodeValue.set('2222222222222');
    comp.addBarcodeRow();
    const id2 = comp.barcodeRows()[1]!.localId;

    comp.setPrimaryBarcode(id2);

    const rows = comp.barcodeRows();
    expect(rows.find((r) => r.localId === id1)?.isPrimary).toBe(false);
    expect(rows.find((r) => r.localId === id2)?.isPrimary).toBe(true);
  });
});

// ── 10. Full happy-path save sequence ─────────────────────────────────────────

describe('ProductMasterComponent — full happy-path', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    makeBed({ openingBalance: vi.fn(() => of({ id: 'M1', uid: 'MV1' })) });
  });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('all 6 sections=done, saveComplete=true, savedUid set', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.fStockable.set(true);
    comp.openingQty.set('20');
    comp.priceRows.set([{ priceListUid: 'PL1', amount: '1500', currency: 'TZS', effectiveFrom: '2026-07-01' }]);
    comp.newBarcodeValue.set('1234567890123');
    comp.addBarcodeRow();
    comp.newBulkPackUnitUid.set('U2');
    comp.newBulkPackFactor.set('12');
    comp.addBulkPackRow();

    comp.save();
    await vi.runAllTimersAsync();

    expect(comp.saveComplete()).toBe(true);
    expect(comp.savedUid()).toBe('PUID1');
    expect(comp.sectionResults().every((s) => s.status === 'done')).toBe(true);

    const svc = asMock(TestBed.inject(ProductService));
    expect(svc['create']).toHaveBeenCalledOnce();
    expect(svc['setPrice']).toHaveBeenCalledOnce();
    expect(svc['addBarcode']).toHaveBeenCalledOnce();
    expect(svc['addBulkPack']).toHaveBeenCalledOnce();
    // "All branches", nothing branch-specific: no rows = sold everywhere (ADR-0073 D-1).
    expect(svc['assignBranch']).not.toHaveBeenCalled();
  });

  // PRD-06: the backend AddBarcodeRequest reads `unitUid`; `uomUid` was silently dropped, so a
  // crate barcode rang a single bottle at the till.
  it('sends a barcode row unit as unitUid', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.newBarcodeValue.set('6001234567890');
    comp.newBarcodeUomUid.set('U2');
    comp.addBarcodeRow();

    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    const [, req] = svc['addBarcode'].mock.calls[0];
    expect(req.unitUid).toBe('U2');
    expect('uomUid' in req).toBe(false);
  });

  // Regression (Kilimanjaro 2026-08-11): on EDIT the wizard re-POSTed packs it had just loaded from
  // the server. The first one 409'd on uq_product_bulk_pack_unit and the error branch abandoned the
  // loop, so a pack the user added in that same session was silently never created — while the
  // screen kept rendering it from local state. A prime suspect for "1 OUTER deducts a whole CARTON".
  it('does not re-POST already-saved packs, and a failed row does not strand the rows after it',
    async () => {
      const fixture = TestBed.createComponent(ProductMasterComponent);
      const comp = fixture.componentInstance;
      await vi.runAllTimersAsync();

      const svc = asMock(TestBed.inject(ProductService));
      svc['addBulkPack'].mockReset();
      // Row 2 fails; row 3 must still be attempted.
      svc['addBulkPack']
        .mockImplementationOnce(() => throwError(() => new Error('boom')))
        .mockImplementation(() => of({ uid: 'BP-NEW' }));

      comp.bulkPackRows.set([
        { localId: 1, savedUid: 'BP-EXISTING', unitUid: 'U2', factorToBase: '48' }, // already on server
        { localId: 2, unitUid: 'U3', factorToBase: '4' },                            // new, fails
        { localId: 3, unitUid: 'U4', factorToBase: '6' },                            // new, must run
      ]);

      await comp['runBulkPacks']('PUID1');

      const sentUnits = svc['addBulkPack'].mock.calls.map((c: unknown[]) =>
        (c[1] as { unitUid: string }).unitUid);
      expect(sentUnits).toEqual(['U3', 'U4']);       // the persisted row was skipped
      expect(sentUnits).not.toContain('U2');
      expect(comp.bulkPackRows().find((r) => r.localId === 3)?.savedUid).toBe('BP-NEW');
    });
});

// ── 11. Weighed goods (ADR-0044 D-1b) ─────────────────────────────────────────

describe('ProductMasterComponent — weighed goods sub-step', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('create-without-weighing: does not call setWeighing when "Sold by weight" is left off', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    // fWeighed left at its default (false).
    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    expect(svc['setWeighing']).not.toHaveBeenCalled();
    expect(comp.sectionResults().find((s) => s.label === 'Weighed goods')?.status).toBe('done');
    expect(comp.sectionResults().every((s) => s.status === 'done')).toBe(true);
  });

  it('create-with-weighing: chains setWeighing with the newly-created uid after the product is saved', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Weighed Cheese');
    comp.fBaseUnitUid.set('U1');
    comp.fWeighed.set(true);
    comp.fTareWeight.set(' 0.050 ');
    comp.fScaleStep.set(' 0.005 ');
    comp.fMaxSaleWeight.set(' 25 ');
    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    expect(svc['create']).toHaveBeenCalledOnce();
    // Chained after create — called with the uid the create() call returned, not a blank/pending one.
    expect(svc['setWeighing']).toHaveBeenCalledWith('PUID1', {
      weighed: true,
      tareWeight: '0.050',
      scaleStep: '0.005',
      maxSaleWeight: '25',
    });
    expect(comp.sectionResults().find((s) => s.label === 'Weighed goods')?.status).toBe('done');
  });

  it('sends nulls for tare/scaleStep/maxSaleWeight when the fields are left blank', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Weighed Cheese');
    comp.fBaseUnitUid.set('U1');
    comp.fWeighed.set(true);
    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    expect(svc['setWeighing']).toHaveBeenCalledWith('PUID1', {
      weighed: true,
      tareWeight: null,
      scaleStep: null,
      maxSaleWeight: null,
    });
  });
});

// ── 12. Weighed goods sub-step failure ────────────────────────────────────────

describe('ProductMasterComponent — weighed goods sub-step failure', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    makeBed({
      productServiceOverrides: {
        setWeighing: vi.fn(() => throwError(() => new HttpErrorResponse({
          status: 422,
          error: { errors: ['A weighed product must use a weight base unit such as kilograms.'] },
        }))),
      },
    });
  });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('fails only the Weighed goods section — the already-created product is not hidden as unsaved', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Weighed Cheese');
    comp.fBaseUnitUid.set('U1'); // PCS in the test fixture, not a weight unit — server would reject
    comp.fWeighed.set(true);
    comp.save();
    await vi.runAllTimersAsync();

    // The anchor (product) succeeded — savedUid is set and its section is 'done' — so the
    // failure must not read as "the product wasn't saved".
    expect(comp.savedUid()).toBe('PUID1');
    expect(comp.sectionResults()[0].status).toBe('done');
    expect(comp.anchorFailed()).toBe(false);

    const weighingSection = comp.sectionResults().find((s) => s.label === 'Weighed goods');
    expect(weighingSection?.status).toBe('failed');
    expect(weighingSection?.error).toBe('A weighed product must use a weight base unit such as kilograms.');
    expect(comp.hasAnyFailure()).toBe(true);

    fixture.detectChanges();
    const html = (fixture.nativeElement as HTMLElement).innerHTML;
    expect(html).toContain('Product saved. Some details need attention.');
    expect(html).toContain('Open product');
  });
});

// ── 13. Weighed goods: client-side base-unit gate ─────────────────────────────

describe('ProductMasterComponent — weighed goods base-unit gate', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('disables the toggle and shows a hint for a COUNT base unit (U1/PCS)', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.onBaseUnitChange('U1'); // PCS/COUNT
    fixture.detectChanges();

    expect(comp.baseUnitIsWeight()).toBe(false);
    const toggle: HTMLInputElement | null = fixture.nativeElement.querySelector('#masterWeighed');
    expect(toggle?.disabled).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('Choose a weight base unit');
  });

  it('enables the toggle for a WEIGHT base unit (U3/KG)', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.onBaseUnitChange('U3'); // KG/WEIGHT
    fixture.detectChanges();

    // baseUnitIsWeight drives the toggle's [disabled]; assert the gate signal + that the hint is gone.
    // (The rendered `disabled` on the [ngModel] control folds in forms/CD timing, not a clean read.)
    expect(comp.baseUnitIsWeight()).toBe(true);
    expect(fixture.nativeElement.textContent).not.toContain('Choose a weight base unit');
  });

  it('ignores onWeighedToggle(true) while the base unit is not a WEIGHT unit (backstop)', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.onBaseUnitChange('U1'); // PCS/COUNT
    comp.onWeighedToggle(true);
    expect(comp.fWeighed()).toBe(false);
  });

  it('resets "Sold by weight" off when the base unit changes away from WEIGHT', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.onBaseUnitChange('U3'); // KG/WEIGHT
    comp.onWeighedToggle(true);
    expect(comp.fWeighed()).toBe(true);

    comp.onBaseUnitChange('U1'); // back to PCS/COUNT
    expect(comp.fWeighed()).toBe(false);
  });

  it('resets "Sold by weight" off when the company changes (base unit picker is cleared)', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.onBaseUnitChange('U3'); // KG/WEIGHT
    comp.onWeighedToggle(true);
    expect(comp.fWeighed()).toBe(true);

    comp.onCompanyChange('10');
    expect(comp.fBaseUnitUid()).toBe('');
    expect(comp.fWeighed()).toBe(false);
  });
});

// ── Barcode round-trip: the unit a label is keyed to ──────────────────────────
// The wizard used to load barcodes with barcodeType: '' and uomUid: '' — discarding the unit that
// decides what a scan rings up (a label registered against CARTON rings a carton). The wire keys a
// barcode by NUMERIC uomId; this screen speaks uid, so the id has to be translated, not dropped.

describe('ProductMasterComponent — barcode unit round-trip', () => {
  // Same units, but with the wire's real shape: numeric id ≠ uid.
  const WIRE_UNIT_PCS: UnitOfMeasureDto = { ...UNIT_PCS, id: '1' };
  const WIRE_UNIT_CTN: UnitOfMeasureDto = { ...UNIT_CTN, id: '2' };
  const BARCODE_CTN = {
    id: '5', uid: 'BC1', productId: '100', companyId: '10',
    barcode: '6009876543210', barcodeType: 'EAN_13', uomId: '2', primary: true,
  };

  const wireUnits = { rows: [WIRE_UNIT_PCS, WIRE_UNIT_CTN], meta: { page: 0, size: 200, totalElements: 2, totalPages: 1, hasNext: false } };

  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function loadEdit(overrides: Partial<MockSvc>) {
    makeBed({ productServiceOverrides: { listUnits: vi.fn(() => of(wireUnits)), ...overrides } });
    const fixture = TestBed.createComponent(ProductMasterComponent);
    fixture.componentRef.setInput('uid', 'PUID1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();
    return fixture;
  }

  it('keeps the barcode type and maps the numeric uomId to the unit uid', async () => {
    const fixture = await loadEdit({ listBarcodes: vi.fn(() => of([BARCODE_CTN])) });
    const row = fixture.componentInstance.barcodeRows()[0];

    expect(row.barcodeType).toBe('EAN_13');
    expect(row.uomId).toBe('2');
    expect(row.uomUid).toBe('U2');
  });

  it('renders the unit in the barcode table instead of a dash', async () => {
    const fixture = await loadEdit({ listBarcodes: vi.fn(() => of([BARCODE_CTN])) });

    const cells = Array.from(fixture.nativeElement.querySelectorAll('.erp-table tbody tr td'))
      .map((td) => (td as HTMLElement).textContent?.trim());
    expect(cells).toContain('CTN — CTN');
    expect(cells).toContain('EAN_13');
  });

  it('still maps the unit when the units land after the barcodes', async () => {
    // Barcodes and units are fetched in parallel — whichever lands second must do the mapping.
    const fixture = await loadEdit({
      listBarcodes: vi.fn(() => of([BARCODE_CTN])),
      listUnits: vi.fn(() => of(wireUnits).pipe(delay(5))),
    });

    expect(fixture.componentInstance.barcodeRows()[0].uomUid).toBe('U2');
  });

  it('names a unit that is no longer in the ACTIVE list rather than blanking it', async () => {
    const fixture = await loadEdit({
      listBarcodes: vi.fn(() => of([{ ...BARCODE_CTN, uomId: '99' }])),
    });
    const comp = fixture.componentInstance;
    const row = comp.barcodeRows()[0];

    expect(row.uomUid).toBe('');
    expect(comp.barcodeUnitLabel(row)).toBe('Unit #99');
  });

  it('shows a dash only when the barcode genuinely has no unit', async () => {
    const fixture = await loadEdit({
      listBarcodes: vi.fn(() => of([{ ...BARCODE_CTN, barcodeType: null, uomId: null }])),
    });
    const comp = fixture.componentInstance;
    const row = comp.barcodeRows()[0];

    expect(row.barcodeType).toBe('');
    expect(comp.barcodeUnitLabel(row)).toBe('—');
  });
});

// ── LRB-01 / ADM-28: a refused price-list lookup says "no access", not "none" ──

describe('ProductMasterComponent — price lists forbidden', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    makeBed({
      productServiceOverrides: {
        listPriceLists: vi.fn(() => throwError(() => new HttpErrorResponse({ status: 403 }))),
      },
    });
  });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('marks the lookup forbidden and shows a no-access notice', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect(comp.priceListsState()).toBe('forbidden');
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain("You don't have access to the price list list");
    expect(text).not.toContain('No active price lists');
  });
});

// ── LUI-04: amounts typed with thousands separators ───────────────────────────

describe('ProductMasterComponent — amounts with separators', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('sends "1,800" cost as "1800"', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.fCostAmount.set('1,800');
    comp.save();
    await vi.runAllTimersAsync();

    const svc = asMock(TestBed.inject(ProductService));
    const req = (svc['create'].mock.calls[0] as unknown[])[0] as Record<string, unknown>;
    expect((req['cost'] as { amount: string }).amount).toBe('1800');
  });

  it('stops on an unreadable cost with a message on the Pricing tab', async () => {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.fName.set('Widget');
    comp.fBaseUnitUid.set('U1');
    comp.fCostAmount.set('1,8');
    comp.save();

    expect(comp.formError()).toContain('Cost price');
    expect(comp.activeTab()).toBe('pricing');
    expect(asMock(TestBed.inject(ProductService))['create']).not.toHaveBeenCalled();
  });
});

// ── 13. Where the department prints (Tulia 2026-11-12) ────────────────────────

const KITCHEN = { id: '1', uid: 'ST-KIT', branchId: '1', name: 'Kitchen', printerHost: null,
  printerPort: 9100, paperWidth: 80, defaultStation: false, status: 'ACTIVE' };
const BARISTA = { ...KITCHEN, id: '2', uid: 'ST-BAR', name: 'Barista', defaultStation: true };
const ROUTE_FOOD = { uid: 'R1', category: 'Food', prepStationUid: 'ST-KIT', prepStationName: 'Kitchen' };

function restaurantBranch(routes = [ROUTE_FOOD]): Partial<MockSvc> {
  return {
    listStations:       vi.fn(() => of([KITCHEN, BARISTA])),
    listCategoryRoutes: vi.fn(() => of(routes)),
    setCategoryRoute:   vi.fn((category: string, uid: string) =>
      of({ uid: 'R9', category, prepStationUid: uid, prepStationName: uid === 'ST-KIT' ? 'Kitchen' : 'Barista' })),
  };
}

describe('ProductMasterComponent — prints at', () => {
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function open(opts: BedOptions) {
    vi.useFakeTimers();
    makeBed(opts);
    const fixture = TestBed.createComponent(ProductMasterComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();
    comp.fName.set('Chips Masala');
    comp.fBaseUnitUid.set('U1');
    return comp;
  }

  it('a shop (no stations) has no "Prints at" and never routes', async () => {
    const comp = await open({});
    comp.onCategoryChange('Electronics');
    expect(comp.departmentIsNew()).toBe(false);
    comp.save();
    await vi.runAllTimersAsync();
    expect(asMock(TestBed.inject(ProductService))['create']).toHaveBeenCalledOnce();
    expect(asMock(TestBed.inject(RestaurantService))['setCategoryRoute']).not.toHaveBeenCalled();
    expect(comp.sectionResults().map((s) => s.label)).not.toContain('Kitchen / bar printing');
  });

  it('a routed department shows its station, matched in any case, and saves no route', async () => {
    const comp = await open({ restaurant: restaurantBranch() });
    comp.onCategoryChange('  FOOD ');
    expect(comp.printsAtValue()).toBe('ST-KIT');
    expect(comp.departmentIsNew()).toBe(false);
    comp.save();
    await vi.runAllTimersAsync();
    expect(asMock(TestBed.inject(RestaurantService))['setCategoryRoute']).not.toHaveBeenCalled();
  });

  it('a new department must be given a station before the product is saved', async () => {
    const comp = await open({ restaurant: restaurantBranch() });
    comp.onCategoryChange('Kitchen');
    expect(comp.departmentIsNew()).toBe(true);
    comp.save();
    expect(comp.formError()).toContain('new department');
    expect(asMock(TestBed.inject(ProductService))['create']).not.toHaveBeenCalled();

    comp.fPrintsAt.set('ST-KIT');
    comp.save();
    await vi.runAllTimersAsync();
    expect(asMock(TestBed.inject(RestaurantService))['setCategoryRoute'])
      .toHaveBeenCalledWith('Kitchen', 'ST-KIT');
    const row = comp.sectionResults().find((s) => s.label === 'Kitchen / bar printing');
    expect(row?.status).toBe('done');
    expect(comp.currentRoute()?.prepStationName).toBe('Kitchen');
  });

  it('changing the department drops a station picked for the old one', async () => {
    const comp = await open({ restaurant: restaurantBranch() });
    comp.onCategoryChange('Juices');
    comp.fPrintsAt.set('ST-BAR');
    comp.onCategoryChange('Food');
    expect(comp.fPrintsAt()).toBeNull();
    expect(comp.pendingRoute()).toBeNull();
  });

  it('a manager can move a department; the move is a separate result row', async () => {
    const comp = await open({ restaurant: restaurantBranch() });
    comp.onCategoryChange('Food');
    expect(comp.canMoveDepartment()).toBe(true);
    comp.fPrintsAt.set('ST-BAR');
    comp.save();
    await vi.runAllTimersAsync();
    expect(asMock(TestBed.inject(RestaurantService))['setCategoryRoute'])
      .toHaveBeenCalledWith('Food', 'ST-BAR');
  });

  it('without restaurant set-up rights a routed department cannot be moved here', async () => {
    const comp = await open({ restaurant: restaurantBranch(), permissions: ['PRODUCT.MANAGE'] });
    expect(comp.canMoveDepartment()).toBe(false);
  });

  it('a refused route fails only its row; the product stays saved', async () => {
    const comp = await open({
      restaurant: {
        ...restaurantBranch(),
        setCategoryRoute: vi.fn(() => throwError(() => new HttpErrorResponse({
          status: 409, error: { errors: ['"Food" already prints at Kitchen.'] },
        }))),
      },
    });
    comp.onCategoryChange('Snacks');
    comp.fPrintsAt.set('ST-BAR');
    comp.save();
    await vi.runAllTimersAsync();
    expect(comp.savedUid()).toBe('PUID1');
    const row = comp.sectionResults().find((s) => s.label === 'Kitchen / bar printing');
    expect(row?.status).toBe('failed');
  });
});

// ── Copy product (#489) ───────────────────────────────────────────────────────

describe('ProductMasterComponent — copy product', () => {
  const SOURCE = { ...CREATED_PRODUCT, uid: 'SRC', code: 'A15', name: 'Samsung A15', serialTracked: true, brand: 'Samsung' };
  const overrides = () => ({
    getByUid: vi.fn(() => of(SOURCE)),
    listBarcodes: vi.fn(() => of([{ uid: 'BC1', barcode: '6001234567890', primary: true }])),
    listBulkPacks: vi.fn(() => of([{ uid: 'BP1', unitUid: 'U2', factorToBase: '10' }])),
    listPrices: vi.fn(() => of([{ priceListUid: 'PL1', price: { amount: '350000', currency: 'TZS' } }])),
    listBranches: vi.fn(() => of([
      { branchId: 'B1', active: true, reorderLevel: 3, branchPrice: 340000 },
      { branchId: 'B2', active: false, reorderLevel: null, branchPrice: null },
    ])),
  });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function open(productServiceOverrides: Partial<MockSvc>) {
    vi.useFakeTimers();
    const openingBalance = makeBed({ productServiceOverrides });
    const fixture = TestBed.createComponent(ProductMasterComponent);
    fixture.componentRef.setInput('copyFrom', 'SRC');
    await vi.runAllTimersAsync();
    fixture.detectChanges();
    return { fixture, comp: fixture.componentInstance, openingBalance, svc: asMock(TestBed.inject(ProductService)) };
  }

  it('creates a NEW product with the settings, without code, barcodes or stock', async () => {
    const { comp, svc, openingBalance } = await open(overrides());
    expect(comp.fName()).toBe('Samsung A15 (copy)');
    comp.fName.set('Samsung A15 Blue');
    comp.save();
    await vi.runAllTimersAsync();

    expect(svc['update']).not.toHaveBeenCalled();
    const req = svc['create'].mock.calls[0][0];
    expect(req).toMatchObject({ name: 'Samsung A15 Blue', brand: 'Samsung', serialTracked: true, baseUnitUid: 'U1' });
    expect(req.code).toBeUndefined();
    expect(svc['addBarcode']).not.toHaveBeenCalled();
    expect(openingBalance).not.toHaveBeenCalled();
    expect(svc['addBulkPack']).toHaveBeenCalledWith('PUID1', { unitUid: 'U2', factorToBase: '10' });
    expect(svc['setPrice'].mock.calls[0]).toMatchObject(['PUID1', { price: { amount: '350000' } }]);
  });

  it('copies a pack price as the pack price, after the pack exists', async () => {
    const { comp, svc } = await open({
      ...overrides(),
      listPrices: vi.fn(() => of([
        { priceListUid: 'PL1', price: { amount: '1000', currency: 'TZS' }, unitUid: null, unitName: null },
        { priceListUid: 'PL1', price: { amount: '9000', currency: 'TZS' }, unitUid: 'U2', unitName: 'Carton' },
      ])),
    });
    comp.save();
    await vi.runAllTimersAsync();
    expect(svc['setPrice'].mock.calls.map((c: unknown[]) => (c[1] as { unitUid?: string }).unitUid)).toEqual([undefined, 'U2']);
    expect(svc['addBulkPack'].mock.invocationCallOrder[0]).toBeLessThan(svc['setPrice'].mock.invocationCallOrder[0]);
  });

  it('keeps where the product is sold and its branch price', async () => {
    const { comp, svc } = await open(overrides());
    comp.save();
    await vi.runAllTimersAsync();
    expect(svc['assignBranch'].mock.calls.map((c: unknown[]) => c[1])).toMatchObject([
      { branchUid: 'B1', active: true, branchPrice: '340000', reorderLevel: '3' },
      { branchUid: 'B2', active: false },
    ]);
  });

  it('cannot be saved when part of the product could not be read', async () => {
    const { fixture, comp, svc } = await open({
      ...overrides(), listBulkPacks: vi.fn(() => throwError(() => new HttpErrorResponse({ status: 500 }))),
    });
    expect(fixture.nativeElement.textContent).toContain('Could not load the product to copy');
    comp.fName.set('X');
    comp.fBaseUnitUid.set('U1');
    comp.save();
    await vi.runAllTimersAsync();
    expect(svc['create']).not.toHaveBeenCalled();
  });
});

// ── Warranty months (ADR-0078) ───────────────────────────────────────────────

describe('ProductMasterComponent — warranty months', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function update(tracked: boolean, months: string) {
    const fixture = TestBed.createComponent(ProductMasterComponent);
    fixture.componentRef.setInput('uid', 'PUID1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();
    comp.fName.set('Phone');
    comp.fBaseUnitUid.set('U1');
    comp.fSerialTracked.set(tracked);
    comp.fWarrantyMonths.set(months);
    comp.save();
    await vi.runAllTimersAsync();
    return asMock(TestBed.inject(ProductService))['update'].mock.calls[0][1];
  }

  it('sends the months of a tracked item, and clears them when emptied', async () => {
    expect((await update(true, '12')).warrantyMonths).toBe(12);
    TestBed.resetTestingModule();
    makeBed();
    const cleared = await update(true, '');
    expect(cleared.warrantyMonths).toBeUndefined();
    expect(cleared.clearFields).toContain('warrantyMonths');
  });

  it('sends no warranty for an item that is not tracked', async () => {
    const req = await update(false, '12');
    expect(req.warrantyMonths).toBeUndefined();
    expect(req.clearFields ?? []).not.toContain('warrantyMonths');
  });
});
