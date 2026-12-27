/**
 * VariantReportComponent — behaviour and accessibility.
 *
 *  1. Runs on open; never calls the API without STOCK.VIEW or SALES.INVOICE.VIEW.
 *  2. Group totals and the split per variant are shown; mixed units show a dash, never a sum.
 *  3. A side the server withheld has no column at all, and a stock-only user is asked for no dates.
 *  4. Filters and export send the same thing.
 *  5. The route guard and the menu open on the endpoint's codes: either of the two.
 */
import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { CanActivateFn, UrlTree, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SessionStore } from '../../../core/auth/session.store';
import { ShellComponent } from '../../../layout/shell/shell.component';
import { ADMIN_ROUTES } from '../admin.routes';
import { VariantReportDto, VariantReportFilter } from './models/variant-report.model';
import { ReportFilterOptionsService } from './report-filter-options.service';
import { VariantReportComponent } from './variant-report.component';
import { VariantReportService } from './variant-report.service';

const attr = (name: string, value: string) => ({
  attributeUid: name, name, valueUid: value, value, sortOrder: 0,
});

const FIXTURE: VariantReportDto = {
  company: {
    name: 'Demo Shop', legalName: null, addressLine1: null, addressLine2: null, city: null,
    region: null, country: null, contactPhone: null, contactEmail: null, taxId: null, vrn: null,
  },
  fromDate: '2026-12-01', toDate: '2026-12-26', branchLabel: 'All branches', groupSearch: null,
  attributeFilter: null, currency: 'TZS', stockVisible: true, salesVisible: true,
  groups: [
    {
      groupUid: 'G1', groupName: 'Phone X', baseUnit: 'PCS', mixedUnits: false,
      onHand: 20, qtySold: 5, salesAmount: 5900,
      variants: [
        {
          productUid: 'P1', productCode: 'V1', productName: 'Phone X 64GB Black',
          attributes: [attr('Storage', '64GB'), attr('Colour', 'Black')], baseUnit: 'PCS',
          onHand: 12, qtySold: 5, salesAmount: 5900,
        },
        {
          productUid: 'P2', productCode: 'V2', productName: 'Phone X 64GB Blue',
          attributes: [attr('Storage', '64GB'), attr('Colour', 'Blue')], baseUnit: 'PCS',
          onHand: 8, qtySold: 0, salesAmount: 0,
        },
      ],
    },
    {
      groupUid: 'G2', groupName: 'Cable', baseUnit: null, mixedUnits: true,
      onHand: null, qtySold: null, salesAmount: 118,
      variants: [
        {
          productUid: 'P3', productCode: 'V3', productName: 'Cable Black',
          attributes: [attr('Colour', 'Black')], baseUnit: 'BOX',
          onHand: 2, qtySold: 1, salesAmount: 118,
        },
      ],
    },
  ],
  variantCount: 3, totalSalesAmount: 6018,
  attributeOptions: [
    { valueUid: 'BLACK', attributeName: 'Colour', value: 'Black' },
    { valueUid: 'BLUE', attributeName: 'Colour', value: 'Blue' },
    { valueUid: 'GB64', attributeName: 'Storage', value: '64GB' },
  ],
  generatedAt: '2026-12-26T08:00:00Z',
};

const STOCK_ONLY: VariantReportDto = {
  ...FIXTURE, fromDate: null, toDate: null, salesVisible: false, totalSalesAmount: null,
  groups: FIXTURE.groups.map((g) => ({
    ...g, qtySold: null, salesAmount: null,
    variants: g.variants.map((v) => ({ ...v, qtySold: null, salesAmount: null })),
  })),
};

function render(o: {
  dto?: VariantReportDto;
  codes?: string[];
  reportSpy?: ReturnType<typeof vi.fn>;
} = {}) {
  const codes = o.codes ?? ['STOCK.VIEW', 'SALES.INVOICE.VIEW', 'REPORT.EXPORT'];
  const reportSpy = o.reportSpy ?? vi.fn(() => of(o.dto ?? FIXTURE));
  const exportSpy = vi.fn(() => throwError(() => new Error('down')));
  TestBed.configureTestingModule({
    imports: [VariantReportComponent],
    providers: [
      { provide: VariantReportService, useValue: { report: reportSpy, export: exportSpy } },
      {
        provide: ReportFilterOptionsService,
        useValue: { branchOptions: vi.fn(() => of([{ uid: 'BR1', label: 'Head Office' }])) },
      },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: (c: string) => codes.includes(c),
          user: signal({ isRoot: false }),
        },
      },
    ],
  });
  const fixture = TestBed.createComponent(VariantReportComponent);
  fixture.detectChanges();
  const el = fixture.nativeElement as HTMLElement;
  const cells = (row: Element) =>
    [...row.querySelectorAll('th, td')].map((c) => c.textContent?.replace(/\s+/g, ' ').trim());
  return { fixture, el, cells, reportSpy, exportSpy, comp: fixture.componentInstance };
}

const lastFilter = (spy: ReturnType<typeof vi.fn>) =>
  spy.mock.calls[spy.mock.calls.length - 1][0] as VariantReportFilter;

