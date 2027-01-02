/**
 * BulkImportComponent spec.
 *
 * Covers:
 *  1. Startup: loads entities and defaults the picker to the first one.
 *  2. entitiesState 'forbidden' on a 403 (or an empty list — the caller can import nothing).
 *  3. entitiesState 'error' on a non-403 failure.
 *  4. downloadTemplate() calls the service with the selected key.
 *  5. onFileSelected() rejects a non-.xlsx file without calling validate().
 *  6. onFileSelected() triggers validate() and populates the report.
 *  7. canCommit is false while errors > 0; true once a clean file validates.
 *  8. commit() is guarded against firing without a validated, error-free file.
 *  9. commit() calls the service and flips `committed` on success.
 *  10. onEntityChange() resets the file/report state.
 *  11. exportCurrent(): non-prices entity exports with no priceList param.
 *  12. exportCurrent(): prices entity requires a price-list selection first.
 *  13. exportCurrent(): prices entity passes the selected price-list code through.
 *  14. Selecting the `prices` entity loads companies + price lists (lazily, once).
 *  15. commit() with errors>0 shows an error toast (not success) stating the failure count.
 *  16. commit() with errors===0 keeps the green success toast.
 *  17. G-52 upload options: a required option blocks validation until filled, and option values
 *      ride along to validate()/commit(); a CSV is accepted; an all-or-nothing commit with errors
 *      says nothing was imported.
 */
import { HttpErrorResponse } from '@angular/common/http';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { ProductService } from '../products/product.service';
import { BulkImportService } from './bulk-import.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { ReportFilterOptionsService } from '../reporting/report-filter-options.service';
import { BulkImportComponent } from './bulk-import.component';
import type { EntityDescriptor, ImportReport } from './bulk-import.model';
import type { PriceListDto } from '../models/product.model';

vi.useFakeTimers();

// ── Fixtures ──────────────────────────────────────────────────────────────────

const ENTITIES: EntityDescriptor[] = [
  { key: 'PRODUCT', label: 'Products', permissionCode: 'PRODUCT.IMPORT' },
  { key: 'CUSTOMER', label: 'Customers', permissionCode: 'CUSTOMER.IMPORT' },
];

const PRICES_ENTITIES: EntityDescriptor[] = [
  { key: 'prices', label: 'Prices', permissionCode: 'PRICE.MASS_UPDATE' },
];

function makePriceList(): PriceListDto {
  return {
    id: '30', uid: 'PL1', companyId: '10', code: 'RETAIL', name: 'Retail Price',
    priceIncludesVat: true, isDefault: true, status: 'ACTIVE', version: null,
    createdAt: null, createdBy: null, updatedAt: null, updatedBy: null,
  };
}

function makeReport(overrides: Partial<ImportReport> = {}): ImportReport {
  return {
    entityKey: 'PRODUCT',
    mode: 'VALIDATE',
    total: 2,
    created: 1,
    updated: 1,
    skipped: 0,
    errors: 0,
    rows: [
      { rowNumber: 2, action: 'CREATE', reference: 'SKU-1', message: null },
      { rowNumber: 3, action: 'UPDATE', reference: 'SKU-2', message: null },
    ],
    ...overrides,
  };
}

function makeXlsxFile(name = 'products.xlsx'): File {
  return new File(['dummy'], name, {
    type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  });
}

function fileChangeEvent(file: File | null): Event {
  return { target: { files: file ? [file] : [], value: '' } } as unknown as Event;
}

function makeBed(opts: {
  listEntitiesImpl?: () => any;
  validateImpl?: () => any;
  commitImpl?: () => any;
} = {}) {
  const listEntitiesImpl = opts.listEntitiesImpl ?? (() => of(ENTITIES));
  const validateImpl = opts.validateImpl ?? (() => of(makeReport()));
  const commitImpl = opts.commitImpl ?? (() => of(makeReport({ mode: 'COMMIT' })));

  TestBed.configureTestingModule({
    imports: [BulkImportComponent],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      {
        provide: BulkImportService,
        useValue: {
          listEntities: vi.fn(listEntitiesImpl),
          downloadTemplate: vi.fn(() => of(new Blob(['xlsx-bytes']))),
          exportCurrent: vi.fn(() => of(new Blob(['xlsx-bytes']))),
          validate: vi.fn(validateImpl),
          commit: vi.fn(commitImpl),
        },
      },
      {
        provide: ProductService,
        useValue: { listPriceLists: vi.fn(() => of([makePriceList()])) },
      },
      {
        provide: OrganisationService,
        useValue: { current: vi.fn(() => of({ uid: 'ORG1', id: '1', name: 'Acme' })) },
      },
      {
        provide: CompanyService,
        useValue: { list: vi.fn(() => of([{ uid: 'CO1', id: '10', name: 'Main Co' }])) },
      },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
    ],
  });
}

