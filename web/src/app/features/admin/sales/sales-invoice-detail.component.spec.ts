/**
 * SalesInvoiceDetailComponent — product-scoped unit picker + Print PDF specs.
 *
 * Suite A — product-scoped unit picker:
 *  1. Selecting a product calls listProductUnits(productUid).
 *  2. Unit dropdown is populated with ONLY the returned units.
 *  3. First returned unit (base unit) is pre-selected after product pick.
 *  4. Unit list is cleared when a new product search starts.
 *  5. lineUnitsState transitions loading → idle.
 *  6. lineUnitsState set to 'error' when listProductUnits fails.
 *
 * Suite E — stated unit price on the add-line form (order-to-cash):
 *  1. The typed price is sent as unitPriceOverride; an ordinary line omits it.
 *  2. A zero / negative / non-numeric price is refused client-side, naming the way out.
 *  3. The screen says up front whether the catalogue can price the product.
 *  4. The server's refusal is shown on the form.
 *
 * Suite C — Print PDF (mirrors PurchaseOrderDetailComponent's pattern):
 *  1. printPdf() calls DocumentsService.renderBlob('INVOICE', uid).
 *  2. Button hidden on DRAFT (a draft has no rendered document).
 *  3. Button shown on FINALISED and on VOID.
 *  4. Button hidden without DOCUMENT.RENDER.
 *  5. printError surfaces the friendly server message on failure.
 */
import { provideHttpClient, HttpErrorResponse } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { SessionStore } from '../../../core/auth/session.store';
import { ProductService } from '../products/product.service';
import { DocumentsService } from '../documents/documents.service';
import { SalesService } from './sales.service';
import { SalesInvoiceDetailComponent } from './sales-invoice-detail.component';

// ── Stubs ──────────────────────────────────────────────────────────────────────

const STUB_INVOICE = {
  uid: 'INV-UID-1', id: '1', companyId: '10', branchId: '1',
  invoiceNumber: null, status: 'DRAFT', documentType: 'INVOICE',
  customerId: '3', customerName: 'Customer A',
  agentId: null, agentName: null,
  routeCode: null, routeName: null,
  currency: 'TZS', netTotalAmount: '0', vatTotalAmount: '0', grossTotalAmount: '0',
  notes: null, finalisedAt: null, finalisedBy: null,
  voidReason: null, postedGlEntryUid: null as string | null, createdAt: null,
};

const STUB_UNITS = [
  { uid: 'U-EACH', id: '1', code: 'EA', name: 'Each', symbol: 'ea', status: 'ACTIVE' },
  { uid: 'U-CRATE', id: '3', code: 'CR', name: 'Crate', symbol: 'cr', status: 'ACTIVE' },
];

const STUB_PRODUCT = {
  uid: 'PROD-UID-2', id: '7', code: 'P002', name: 'Beverage',
  status: 'ACTIVE', companyId: '10',
};

/** A base-unit price row for the invoice's company — the "catalogue can price it" case. */
const STUB_PRICE = {
  id: '1', productId: '7', priceListId: '1', priceListUid: 'PL-UID-1',
  priceListCode: 'STD', priceListName: 'Standard', companyId: '10',
  price: { amount: '2500.00', currency: 'TZS' },
  unitUid: null, unitCode: null, unitName: null,
};

// ── Line stub (FR-SALES-08 price override + weighed-goods requestedQuantity) ───

const STUB_LINE = {
  id: '1', uid: 'LN-UID-1', invoiceId: '1', companyId: '10', branchId: '1',
  productId: '7', productCode: 'P002', productName: 'Beverage',
  unitId: '1', unitName: 'Each',
  quantity: '10', qtyInBase: '10', requestedQuantity: 10 as number | null,
  listPriceAmount: '100', unitPriceAmount: '100',
  priceOverridden: false, overriddenBy: null,
  lineDiscountAmount: null, lineDiscountPercent: null,
  vatStatus: 'STANDARD', vatRate: '0.18',
  netAmount: '1000', vatAmount: '180', grossAmount: '1180',
  priceInclusive: false, currency: 'TZS',
  createdAt: null, createdBy: null,
};

// ── Fiscal receipt stubs (D-6: EFD, ADR-0049) ───────────────────────────────────

const STUB_FISCAL_ISSUED = {
  uid: 'FR-UID-1', invoiceUid: 'INV-UID-1', status: 'ISSUED',
  providerCode: 'SIMULATED', fiscalNumber: 'EFD-000123',
  verificationUrl: 'https://verify.example.tra/EFD-000123',
  deviceSerial: 'DEV-1', issuedAt: '2026-07-04T10:00:00Z',
  attemptCount: 1, errorDetail: null, version: '0', createdAt: '2026-07-04T10:00:00Z',
};

const STUB_FISCAL_NOT_CONFIGURED = {
  uid: 'FR-UID-2', invoiceUid: 'INV-UID-1', status: 'NOT_CONFIGURED',
  providerCode: 'NOT_CONFIGURED', fiscalNumber: null, verificationUrl: null,
  deviceSerial: null, issuedAt: null,
  attemptCount: 1, errorDetail: 'No EFD device is configured for this company yet.',
  version: '0', createdAt: '2026-07-04T10:00:00Z',
};

const STUB_FISCAL_FAILED = {
  uid: 'FR-UID-3', invoiceUid: 'INV-UID-1', status: 'FAILED',
  providerCode: 'TRA_VFD', fiscalNumber: null, verificationUrl: null,
  deviceSerial: null, issuedAt: null,
  attemptCount: 2, errorDetail: 'The device could not be reached.',
  version: '1', createdAt: '2026-07-04T10:00:00Z',
};