describe('VariantReportComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('shows each group total and the split per variant', () => {
    const { el, cells, reportSpy } = render();
    expect(reportSpy).toHaveBeenCalledTimes(1);

    const rows = [...el.querySelectorAll('tbody tr')];
    expect(cells(rows[0])).toEqual(['Phone X', 'PCS', '20', '5', '5,900.00']);
    expect(cells(rows[1])).toEqual([
      '64GB / Black Phone X 64GB Black', 'V1', 'PCS', '12', '5', '5,900.00',
    ]);
    expect(cells(rows[2])[3]).toBe('8');
    expect(cells(el.querySelector('tfoot tr')!)).toEqual(['TOTAL', '6,018.00']);
  });

  it('shows a dash, not a sum, for a group kept in different units', () => {
    const { el, cells } = render();
    expect(cells(el.querySelectorAll('.group-row')[1])).toEqual([
      'Cable', 'Different units', '—', '—', '118.00',
    ]);
    expect(el.textContent).toContain('use different units');
  });

  it('never calls the API without either permission', () => {
    const { el, reportSpy } = render({ codes: ['REPORT.EXPORT', 'PRODUCT.VIEW'] });
    expect(reportSpy).not.toHaveBeenCalled();
    expect(el.textContent).toContain("don't have permission");
  });

  it('asks a stock-only user for no dates and shows no sales columns', () => {
    const { el, reportSpy } = render({ codes: ['STOCK.VIEW'], dto: STOCK_ONLY });
    expect(el.querySelector('#vr-from')).toBeNull();
    expect(lastFilter(reportSpy).fromDate).toBeNull();
    const heads = [...el.querySelectorAll('thead th')].map((h) => h.textContent?.trim());
    expect(heads).toEqual(['Group / variant', 'Code', 'Unit', 'On hand']);
    expect(el.querySelector('tfoot')).toBeNull();
    expect(el.textContent).not.toContain('Export Excel');
  });

  it('shows a sales-only user no stock column', () => {
    const { el } = render({
      codes: ['SALES.INVOICE.VIEW'], dto: { ...FIXTURE, stockVisible: false },
    });
    const heads = [...el.querySelectorAll('thead th')].map((h) => h.textContent?.trim());
    expect(heads).toEqual(['Group / variant', 'Code', 'Unit', 'Qty sold', 'Sales amount']);
  });

  it('offers the values under their attribute, and sends the same filter to run and export', () => {
    const { el, comp, fixture, reportSpy, exportSpy } = render();
    expect([...el.querySelectorAll('#vr-value optgroup')].map((g) => g.getAttribute('label')))
      .toEqual(['Colour', 'Storage']);

    comp.attributeValueUid.set('BLACK');
    comp.groupSearch.set('  phone ');
    comp.branchUid.set('BR1');
    comp.run();
    comp.export('CSV');

    const asked = lastFilter(reportSpy);
    expect(asked).toMatchObject({
      attributeValueUid: 'BLACK', groupSearch: 'phone', branchUid: 'BR1',
    });
    expect(exportSpy).toHaveBeenCalledWith(asked, 'CSV');
    fixture.detectChanges();
    expect(el.textContent).toContain('Could not export the report');
  });

  it('asks nothing of the server when the end date is before the start', () => {
    const { comp, reportSpy } = render();
    comp.fromDate.set('2026-12-02');
    comp.toDate.set('2026-12-01');
    comp.run();
    expect(reportSpy).toHaveBeenCalledTimes(1);
  });

  it("shows the server's sentence when a branch is refused", () => {
    const { el } = render({
      reportSpy: vi.fn(() => throwError(() => new HttpErrorResponse({
        status: 403, error: { errors: ['You are not assigned to that branch.'] },
      }))),
    });
    expect(el.textContent).toContain('You are not assigned to that branch.');
  });

  it('has no axe violations with results', async () => {
    await assertA11y(render().fixture);
  }, 20_000);

  it('has no axe violations when nothing matches', async () => {
    const { fixture, el } = render({ dto: { ...FIXTURE, groups: [], totalSalesAmount: 0 } });
    expect(el.textContent).toContain('No variants match these filters.');
    await assertA11y(fixture);
  }, 20_000);
});

describe('Stock and Sales by Variant — wiring', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ShellComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
  });
  afterEach(() => {
    TestBed.inject(SessionStore).clear();
    TestBed.resetTestingModule();
  });

  function signIn(codes: string[]): void {
    const session = TestBed.inject(SessionStore);
    session.clear();
    session.setSession('access-token', 'refresh-token', {
      uid: 'U1', username: 'clerk', displayName: 'Clerk', isRoot: false,
      activeCompanyUid: 'C1', activeBranchUid: 'B1', hasBranch: true,
    });
    session.setPermissions(codes);
  }

  it.each([
    [['STOCK.VIEW'], true],
    [['SALES.INVOICE.VIEW'], true],
    [['PRODUCT.VIEW', 'REPORT.EXPORT', 'INVENTORY.VALUATION.VIEW'], false],
  ])('route and menu for %j: %s', (codes, allowed) => {
    signIn(codes);
    const route = ADMIN_ROUTES.find((r) => r.path === 'reports/variants')!;
    const guard = route.canActivate![0] as CanActivateFn;
    const result = TestBed.runInInjectionContext(() => guard(null as never, null as never));
    expect(result === true).toBe(allowed);
    if (!allowed) expect(result).toBeInstanceOf(UrlTree);

    const shell = TestBed.createComponent(ShellComponent);
    shell.detectChanges();
    const links = shell.componentInstance.nav().flatMap((g) => g.items.map((i) => i.route));
    expect(links.includes('/admin/reports/variants')).toBe(allowed);
  });

  it('omits blank filters from the request', () => {
    TestBed.inject(VariantReportService).report({
      fromDate: '2026-12-01', toDate: '2026-12-26', branchUid: null, groupSearch: null,
      attributeValueUid: 'BLACK',
    }).subscribe();
    const req = TestBed.inject(HttpTestingController)
      .expectOne((r) => r.url.endsWith('/reports/variants'));
    expect(req.request.params.keys().sort()).toEqual(['attributeValueUid', 'fromDate', 'toDate']);
    req.flush(FIXTURE);
  });
});