afterEach(() => TestBed.resetTestingModule());

// ── Startup ───────────────────────────────────────────────────────────────────

describe('BulkImportComponent — startup', () => {
  it('loads entities and defaults to the first key', async () => {
    makeBed();
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    await vi.runAllTimersAsync();

    expect(comp.entities().length).toBe(2);
    expect(comp.selectedKey()).toBe('PRODUCT');
    expect(comp.entitiesState()).toBe('idle');
  });

  it('sets entitiesState to forbidden on a 403', async () => {
    makeBed({
      listEntitiesImpl: () => throwError(() => new HttpErrorResponse({ status: 403, statusText: 'Forbidden' })),
    });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    await vi.runAllTimersAsync();

    expect(comp.entitiesState()).toBe('forbidden');
  });

  it('sets entitiesState to forbidden on an empty list (defensive)', async () => {
    makeBed({ listEntitiesImpl: () => of([]) });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    await vi.runAllTimersAsync();

    expect(comp.entitiesState()).toBe('forbidden');
  });

  it('sets entitiesState to error on a non-403 failure', async () => {
    makeBed({
      listEntitiesImpl: () => throwError(() => new HttpErrorResponse({ status: 500, statusText: 'Server Error' })),
    });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    await vi.runAllTimersAsync();

    expect(comp.entitiesState()).toBe('error');
  });
});

// ── Template download ─────────────────────────────────────────────────────────

describe('BulkImportComponent — downloadTemplate', () => {
  it('calls the service with the selected entity key', async () => {
    makeBed();
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();

    comp.downloadTemplate();
    await vi.runAllTimersAsync();

    expect(svc.downloadTemplate).toHaveBeenCalledWith('PRODUCT', '');
    expect(comp.downloadingTemplate()).toBe(false);
    expect(comp.templateError()).toBeNull();
  });
});

// ── Upload & validate ─────────────────────────────────────────────────────────

describe('BulkImportComponent — upload & validate', () => {
  it('rejects a file that is neither .xlsx nor .csv without calling validate()', async () => {
    makeBed();
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();

    const badFile = new File(['x'], 'products.txt', { type: 'text/plain' });
    comp.onFileSelected(fileChangeEvent(badFile));

    expect(svc.validate).not.toHaveBeenCalled();
    expect(comp.validateError()).toBeTruthy();
  });

  it('validates a selected .xlsx file and populates the report', async () => {
    makeBed();
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();

    comp.onFileSelected(fileChangeEvent(makeXlsxFile()));
    await vi.runAllTimersAsync();

    expect(svc.validate).toHaveBeenCalledWith('PRODUCT', expect.any(File), {}, '');
    expect(comp.report()?.mode).toBe('VALIDATE');
    expect(comp.report()?.errors).toBe(0);
  });

  it('canCommit is false when the validation report has errors', async () => {
    makeBed({ validateImpl: () => of(makeReport({ errors: 1 })) });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    await vi.runAllTimersAsync();

    comp.onFileSelected(fileChangeEvent(makeXlsxFile()));
    await vi.runAllTimersAsync();

    expect(comp.report()?.errors).toBe(1);
    expect(comp.canCommit()).toBe(false);
  });

  it('canCommit is true once a clean file validates', async () => {
    makeBed();
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    await vi.runAllTimersAsync();

    comp.onFileSelected(fileChangeEvent(makeXlsxFile()));
    await vi.runAllTimersAsync();

    expect(comp.canCommit()).toBe(true);
  });
});

// ── Commit ────────────────────────────────────────────────────────────────────