function makeBed(overrides: {
  listProductUnitsSpy?: ReturnType<typeof vi.fn>;
  invoice?: Omit<typeof STUB_INVOICE, 'finalisedBy'> & { finalisedBy?: string | null; finalisedByName?: string | null };
  lines?: (typeof STUB_LINE)[];
  renderBlobSpy?: ReturnType<typeof vi.fn>;
  hasPermission?: ReturnType<typeof vi.fn>;
  getFiscalReceiptSpy?: ReturnType<typeof vi.fn>;
  issueFiscalReceiptSpy?: ReturnType<typeof vi.fn>;
  overrideLinePriceSpy?: ReturnType<typeof vi.fn>;
  addLineSpy?: ReturnType<typeof vi.fn>;
  listPricesSpy?: ReturnType<typeof vi.fn>;
} = {}) {
  const listProductUnitsSpy =
    overrides.listProductUnitsSpy ?? vi.fn(() => of(STUB_UNITS));
  // SAL-28: the price hint comes from POST /product-prices/resolve — one row per asked product.
  const listPricesSpy = overrides.listPricesSpy ?? vi.fn((req: { productUids: string[] }) => of(
    req.productUids.map((uid) => ({
      productUid: uid, unitUid: null, amount: STUB_PRICE.price.amount, currency: 'TZS',
      vatInclusive: false, status: 'RESOLVED',
    })),
  ));
  const invoice = overrides.invoice ?? STUB_INVOICE;
  const lines = overrides.lines ?? [];
  const renderBlobSpy = overrides.renderBlobSpy ?? vi.fn(() => of(new Blob(['%PDF'])));
  const hasPermission = overrides.hasPermission ?? vi.fn(() => true);
  const getFiscalReceiptSpy = overrides.getFiscalReceiptSpy ?? vi.fn(() => of(null));
  const issueFiscalReceiptSpy = overrides.issueFiscalReceiptSpy ?? vi.fn(() => of(STUB_FISCAL_ISSUED));
  const overrideLinePriceSpy =
    overrides.overrideLinePriceSpy ?? vi.fn(() => of({ ...STUB_LINE, unitPriceAmount: '90', priceOverridden: true }));
  const addLineSpy = overrides.addLineSpy ?? vi.fn(() => of({}));
  const alertsSpy = { success: vi.fn(), error: vi.fn() };

  TestBed.configureTestingModule({
    imports: [SalesInvoiceDetailComponent],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      {
        provide: SalesService,
        useValue: {
          getByUid: vi.fn(() => of(invoice)),
          listLines: vi.fn(() => of(lines)),
          listPayments: vi.fn(() => of([])),
          addLine: addLineSpy,
          removeLine: vi.fn(() => of(undefined)),
          addPayment: vi.fn(() => of({})),
          removePayment: vi.fn(() => of(undefined)),
          finalise: vi.fn(() => of(STUB_INVOICE)),
          void: vi.fn(() => of(STUB_INVOICE)),
          getFiscalReceipt: getFiscalReceiptSpy,
          issueFiscalReceipt: issueFiscalReceiptSpy,
          overrideLinePrice: overrideLinePriceSpy,
        },
      },
      {
        provide: ProductService,
        useValue: {
          list: vi.fn(() => of({ rows: [], meta: {} })),
          listProductUnits: listProductUnitsSpy,
          resolveUnitPrices: listPricesSpy,
        },
      },
      {
        provide: DocumentsService,
        useValue: { renderBlob: renderBlobSpy },
      },
      {
        provide: AlertService,
        useValue: alertsSpy,
      },
      {
        provide: SessionStore,
        useValue: {
          hasPermission,
          isAuthenticated: signal(true),
          user: signal(null),
          permissions: signal([]),
          activeBranchUid: signal(null),
        },
      },
    ],
  });

  return {
    listProductUnitsSpy, renderBlobSpy, getFiscalReceiptSpy, issueFiscalReceiptSpy,
    overrideLinePriceSpy, addLineSpy, alertsSpy, listPricesSpy,
  };
}

// ── Specs ──────────────────────────────────────────────────────────────────────

describe('SalesInvoiceDetailComponent — product-scoped unit picker', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  // ── 1. Selecting a product calls listProductUnits ──────────────────────────

  it('calls listProductUnits with the selected product uid', async () => {
    const { listProductUnitsSpy } = makeBed();
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.selectProduct(STUB_PRODUCT as any);

    expect(listProductUnitsSpy).toHaveBeenCalledWith('PROD-UID-2');
  });

  // ── 2. Unit dropdown populated with ONLY the returned units ───────────────

  it('populates lineUnits exclusively with units from listProductUnits', async () => {
    makeBed();
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.selectProduct(STUB_PRODUCT as any);
    await vi.runAllTimersAsync();

    expect(comp.lineUnits()).toHaveLength(2);
    expect(comp.lineUnits().map((u) => u.uid)).toEqual(['U-EACH', 'U-CRATE']);
  });

  // ── 3. First returned unit (base) is pre-selected ─────────────────────────

  it('pre-selects the first returned unit (base unit) after product pick', async () => {
    makeBed();
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.selectProduct(STUB_PRODUCT as any);
    await vi.runAllTimersAsync();

    expect(comp.newLineUnitUid()).toBe('U-EACH');
  });

  // ── 4. Unit list cleared when product search changes ──────────────────────

  it('clears lineUnits and resets unit selection when product search changes', async () => {
    makeBed();
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.selectProduct(STUB_PRODUCT as any);
    await vi.runAllTimersAsync();
    expect(comp.lineUnits().length).toBeGreaterThan(0);

    comp.onProductSearchChange('');
    expect(comp.lineUnits()).toHaveLength(0);
    expect(comp.newLineUnitUid()).toBe('');
    expect(comp.selectedProduct()).toBeNull();
  });

  // ── 5. lineUnitsState resolves to idle after a successful product pick ────

  it('lineUnitsState is idle after listProductUnits resolves successfully', async () => {
    makeBed();
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.selectProduct(STUB_PRODUCT as any);
    await vi.runAllTimersAsync();

    // After the synchronous of() resolves, state must be idle (not loading or error).
    expect(comp.lineUnitsState()).toBe('idle');
  });

  // ── 6. lineUnitsState set to error on failure ─────────────────────────────

  it('sets lineUnitsState to error when listProductUnits fails', async () => {
    makeBed({
      listProductUnitsSpy: vi.fn(() => throwError(() => new Error('network'))),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.selectProduct(STUB_PRODUCT as any);
    await vi.runAllTimersAsync();

    expect(comp.lineUnitsState()).toBe('error');
  });
});

// ── View Journal link (UPR: mirror AP bill-detail's posted-GL-entry link) ──────

describe('SalesInvoiceDetailComponent — View Journal link', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('shows the View Journal link when postedGlEntryUid is set', async () => {
    makeBed({ invoice: { ...STUB_INVOICE, status: 'FINALISED', postedGlEntryUid: 'GL-UID-9' } });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    const anchors: HTMLAnchorElement[] = Array.from(fixture.nativeElement.querySelectorAll('a'));
    const journalLink = anchors.find((a) => a.textContent?.includes('View Journal'));
    expect(journalLink).toBeTruthy();
    expect(journalLink?.getAttribute('href')).toBe('/admin/gl/journals/uid/GL-UID-9');
  });

  it('does not show the View Journal link when postedGlEntryUid is null', async () => {
    makeBed({ invoice: { ...STUB_INVOICE, postedGlEntryUid: null } });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    const anchors: HTMLAnchorElement[] = Array.from(fixture.nativeElement.querySelectorAll('a'));
    expect(anchors.some((a) => a.textContent?.includes('View Journal'))).toBe(false);
  });
});