describe('BulkImportComponent — commit', () => {
  it('does nothing when the report has errors', async () => {
    makeBed({ validateImpl: () => of(makeReport({ errors: 1 })) });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();

    comp.onFileSelected(fileChangeEvent(makeXlsxFile()));
    await vi.runAllTimersAsync();
    await comp.commit();

    expect(svc.commit).not.toHaveBeenCalled();
  });

  it('commits a clean, validated file and flips committed on success', async () => {
    makeBed();
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    const alerts = TestBed.inject(AlertService) as any;
    await vi.runAllTimersAsync();

    comp.onFileSelected(fileChangeEvent(makeXlsxFile()));
    await vi.runAllTimersAsync();
    await comp.commit();
    await vi.runAllTimersAsync();

    expect(svc.commit).toHaveBeenCalledWith('PRODUCT', expect.any(File), {}, '');
    expect(comp.committed()).toBe(true);
    expect(comp.report()?.mode).toBe('COMMIT');
    expect(alerts.success).toHaveBeenCalledOnce();
    expect(alerts.error).not.toHaveBeenCalled();
  });

  it('shows an error toast (not success) when the commit report has failed rows', async () => {
    makeBed({ commitImpl: () => of(makeReport({ mode: 'COMMIT', created: 1, updated: 1, errors: 2 })) });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const alerts = TestBed.inject(AlertService) as any;
    await vi.runAllTimersAsync();

    // A clean pre-commit validate (errors:0) is required to unlock canCommit(); the commit()
    // response itself is what carries the failures — mirrors a partially-failed commit.
    comp.onFileSelected(fileChangeEvent(makeXlsxFile()));
    await vi.runAllTimersAsync();
    await comp.commit();
    await vi.runAllTimersAsync();

    expect(comp.committed()).toBe(true);
    expect(comp.report()?.errors).toBe(2);
    expect(alerts.success).not.toHaveBeenCalled();
    expect(alerts.error).toHaveBeenCalledOnce();
    const [title, message] = alerts.error.mock.calls[0];
    expect(title).toMatch(/errors/i);
    expect(message).toContain('2 failed');
  });

  it('is guarded against a second commit while one is in flight', async () => {
    makeBed();
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();

    comp.onFileSelected(fileChangeEvent(makeXlsxFile()));
    await vi.runAllTimersAsync();
    void comp.commit();
    await Promise.resolve(); // let the confirmation answer so the first commit is in flight
    await Promise.resolve();
    void comp.commit(); // second call while the first is in flight
    await vi.runAllTimersAsync();

    expect(svc.commit).toHaveBeenCalledOnce();
  });
});

// ── Mis-picked entity ─────────────────────────────────────────────────────────

/**
 * The picker defaults to the first entity and resets on reload, so exporting one entity and
 * uploading it under another is easy to do by accident — and every row then fails on a column the
 * file doesn't have (the QA report that started this: 391 × "'Party Type' is required." from a stock
 * sheet uploaded as Customers). Files this wizard produces are named after their entity, so catch it
 * before the upload and offer the one-click fix.
 */