// ── Print PDF (salesperson ask: hand over a rendered invoice) ──────────────────

describe('SalesInvoiceDetailComponent — Print PDF', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('calls DocumentsService.renderBlob with INVOICE + the invoice uid on click', async () => {
    const { renderBlobSpy } = makeBed({ invoice: { ...STUB_INVOICE, status: 'FINALISED' } });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.printPdf();

    expect(renderBlobSpy).toHaveBeenCalledWith('INVOICE', 'INV-UID-1');
  });

  it('hides the Print PDF button on a DRAFT invoice', async () => {
    makeBed({ invoice: { ...STUB_INVOICE, status: 'DRAFT' } });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    const buttons: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('button'));
    expect(buttons.some((b) => b.textContent?.includes('Print PDF'))).toBe(false);
  });

  it('shows the Print PDF button on a FINALISED invoice', async () => {
    makeBed({ invoice: { ...STUB_INVOICE, status: 'FINALISED' } });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    const buttons: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('button'));
    expect(buttons.some((b) => b.textContent?.includes('Print PDF'))).toBe(true);
  });

  it('shows the Print PDF button on a VOID invoice', async () => {
    makeBed({ invoice: { ...STUB_INVOICE, status: 'VOID' } });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    const buttons: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('button'));
    expect(buttons.some((b) => b.textContent?.includes('Print PDF'))).toBe(true);
  });

  it('hides the Print PDF button when the user lacks DOCUMENT.RENDER', async () => {
    makeBed({
      invoice: { ...STUB_INVOICE, status: 'FINALISED' },
      hasPermission: vi.fn((code: string) => code !== 'DOCUMENT.RENDER'),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    const buttons: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('button'));
    expect(buttons.some((b) => b.textContent?.includes('Print PDF'))).toBe(false);
  });

  it('sets printError with the friendly server message when renderBlob fails', async () => {
    const errResponse = new HttpErrorResponse({
      error: new Blob([JSON.stringify({ errors: ['Document templates aren’t set up.'] })],
        { type: 'application/json' }),
      status: 409,
    });
    makeBed({
      invoice: { ...STUB_INVOICE, status: 'FINALISED' },
      renderBlobSpy: vi.fn(() => throwError(() => errResponse)),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.printPdf();
    await vi.runAllTimersAsync();

    expect(comp.printing()).toBe(false);
    expect(comp.printError()).toBe('Document templates aren’t set up.');
  });
});

// ── Fiscal receipt panel (D-6: EFD, ADR-0049) ──────────────────────────────────

describe('SalesInvoiceDetailComponent — Fiscal receipt panel', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('hides the panel on a DRAFT invoice', async () => {
    makeBed({ invoice: { ...STUB_INVOICE, status: 'DRAFT' } });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).not.toContain('Fiscal Receipt');
  });

  it('loads the receipt for a FINALISED invoice and shows "Not issued" + Issue button when absent', async () => {
    const { getFiscalReceiptSpy } = makeBed({ invoice: { ...STUB_INVOICE, status: 'FINALISED' } });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect(getFiscalReceiptSpy).toHaveBeenCalledWith('INV-UID-1');
    expect(fixture.nativeElement.textContent).toContain('Not issued');
    const buttons: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('button'));
    expect(buttons.some((b) => b.textContent?.includes('Issue EFD receipt'))).toBe(true);
  });

  it('shows a neutral badge + guidance for NOT_CONFIGURED', async () => {
    makeBed({
      invoice: { ...STUB_INVOICE, status: 'FINALISED' },
      getFiscalReceiptSpy: vi.fn(() => of(STUB_FISCAL_NOT_CONFIGURED)),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Not configured');
    expect(fixture.nativeElement.textContent).toContain('No EFD device is configured for this company yet.');
    const buttons: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('button'));
    expect(buttons.some((b) => b.textContent?.includes('Retry EFD receipt'))).toBe(true);
  });

  it('shows a danger badge + friendly error + Retry for FAILED', async () => {
    makeBed({
      invoice: { ...STUB_INVOICE, status: 'FINALISED' },
      getFiscalReceiptSpy: vi.fn(() => of(STUB_FISCAL_FAILED)),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    const badge = fixture.nativeElement.querySelector('.status-tag--danger');
    expect(badge?.textContent).toContain('Failed');
    expect(fixture.nativeElement.textContent).toContain('The device could not be reached.');
    const buttons: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('button'));
    expect(buttons.some((b) => b.textContent?.includes('Retry EFD receipt'))).toBe(true);
  });

  it('shows fiscal number + verification link for ISSUED, with no issue/retry button', async () => {
    makeBed({
      invoice: { ...STUB_INVOICE, status: 'FINALISED' },
      getFiscalReceiptSpy: vi.fn(() => of(STUB_FISCAL_ISSUED)),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    // Two `.status-tag--ok` badges exist (header invoice-status FINALISED + fiscal ISSUED) —
    // find the one carrying the fiscal status text specifically.
    const badges: HTMLElement[] = Array.from(fixture.nativeElement.querySelectorAll('.status-tag--ok'));
    expect(badges.some((b) => b.textContent?.includes('Issued'))).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('EFD-000123');

    const link: HTMLAnchorElement | null = fixture.nativeElement.querySelector(
      'a[href="https://verify.example.tra/EFD-000123"]',
    );
    expect(link).toBeTruthy();
    expect(link?.getAttribute('target')).toBe('_blank');
    expect(link?.getAttribute('rel')).toBe('noopener');

    const buttons: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('button'));
    expect(buttons.some((b) => b.textContent?.includes('EFD receipt'))).toBe(false);
  });

  it('hides the Issue/Retry button without FISCAL.MANAGE', async () => {
    makeBed({
      invoice: { ...STUB_INVOICE, status: 'FINALISED' },
      hasPermission: vi.fn((code: string) => code !== 'FISCAL.MANAGE'),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    // Panel itself still renders (FISCAL.VIEW granted) but with no action button.
    expect(fixture.nativeElement.textContent).toContain('Fiscal Receipt');
    const buttons: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('button'));
    expect(buttons.some((b) => b.textContent?.includes('EFD receipt'))).toBe(false);
  });

  it('hides the whole panel without FISCAL.VIEW', async () => {
    makeBed({
      invoice: { ...STUB_INVOICE, status: 'FINALISED' },
      hasPermission: vi.fn((code: string) => code !== 'FISCAL.VIEW'),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).not.toContain('Fiscal Receipt');
  });

  it('clicking Issue calls issueFiscalReceipt, updates the panel, and shows a success alert', async () => {
    const { issueFiscalReceiptSpy, alertsSpy } = makeBed({
      invoice: { ...STUB_INVOICE, status: 'FINALISED' },
      getFiscalReceiptSpy: vi.fn(() => of(null)),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    await comp.issueFiscalReceipt();
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect(issueFiscalReceiptSpy).toHaveBeenCalledWith('INV-UID-1');
    expect(comp.fiscalReceipt()?.status).toBe('ISSUED');
    expect(alertsSpy.success).toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('EFD-000123');
  });

  it('shows an error alert (not success) when the issue returns a non-ISSUED outcome (200 NOT_CONFIGURED)', async () => {
    // The endpoint returns 200 for every outcome — a NOT_CONFIGURED/FAILED result did NOT produce a
    // receipt and must not surface as a green success toast (D-6 review fix).
    const { alertsSpy } = makeBed({
      invoice: { ...STUB_INVOICE, status: 'FINALISED' },
      getFiscalReceiptSpy: vi.fn(() => of(null)),
      issueFiscalReceiptSpy: vi.fn(() => of(STUB_FISCAL_NOT_CONFIGURED)),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    await comp.issueFiscalReceipt();
    await vi.runAllTimersAsync();

    expect(comp.fiscalReceipt()?.status).toBe('NOT_CONFIGURED');
    expect(alertsSpy.error).toHaveBeenCalled();
    expect(alertsSpy.success).not.toHaveBeenCalled();
  });

  it('surfaces a friendly alert.error when the issue call fails', async () => {
    const errResponse = new HttpErrorResponse({
      error: { errors: ['Could not reach the invoice.'] },
      status: 500,
    });
    const { alertsSpy } = makeBed({
      invoice: { ...STUB_INVOICE, status: 'FINALISED' },
      issueFiscalReceiptSpy: vi.fn(() => throwError(() => errResponse)),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    await comp.issueFiscalReceipt();
    await vi.runAllTimersAsync();

    expect(comp.issuingFiscal()).toBe(false);
    expect(alertsSpy.error).toHaveBeenCalledWith(
      'Could not issue the fiscal receipt.',
      'Could not reach the invoice.',
    );
  });
});

// ── Line price override (FR-SALES-08, BR-SALES-09, SALES.INVOICE.OVERRIDE) ─────

describe('SalesInvoiceDetailComponent — line price override', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); vi.restoreAllMocks(); TestBed.resetTestingModule(); });

  it('shows the Override price button on a DRAFT line with SALES.INVOICE.OVERRIDE', async () => {
    makeBed({ invoice: { ...STUB_INVOICE, status: 'DRAFT' }, lines: [STUB_LINE] });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    const buttons: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('button'));
    expect(buttons.some((b) => b.getAttribute('aria-label') === 'Override price for Beverage')).toBe(true);
  });

  it('hides the Override price button without SALES.INVOICE.OVERRIDE', async () => {
    makeBed({
      invoice: { ...STUB_INVOICE, status: 'DRAFT' },
      lines: [STUB_LINE],
      hasPermission: vi.fn((code: string) => code !== 'SALES.INVOICE.OVERRIDE'),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    const buttons: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('button'));
    expect(buttons.some((b) => b.getAttribute('aria-label') === 'Override price for Beverage')).toBe(false);
  });

  it('hides the Override price button on a non-DRAFT invoice (FINALISED)', async () => {
    makeBed({ invoice: { ...STUB_INVOICE, status: 'FINALISED' }, lines: [STUB_LINE] });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    const buttons: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('button'));
    expect(buttons.some((b) => b.getAttribute('aria-label') === 'Override price for Beverage')).toBe(false);
  });

  it('shows an "Overridden" indicator when priceOverridden is true', async () => {
    makeBed({
      invoice: { ...STUB_INVOICE, status: 'DRAFT' },
      lines: [{ ...STUB_LINE, priceOverridden: true }],
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Overridden');
  });

  it('does not show the "Overridden" indicator when priceOverridden is false', async () => {
    makeBed({
      invoice: { ...STUB_INVOICE, status: 'DRAFT' },
      lines: [{ ...STUB_LINE, priceOverridden: false }],
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).not.toContain('Overridden');
  });

  it('startOverridePrice() opens the inline form prefilled with the current unit price', async () => {
    makeBed({ invoice: { ...STUB_INVOICE, status: 'DRAFT' }, lines: [STUB_LINE] });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.startOverridePrice(STUB_LINE as any);

    expect(comp.overridingLineUid()).toBe('LN-UID-1');
    expect(comp.overridePriceInput()).toBe('100');
  });

  it('rejects a non-numeric or non-positive entered price without calling the service', async () => {
    const { overrideLinePriceSpy } = makeBed({ invoice: { ...STUB_INVOICE, status: 'DRAFT' }, lines: [STUB_LINE] });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.startOverridePrice(STUB_LINE as any);
    comp.overridePriceInput.set('0');
    await comp.saveOverridePrice(STUB_LINE as any);

    expect(overrideLinePriceSpy).not.toHaveBeenCalled();
    expect(comp.overridePriceError()).toBe('Enter a valid unit price greater than zero.');
  });

  it('saveOverridePrice() calls the service with the invoice/line uid + entered price, updates the row, and toasts success', async () => {
    const updatedLine = { ...STUB_LINE, unitPriceAmount: '90', priceOverridden: true };
    const { overrideLinePriceSpy, alertsSpy } = makeBed({
      invoice: { ...STUB_INVOICE, status: 'DRAFT' },
      lines: [STUB_LINE],
      overrideLinePriceSpy: vi.fn(() => of(updatedLine)),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.startOverridePrice(STUB_LINE as any);
    comp.overridePriceInput.set('90');
    await comp.saveOverridePrice(STUB_LINE as any);
    await vi.runAllTimersAsync();

    expect(overrideLinePriceSpy).toHaveBeenCalledWith('INV-UID-1', 'LN-UID-1', 90);
    expect(comp.overridingLineUid()).toBeNull();
    expect(comp.lines().find((l) => l.uid === 'LN-UID-1')?.unitPriceAmount).toBe('90');
    expect(alertsSpy.success).toHaveBeenCalled();
  });

  it('surfaces a friendly server error and keeps the form open on failure', async () => {
    const errResponse = new HttpErrorResponse({
      error: { errors: ['This invoice is no longer a draft.'] },
      status: 409,
    });
    makeBed({
      invoice: { ...STUB_INVOICE, status: 'DRAFT' },
      lines: [STUB_LINE],
      overrideLinePriceSpy: vi.fn(() => throwError(() => errResponse)),
    });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.startOverridePrice(STUB_LINE as any);
    comp.overridePriceInput.set('90');
    await comp.saveOverridePrice(STUB_LINE as any);
    await vi.runAllTimersAsync();

    expect(comp.overridingLineUid()).toBe('LN-UID-1');
    expect(comp.overridePriceError()).toBe('This invoice is no longer a draft.');
    expect(comp.overridePriceSaving()).toBe(false);
  });

  // ── Fat-finger soft guard (persona re-test, Sabina) — never blocks, only confirms ──────────
  // STUB_LINE.listPriceAmount is '100': >10x is >1000, <0.1x is <10.

  it('prompts via the confirm dialog for a wildly-high price (>10x list) and proceeds when confirmed', async () => {
    const { overrideLinePriceSpy } = makeBed({
      invoice: { ...STUB_INVOICE, status: 'DRAFT' },
      lines: [STUB_LINE],
      overrideLinePriceSpy: vi.fn(() => of({ ...STUB_LINE, unitPriceAmount: '2000', priceOverridden: true })),
    });
    const confirmSpy = vi.spyOn(TestBed.inject(ConfirmService), 'confirm').mockResolvedValue(true);
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.startOverridePrice(STUB_LINE as any);
    comp.overridePriceInput.set('2000'); // 20x the '100' list price
    await comp.saveOverridePrice(STUB_LINE as any);
    await vi.runAllTimersAsync();

    expect(confirmSpy).toHaveBeenCalledOnce();
    expect(confirmSpy).toHaveBeenCalledWith(expect.objectContaining({ message: expect.stringContaining('20× the list price (100)') }));
    expect(overrideLinePriceSpy).toHaveBeenCalledWith('INV-UID-1', 'LN-UID-1', 2000);
    expect(comp.overridingLineUid()).toBeNull();
  });

  it('prompts via the confirm dialog for a wildly-low price (<0.1x list) and proceeds when confirmed', async () => {
    const { overrideLinePriceSpy } = makeBed({
      invoice: { ...STUB_INVOICE, status: 'DRAFT' },
      lines: [STUB_LINE],
    });
    const confirmSpy = vi.spyOn(TestBed.inject(ConfirmService), 'confirm').mockResolvedValue(true);
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.startOverridePrice(STUB_LINE as any);
    comp.overridePriceInput.set('5'); // 0.05x the '100' list price
    await comp.saveOverridePrice(STUB_LINE as any);
    await vi.runAllTimersAsync();

    expect(confirmSpy).toHaveBeenCalledOnce();
    expect(overrideLinePriceSpy).toHaveBeenCalledWith('INV-UID-1', 'LN-UID-1', 5);
  });

  it('does NOT prompt for a normal override within ~0.1x–10x of the list price', async () => {
    const { overrideLinePriceSpy } = makeBed({
      invoice: { ...STUB_INVOICE, status: 'DRAFT' },
      lines: [STUB_LINE],
      overrideLinePriceSpy: vi.fn(() => of({ ...STUB_LINE, unitPriceAmount: '90', priceOverridden: true })),
    });
    const confirmSpy = vi.spyOn(TestBed.inject(ConfirmService), 'confirm');
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.startOverridePrice(STUB_LINE as any);
    comp.overridePriceInput.set('90'); // 0.9x the '100' list price
    await comp.saveOverridePrice(STUB_LINE as any);
    await vi.runAllTimersAsync();

    expect(confirmSpy).not.toHaveBeenCalled();
    expect(overrideLinePriceSpy).toHaveBeenCalledWith('INV-UID-1', 'LN-UID-1', 90);
  });

  it('does nothing and keeps the editor open when the user cancels the confirm', async () => {
    const { overrideLinePriceSpy } = makeBed({
      invoice: { ...STUB_INVOICE, status: 'DRAFT' },
      lines: [STUB_LINE],
    });
    const confirmSpy = vi.spyOn(TestBed.inject(ConfirmService), 'confirm').mockResolvedValue(false);
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.startOverridePrice(STUB_LINE as any);
    comp.overridePriceInput.set('2000'); // 20x the '100' list price
    await comp.saveOverridePrice(STUB_LINE as any);
    await vi.runAllTimersAsync();

    expect(confirmSpy).toHaveBeenCalledOnce();
    expect(overrideLinePriceSpy).not.toHaveBeenCalled();
    expect(comp.overridingLineUid()).toBe('LN-UID-1');
    expect(comp.overridePriceInput()).toBe('2000');
    expect(comp.overridePriceSaving()).toBe(false);
  });
});

// ── Weighed-goods scale-step rounding note (requestedQuantity) ─────────────────

describe('SalesInvoiceDetailComponent — weighed-goods rounding note', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('shows the "entered → billed" note when requestedQuantity differs from quantity', async () => {
    const roundedLine = { ...STUB_LINE, quantity: '0.815', requestedQuantity: 0.813 };
    makeBed({ invoice: { ...STUB_INVOICE, status: 'DRAFT' }, lines: [roundedLine] });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    expect(comp.quantityWasRounded(roundedLine as any)).toBe(true);
  });

  it('does not flag rounding when requestedQuantity equals quantity', async () => {
    makeBed({ invoice: { ...STUB_INVOICE, status: 'DRAFT' }, lines: [STUB_LINE] });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    expect(comp.quantityWasRounded(STUB_LINE as any)).toBe(false);
  });

  it('does not flag rounding when requestedQuantity is null', async () => {
    const legacyLine = { ...STUB_LINE, requestedQuantity: null };
    makeBed({ invoice: { ...STUB_INVOICE, status: 'DRAFT' }, lines: [legacyLine] });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    expect(comp.quantityWasRounded(legacyLine as any)).toBe(false);
  });

  it('renders the rounding note text in the DOM for a rounded line', async () => {
    const roundedLine = { ...STUB_LINE, quantity: '0.815', requestedQuantity: 0.813 };
    makeBed({ invoice: { ...STUB_INVOICE, status: 'DRAFT' }, lines: [roundedLine] });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('entered 0.813');
    expect(fixture.nativeElement.textContent).toContain('billed 0.815');
  });
});

// ── Suite D — manager-authorised discount (K7, UAT B3/#13) ────────────────────
//
// A wholesale or credit invoice that trips the company's discount ceiling used to be a dead end on
// this screen: the refusal appeared with no way forward, and the step-up existed only at the POS
// screen — so the answer to "the system won't take my discount" was "go and ring it on a till".
// These specs pin the affordance and, just as importantly, when it must NOT appear.

/** A refusal the way the server sends it: friendly text in errors[0], no code channel on this path. */
function refusal(status: number, message: string, data?: unknown): HttpErrorResponse {
  return new HttpErrorResponse({ status, error: { data: data ?? null, errors: [message] } });
}

describe('SalesInvoiceDetailComponent — manager-authorised discount', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  /** Drives the screen to "a discounted line was refused", the state the affordance answers. */
  async function refusedDiscountedLine(addLineSpy: ReturnType<typeof vi.fn>) {
    makeBed({ addLineSpy });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.selectProduct(STUB_PRODUCT as any);
    await vi.runAllTimersAsync();
    comp.newLineQty.set('10');
    comp.newLineDiscountPercent.set('60');
    comp.addLine();
    await vi.runAllTimersAsync();
    return { fixture, comp };
  }

  it('offers the step-up after the server refuses a discounted line', async () => {
    const addLineSpy = vi.fn(() =>
      throwError(() => refusal(409, 'The discount on Beverage is above 10% and needs a manager’s approval.')),
    );
    const { fixture, comp } = await refusedDiscountedLine(addLineSpy);

    expect(comp.canRequestDiscountApproval()).toBe(true);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Ask a supervisor');
  });

  it('does not offer it when the refusal names a rule no supervisor can override', async () => {
    // BLOCK: prompting for an approval that would be refused anyway is a lie told to a customer.
    const addLineSpy = vi.fn(() =>
      throwError(() =>
        refusal(422, 'That discount is not allowed.', {
          code: 'REJECTED',
          errorCode: 'DISCOUNT_ABOVE_CEILING',
        }),
      ),
    );
    const { comp } = await refusedDiscountedLine(addLineSpy);

    expect(comp.canRequestDiscountApproval()).toBe(false);
  });

  it('does not offer it when there is no discount to approve', async () => {
    const addLineSpy = vi.fn(() => throwError(() => refusal(409, 'Not enough stock.')));
    makeBed({ addLineSpy });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.selectProduct(STUB_PRODUCT as any);
    await vi.runAllTimersAsync();
    comp.newLineQty.set('10');
    comp.addLine();
    await vi.runAllTimersAsync();

    expect(comp.canRequestDiscountApproval()).toBe(false);
  });

  it('sends the approver uid on the retry and reports who signed', async () => {
    const addLineSpy = vi
      .fn()
      .mockImplementationOnce(() => throwError(() => refusal(409, 'Needs a manager.')))
      .mockImplementationOnce(() => of({}));
    const { fixture, comp } = await refusedDiscountedLine(addLineSpy);

    comp.requestDiscountApproval();
    expect(comp.approvalPromptOpen()).toBe(true);

    comp.onDiscountApprovalGranted({ authoriserUid: 'MGR-UID-1', authoriserName: 'Maria Manager' });
    await vi.runAllTimersAsync();

    expect(addLineSpy).toHaveBeenCalledTimes(2);
    expect(addLineSpy.mock.calls[0][1].discountAuthorisedByUid).toBeUndefined();
    expect(addLineSpy.mock.calls[1][1].discountAuthorisedByUid).toBe('MGR-UID-1');
    expect(comp.approvalPromptOpen()).toBe(false);
    fixture.detectChanges();
    // The line went through, so the form is reset — the approval must not linger on the next line.
    expect(comp.discountAuthorisedByUid()).toBeNull();
  });

  it('throws the approval away when the discount it was given for changes', async () => {
    const addLineSpy = vi
      .fn()
      .mockImplementationOnce(() => throwError(() => refusal(409, 'Needs a manager.')))
      .mockImplementation(() => throwError(() => refusal(409, 'Needs a manager.')));
    const { comp } = await refusedDiscountedLine(addLineSpy);

    comp.onDiscountApprovalGranted({ authoriserUid: 'MGR-UID-1', authoriserName: 'Maria Manager' });
    await vi.runAllTimersAsync();
    // The retry was refused again, so nothing is stamped; sign once more and then edit the figure.
    comp.discountAuthorisedByUid.set('MGR-UID-1');
    comp.discountAuthorisedByName.set('Maria Manager');

    comp.newLineDiscountPercent.set('80');
    comp.clearDiscountApproval();

    expect(comp.discountAuthorisedByUid()).toBeNull();
    expect(comp.discountAuthorisedByName()).toBeNull();
  });

  it('does not offer it for a failure a supervisor cannot fix', async () => {
    const addLineSpy = vi.fn(() =>
      throwError(() => refusal(403, 'You do not have permission to perform this action.')),
    );
    const { comp } = await refusedDiscountedLine(addLineSpy);

    expect(comp.canRequestDiscountApproval()).toBe(false);
  });
});

// ── Suite E — stated unit price on the add-line form (UAT: order-to-cash) ─────
//
// A company with no price list — every company on day one — could quote and order an uncatalogued
// product but never INVOICE it, because this screen alone never sent the price the seller typed
// (the quotation and sales-order screens both did). Invoicing is the step that bills the customer,
// so the whole chain was blocked here. These specs pin that the field is sent, that an ordinary
// line still leaves pricing to the catalogue, that a zero never reaches the server, and that a
// refusal is readable — the UAT's complaint was messages that do not say what to do.

/** Drives the screen to "a product is selected on a DRAFT invoice", ready to add a line. */
async function readyToAddLine(overrides: Parameters<typeof makeBed>[0] = {}) {
  const bed = makeBed(overrides);
  const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
  fixture.componentRef.setInput('uid', 'INV-UID-1');
  const comp = fixture.componentInstance;
  await vi.runAllTimersAsync();

  comp.selectProduct(STUB_PRODUCT as any);
  await vi.runAllTimersAsync();
  comp.newLineQty.set('3');
  return { ...bed, fixture, comp };
}

describe('SalesInvoiceDetailComponent — stated unit price', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('sends the typed price as unitPriceOverride', async () => {
    const { comp, addLineSpy } = await readyToAddLine();

    comp.newLineUnitPrice.set('2500');
    comp.addLine();
    await vi.runAllTimersAsync();

    expect(addLineSpy).toHaveBeenCalledTimes(1);
    expect(addLineSpy.mock.calls[0][1].unitPriceOverride).toBe('2500');
  });

  it('omits unitPriceOverride on an ordinary line so the catalogue prices it', async () => {
    const { comp, addLineSpy } = await readyToAddLine();

    comp.addLine();
    await vi.runAllTimersAsync();

    expect(addLineSpy.mock.calls[0][1].unitPriceOverride).toBeUndefined();
  });

  // A zero would give the goods away AND, reading as equal to the resolved price, would be stamped
  // as no override at all — so it must never leave the browser.
  it.each([
    ['0', 'a zero'],
    ['-5', 'a negative price'],
    ['abc', 'a non-numeric price'],
  ])('refuses %s without calling the server (%s)', async (typed) => {
    const { comp, addLineSpy } = await readyToAddLine();

    comp.newLineUnitPrice.set(typed);
    comp.addLine();
    await vi.runAllTimersAsync();

    expect(addLineSpy).not.toHaveBeenCalled();
    expect(comp.lineFormError()).toBe(
      'Enter a unit price greater than zero, or leave it blank to use the catalogue price.',
    );
  });

  it('shows the refusal of a zero price on the form, naming the way out', async () => {
    const { comp, fixture } = await readyToAddLine();

    comp.newLineUnitPrice.set('0');
    comp.addLine();
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    const alert = fixture.nativeElement.querySelector('form[aria-label="Add invoice line"] [role="alert"]');
    expect(alert?.textContent).toContain('greater than zero');
    expect(alert?.textContent).toContain('leave it blank to use the catalogue price');
  });

  it('clears the typed price once the line is added', async () => {
    const { comp } = await readyToAddLine();

    comp.newLineUnitPrice.set('2500');
    comp.addLine();
    await vi.runAllTimersAsync();

    expect(comp.newLineUnitPrice()).toBe('');
    expect(comp.priceState()).toBe('idle');
  });

  it('tells the user up front when the catalogue cannot price the product', async () => {
    const { comp, fixture } = await readyToAddLine({ listPricesSpy: vi.fn(() => of([])) });
    fixture.detectChanges();

    expect(comp.priceState()).toBe('missing');
    expect(fixture.nativeElement.textContent).toContain('No price set for this product yet');
    expect(fixture.nativeElement.textContent).toContain('enter a unit price to bill it');
  });

  it('shows the list price when the catalogue has one', async () => {
    const { comp, fixture } = await readyToAddLine();
    fixture.detectChanges();

    expect(comp.priceState()).toBe('ok');
    expect(comp.resolvedPrice()).toBe('2500.00');
    expect(fixture.nativeElement.textContent).toContain('List price 2,500.00');
  });

  // SAL-28: the hint is what the server will charge in the SELECTED unit, for this customer and
  // currency — a crate is not quoted at the per-bottle price.
  it('asks the server for the price in the selected unit and re-asks when the unit changes', async () => {
    const { comp, listPricesSpy } = await readyToAddLine();

    expect(listPricesSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ unitUid: 'U-EACH', currency: 'TZS' }));

    comp.onLineUnitChange('U-CRATE');
    await vi.runAllTimersAsync();

    expect(listPricesSpy).toHaveBeenLastCalledWith(expect.objectContaining({ unitUid: 'U-CRATE' }));
  });

  // Not knowing is not the same as knowing there is no price: claiming "no price set" on a failed
  // lookup would send the user off to configure a price list they may already have.
  it('says nothing when the price lookup itself fails', async () => {
    const { comp, fixture } = await readyToAddLine({
      listPricesSpy: vi.fn(() => throwError(() => new Error('network'))),
    });
    fixture.detectChanges();

    expect(comp.priceState()).toBe('idle');
    expect(fixture.nativeElement.textContent).not.toContain('No price set for this product yet');
  });

  it('surfaces the server’s refusal text on the form', async () => {
    const message =
      'This product has no price yet — no price list is configured for this company. '
      + 'Set up a price list, or enter a unit price on the line.';
    const { comp, fixture } = await readyToAddLine({
      addLineSpy: vi.fn(() => throwError(() => refusal(400, message))),
    });

    comp.addLine();
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect(comp.lineFormError()).toBe(message);
    expect(fixture.nativeElement.textContent).toContain('enter a unit price on the line');
  });

  it('clears the price hint when the search box is retyped', async () => {
    const { comp } = await readyToAddLine();
    expect(comp.priceState()).toBe('ok');

    comp.onProductSearchChange('other');

    expect(comp.priceState()).toBe('idle');
    expect(comp.resolvedPrice()).toBeNull();
  });
});

// ── Confirmation before finalise ───────────────────────────────────────────────

describe('SalesInvoiceDetailComponent — finalise confirmation', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function ready() {
    makeBed();
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();
    return { comp: fixture.componentInstance, sales: TestBed.inject(SalesService) as any };
  }

  it('finalises after the user confirms', async () => {
    const { comp, sales } = await ready();
    const confirmSpy = vi.spyOn(TestBed.inject(ConfirmService), 'confirm').mockResolvedValue(true);

    await comp.finalise();

    expect(confirmSpy).toHaveBeenCalledOnce();
    expect(sales.finalise).toHaveBeenCalledWith('INV-UID-1');
  });

  it('does NOT finalise when the user answers no', async () => {
    const { comp, sales } = await ready();
    const confirmSpy = vi.spyOn(TestBed.inject(ConfirmService), 'confirm').mockResolvedValue(false);

    await comp.finalise();

    expect(confirmSpy).toHaveBeenCalledOnce();
    expect(sales.finalise).not.toHaveBeenCalled();
    expect(comp.finalising()).toBe(false);
  });
});

describe('SalesInvoiceDetailComponent — VAT rate display', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('shows the fractional rate as a percentage', async () => {
    makeBed();
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();
    expect(comp.vatPercent('0.18')).toBe('18');
    expect(comp.vatPercent(0.075)).toBe('7.5');
    expect(comp.vatPercent('0')).toBe('0');
    expect(comp.vatPercent(null)).toBe('0');
  });

  it('names the finalising user, never the raw id', async () => {
    makeBed({ invoice: { ...STUB_INVOICE, status: 'FINALISED', finalisedAt: '2026-12-24T15:36:00Z',
      finalisedBy: '1', finalisedByName: 'Asha Mwanga' } as never });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toMatch(/by Asha Mwanga/);
    expect(text).not.toMatch(/by 1\b/);
  });

  it('omits "by" when the name is unresolved', async () => {
    makeBed({ invoice: { ...STUB_INVOICE, status: 'FINALISED', finalisedAt: '2026-12-24T15:36:00Z',
      finalisedBy: '1', finalisedByName: null } as never });
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).not.toMatch(/Finalised[^]*?\bby\b/);
  });
});

// ── IMEI / serial numbers on a draft line (ADR-0078) ─────────────────────────

describe('SalesInvoiceDetailComponent — items tracked by serial number', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function make(line: Record<string, unknown>) {
    makeBed({ lines: [{ ...STUB_LINE, quantity: '2', qtyInBase: '2', ...line } as typeof STUB_LINE] });
    const setLineSerials = vi.fn(() => of({}));
    (TestBed.inject(SalesService) as any).setLineSerials = setLineSerials;
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();
    return { fixture, comp: fixture.componentInstance, setLineSerials,
      text: () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ') };
  }

  it('asks for the numbers of a tracked line and saves them', async () => {
    const { fixture, comp, setLineSerials, text } = await make({ serialTracked: true, serials: [] });
    expect(text()).toContain('IMEI / serial numbers (0 of 2)');
    comp.startSerials(comp.lines()[0]);
    fixture.detectChanges();
    comp.serialsText.set('A1');
    comp.saveSerials(comp.lines()[0]);
    expect(comp.serialsError()).toContain('Enter 2');
    expect(setLineSerials).not.toHaveBeenCalled();

    comp.serialsText.set('A1\na2');
    comp.saveSerials(comp.lines()[0]);
    expect(setLineSerials).toHaveBeenCalledWith('INV-UID-1', 'LN-UID-1', ['A1', 'A2']);
    expect(comp.serialsLineUid()).toBeNull();
  });

  it('shows nothing new on a line that is not tracked', async () => {
    const { text } = await make({});
    expect(text()).toContain('Beverage');
    expect(text()).not.toContain('IMEI');
  });
});

// ── Export sale and buyer details (ADR-0082) ────────────────────────────────

describe('SalesInvoiceDetailComponent — sale without VAT', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function make(invoice: Record<string, unknown> = {}, perms = true) {
    makeBed({ invoice: { ...STUB_INVOICE, ...invoice } as typeof STUB_INVOICE, hasPermission: vi.fn(() => perms) });
    const markExport = vi.fn(() => of(STUB_INVOICE));
    (TestBed.inject(SalesService) as unknown as Record<string, unknown>)['markExport'] = markExport;
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();
    return { fixture, comp: fixture.componentInstance, markExport,
      text: () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ') };
  }

  it('needs a document number, then marks the draft as an export', async () => {
    const { fixture, comp, markExport, text } = await make();
    expect(text()).toContain('Export sale');
    comp.toggleExportForm();
    fixture.detectChanges();
    comp.submitExport();
    expect(comp.exportError()).toContain('document number');
    comp.exportReference.set(' EXP-7 ');
    comp.submitExport();
    expect(markExport).toHaveBeenCalledWith('INV-UID-1', 'EXP-7');
    expect(comp.showExportForm()).toBe(false);
  });

  it('offers no export on a relieved draft, a finalised invoice, or without permission', async () => {
    expect((await make({ vatReliefKind: 'EXEMPT_CUSTOMER', vatReliefRef: 'C-1' })).comp.canMarkExport()).toBe(false);
    TestBed.resetTestingModule();
    expect((await make({ status: 'FINALISED' })).comp.canMarkExport()).toBe(false);
    TestBed.resetTestingModule();
    expect((await make({}, false)).comp.canMarkExport()).toBe(false);
  });

  it('shows the buyer TIN and VRN and why there is no VAT', async () => {
    const { text } = await make({
      status: 'FINALISED', buyerTin: '100-200-300', buyerVrn: '40-000001-A',
      vatReliefKind: 'EXPORT', vatReliefRef: 'EXP-7',
    });
    expect(text()).toContain('100-200-300');
    expect(text()).toContain('40-000001-A');
    expect(text()).toContain('Export, document EXP-7');
  });
});

describe('SalesInvoiceDetailComponent — offers (ADR-0086)', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('names the offer on the line and reprices the draft on request', async () => {
    makeBed({ lines: [{ ...STUB_LINE, promotionId: '3', promotionName: 'Friday offer',
      promotionDiscountAmount: 50 } as typeof STUB_LINE] });
    const refreshOffers = vi.fn(() => of({}));
    (TestBed.inject(SalesService) as unknown as Record<string, unknown>)['refreshOffers'] = refreshOffers;
    const fixture = TestBed.createComponent(SalesInvoiceDetailComponent);
    fixture.componentRef.setInput('uid', 'INV-UID-1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Friday offer');
    expect(fixture.componentInstance.canRefreshOffers()).toBe(true);
    fixture.componentInstance.refreshOffers();
    expect(refreshOffers).toHaveBeenCalledWith('INV-UID-1');
  });
});