describe('BulkImportComponent — file belongs to another entity', () => {
  const REAL_ENTITIES: EntityDescriptor[] = [
    { key: 'customers', label: 'Customers', permissionCode: 'CUSTOMER.IMPORT' },
    { key: 'stock', label: 'Stock on-hand levels', permissionCode: 'STOCK.IMPORT' },
  ];

  it('does not upload a stock export while Customers is selected — it flags the mismatch', async () => {
    makeBed({ listEntitiesImpl: () => of(REAL_ENTITIES) });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();
    expect(comp.selectedKey()).toBe('customers'); // the default that causes the mistake

    comp.onFileSelected(fileChangeEvent(makeXlsxFile('stock-export.xlsx')));
    await vi.runAllTimersAsync();

    expect(svc.validate).not.toHaveBeenCalled();
    expect(comp.wrongEntityFile()?.key).toBe('stock');
  });

  it('useFileEntity() switches to the file\'s entity and validates it', async () => {
    makeBed({ listEntitiesImpl: () => of(REAL_ENTITIES) });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();

    comp.onFileSelected(fileChangeEvent(makeXlsxFile('stock-export.xlsx')));
    await vi.runAllTimersAsync();
    comp.useFileEntity();
    await vi.runAllTimersAsync();

    expect(comp.selectedKey()).toBe('stock');
    expect(comp.wrongEntityFile()).toBeNull();
    expect(svc.validate).toHaveBeenCalledWith('stock', expect.any(File), {}, '');
  });

  it('uploads normally when the file matches the selected entity', async () => {
    makeBed({ listEntitiesImpl: () => of(REAL_ENTITIES) });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();

    comp.onFileSelected(fileChangeEvent(makeXlsxFile('customers-import-template.xlsx')));
    await vi.runAllTimersAsync();

    expect(comp.wrongEntityFile()).toBeNull();
    expect(svc.validate).toHaveBeenCalledWith('customers', expect.any(File), {}, '');
  });

  it('does not second-guess a file it did not name (backend checks the real headers)', async () => {
    makeBed({ listEntitiesImpl: () => of(REAL_ENTITIES) });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();

    comp.onFileSelected(fileChangeEvent(makeXlsxFile('october count.xlsx')));
    await vi.runAllTimersAsync();

    expect(comp.wrongEntityFile()).toBeNull();
    expect(svc.validate).toHaveBeenCalledWith('customers', expect.any(File), {}, '');
  });
});

// ── Entity change ─────────────────────────────────────────────────────────────

describe('BulkImportComponent — onEntityChange', () => {
  it('resets the file/report state', async () => {
    makeBed();
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    await vi.runAllTimersAsync();

    comp.onFileSelected(fileChangeEvent(makeXlsxFile()));
    await vi.runAllTimersAsync();
    expect(comp.report()).not.toBeNull();

    comp.onEntityChange('CUSTOMER');

    expect(comp.selectedKey()).toBe('CUSTOMER');
    expect(comp.report()).toBeNull();
    expect(comp.selectedFile()).toBeNull();
  });
});

// ── Export current data ───────────────────────────────────────────────────────

describe('BulkImportComponent — exportCurrent (non-prices entity)', () => {
  it('exports with no priceList param', async () => {
    makeBed();
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();

    comp.exportCurrent();
    await vi.runAllTimersAsync();

    expect(svc.exportCurrent).toHaveBeenCalledWith('PRODUCT', undefined, '');
    expect(comp.exportingCurrent()).toBe(false);
    expect(comp.exportError()).toBeNull();
  });
});

describe('BulkImportComponent — prices entity export', () => {
  it('selecting the prices entity lazily loads companies and its active price lists', async () => {
    makeBed({ listEntitiesImpl: () => of(PRICES_ENTITIES) });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const productSvc = TestBed.inject(ProductService) as any;
    await vi.runAllTimersAsync();

    expect(comp.isPricesEntity()).toBe(true);
    expect(comp.companies().length).toBe(1);
    expect(productSvc.listPriceLists).toHaveBeenCalledWith('10');
    expect(comp.priceLists().length).toBe(1);
    expect(comp.priceLists()[0].code).toBe('RETAIL');
  });

  it('requires a price-list selection before exporting', async () => {
    makeBed({ listEntitiesImpl: () => of(PRICES_ENTITIES) });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();

    comp.exportCurrent();

    expect(svc.exportCurrent).not.toHaveBeenCalled();
    expect(comp.exportError()).toBeTruthy();
  });

  it('passes the selected price-list code through to the export call', async () => {
    makeBed({ listEntitiesImpl: () => of(PRICES_ENTITIES) });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();

    comp.onPriceListCodeChange('RETAIL');
    comp.exportCurrent();
    await vi.runAllTimersAsync();

    expect(svc.exportCurrent).toHaveBeenCalledWith('prices', 'RETAIL', '');
  });
});

// ── G-52 go-live imports: upload options, CSV, all-or-nothing ────────────────────

describe('BulkImportComponent — upload options (G-52)', () => {
  const OTB: EntityDescriptor[] = [
    {
      key: 'opening-trial-balance',
      label: 'Opening trial balance (go-live)',
      permissionCode: 'GL.MANAGE',
      atomic: true,
      guidance: 'Import this last.',
      options: [
        { key: 'goLiveDate', label: 'Go-live date', type: 'DATE', required: true, help: null, choices: null },
        { key: 'acceptDifferences', label: 'Accept differences', type: 'BOOLEAN', required: false, help: null, choices: null },
      ],
    },
  ];

  it('waits for a required option, then sends the option values with the file', async () => {
    makeBed({ listEntitiesImpl: () => of(OTB) });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();

    comp.onFileSelected(fileChangeEvent(new File(['a'], 'tb.csv', { type: 'text/csv' })));
    await vi.runAllTimersAsync();
    expect(svc.validate).not.toHaveBeenCalled();
    expect(comp.validateError()).toContain('Go-live date');

    comp.setOption('goLiveDate', '2026-12-31');
    comp.setOption('acceptDifferences', true);
    await vi.runAllTimersAsync();
    expect(svc.validate).toHaveBeenLastCalledWith('opening-trial-balance', expect.any(File), {
      goLiveDate: '2026-12-31',
      acceptDifferences: 'true',
    }, '');

    await comp.commit();
    await vi.runAllTimersAsync();
    expect(svc.commit).toHaveBeenCalledWith('opening-trial-balance', expect.any(File), {
      goLiveDate: '2026-12-31',
      acceptDifferences: 'true',
    }, '');
  });

  it('reports an all-or-nothing commit with errors as nothing imported', async () => {
    makeBed({
      listEntitiesImpl: () => of(OTB),
      commitImpl: () => of(makeReport({ mode: 'COMMIT', errors: 1, atomic: true, created: 0, updated: 0 })),
    });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    const alerts = TestBed.inject(AlertService) as any;
    await vi.runAllTimersAsync();

    comp.setOption('goLiveDate', '2026-12-31');
    comp.onFileSelected(fileChangeEvent(makeXlsxFile('tb.xlsx')));
    await vi.runAllTimersAsync();
    await comp.commit();
    await vi.runAllTimersAsync();

    expect(alerts.error).toHaveBeenCalledWith('Nothing was imported', expect.any(String));
  });

  it('clears the options when another entity is picked', async () => {
    makeBed({ listEntitiesImpl: () => of([...OTB, ...ENTITIES]) });
    const comp = TestBed.createComponent(BulkImportComponent).componentInstance;
    await vi.runAllTimersAsync();

    comp.setOption('goLiveDate', '2026-12-31');
    comp.onEntityChange('PRODUCT');
    expect(comp.optionValue('goLiveDate')).toBe('');
    expect(comp.entityOptions()).toEqual([]);
  });
});

// ── Stock: which branch (issue #599) ──────────────────────────────────────────

describe('BulkImportComponent — stock branch', () => {
  it('sends the branch chosen on the page, names it in the confirmation, and drops a checked file on a change', async () => {
    makeBed({ listEntitiesImpl: () => of([{ ...ENTITIES[0], key: 'stock', label: 'Stock on-hand levels' }]) });
    const confirm = vi.fn((_: { message: string }) => Promise.resolve(true));
    TestBed.overrideProvider(ConfirmService, { useValue: { confirm } });
    TestBed.overrideProvider(ReportFilterOptionsService, {
      useValue: {
        activeCompanyBranchOptions: () => of([{ uid: 'B1', label: 'Main' }, { uid: 'B2', label: 'Second shop' }]),
      },
    });
    const fixture = TestBed.createComponent(BulkImportComponent);
    const comp = fixture.componentInstance;
    const svc = TestBed.inject(BulkImportService) as any;
    await vi.runAllTimersAsync();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#bulkBranch').options.length).toBe(2);

    comp.onStockBranchChange('B2');
    comp.exportCurrent();
    expect(svc.exportCurrent).toHaveBeenCalledWith('stock', undefined, 'B2');
    const file = makeXlsxFile('counts.xlsx');
    comp.onFileSelected(fileChangeEvent(file));
    expect(svc.validate).toHaveBeenCalledWith('stock', file, {}, 'B2');
    await comp.commit();
    expect(confirm.mock.calls[0][0].message).toContain('This will change stock at Second shop only');
    expect(svc.commit).toHaveBeenCalledWith('stock', file, {}, 'B2');

    comp.onStockBranchChange('B1');
    expect(comp.selectedFile()).toBeNull();
    expect(comp.report()).toBeNull();
  });
});
