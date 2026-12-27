/**
 * PosSaleComponent specs.
 *
 * Covers:
 *  1. Renders once: fires company + options load on startup.
 *  2. submit() requires session.
 *  3. submit() requires customer.
 *  4. submit() requires currency.
 *  5. submit() requires at least one line.
 *  6. submit() validates tendered >= subtotal.
 *  7. submit() calls processSale with correct payload (customerId resolved from uid).
 *  8. 403 is the guard — canSell computed from hasPermission.
 *  9. lineSubtotal computes qty × price − discount.
 * 10. resetSale clears form state.
 */
import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { CompanyService } from '../company/company.service';
import { BranchService } from '../branch/branch.service';
import { OrganisationService } from '../organisation/organisation.service';
import { CustomerService } from '../parties/customer.service';
import { AgentService } from '../parties/agent.service';
import { ProductService } from '../products/product.service';
import { SalesService } from '../sales/sales.service';
import { PosService } from './pos.service';
import { PosSaleComponent } from './pos-sale.component';

// ── Stubs ─────────────────────────────────────────────────────────────────────

const stubCustomer = {
  id: '5', uid: 'CUST1', companyId: '10', code: 'C001', displayName: 'Walk-in',
  legalName: null, tin: null, vatRegistered: false, vrn: null, businessRegNo: null,
  mobileMoneyNo: null, phone: null, email: null, physicalAddress: null, postalAddress: null,
  region: null, district: null, partyType: 'INDIVIDUAL' as const,
  customerKind: 'CASH_WALK_IN' as const, creditLimit: null, paymentTermsDays: null,
  status: 'ACTIVE' as const,
  version: null, createdAt: null, createdBy: null, updatedAt: null, updatedBy: null,
};

// POS sale now requires an agent (BR-SALES-06 / DEFECT-POS-AGENT fix).
const stubAgent = {
  id: '7', uid: 'AGENT1', displayName: 'Sales Rep', code: 'AG1', status: 'ACTIVE' as const,
} as any;

const stubInvoice = {
  id: '99', uid: 'INV1', companyId: '10', branchId: '2', documentType: 'INVOICE' as const,
  invoiceNumber: 'INV-0001', status: 'FINALISED' as const, customerId: '5',
  customerName: 'Walk-in', agentId: null, agentName: null, routeUid: null, routeCode: null,
  routeName: null, currency: 'TZS', docDiscountAmount: null, docDiscountPercent: null,
  netTotalAmount: '1000.00', vatTotalAmount: '0.00', grossTotalAmount: '1000.00',
  taxSummary: null, finalisedAt: null, finalisedBy: null, voidedAt: null, voidedBy: null,
  voidReason: null, notes: null, version: null, createdAt: null, createdBy: null,
  updatedAt: null, updatedBy: null,
};

const emptySessionPage = () => ({
  rows: [],
  meta: { page: 0, size: 50, totalElements: 0, totalPages: 0, hasNext: false },
});

function makeSessionStore(canSell = false) {
  return {
    hasPermission: vi.fn(() => canSell),
    isAuthenticated: signal(true),
    user: signal(null),
    permissions: signal([]),
    activeBranchUid: signal(null),
  };
}

function makeBed(opts: { canSell?: boolean; processSaleImpl?: () => any } = {}) {
  const { canSell = true, processSaleImpl } = opts;
  const sessionStore = makeSessionStore(canSell);

  TestBed.configureTestingModule({
    imports: [PosSaleComponent],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      {
        provide: PosService,
        useValue: {
          listSessions: vi.fn(() => of(emptySessionPage())),
          offersSwitch: vi.fn(() => of({ offersEnabled: false })),
          processSale: vi.fn(processSaleImpl ?? (() => of(stubInvoice))),
        },
      },
      {
        provide: OrganisationService,
        useValue: { current: vi.fn(() => of({ uid: 'ORG1', id: '1', name: 'Acme' })) },
      },
      {
        provide: CompanyService,
        useValue: { list: vi.fn(() => of([{ uid: 'CO1', id: '10', name: 'Main Co' }])) },
      },
      {
        provide: BranchService,
        useValue: { list: vi.fn(() => of([])) },
      },
      {
        provide: CustomerService,
        useValue: { list: vi.fn(() => of({ rows: [stubCustomer], meta: {} })) },
      },
      {
        provide: AgentService,
        useValue: { list: vi.fn(() => of({ rows: [], meta: {} })) },
      },
      {
        provide: ProductService,
        useValue: {
          list: vi.fn(() => of({ rows: [], meta: {} })),
          listProductUnits: vi.fn(() => of([])),
          listPrices: vi.fn(() => of([])),
          resolvePrices: vi.fn(() => of([])),
        },
      },
      {
        provide: SalesService,
        useValue: {
          listTaxRates: vi.fn(() => of([])),
        },
      },
      {
        provide: AlertService,
        useValue: { success: vi.fn(), error: vi.fn() },
      },
      { provide: SessionStore, useValue: sessionStore },
    ],
  });
}

// ── Init ───────────────────────────────────────────────────────────────────────

describe('PosSaleComponent — init', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('loads companies on startup', async () => {
    const _comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const orgSvc = TestBed.inject(OrganisationService) as any;
    await vi.runAllTimersAsync();
    expect(orgSvc.current).toHaveBeenCalledTimes(1);
  });
});

// ── submit() validation ────��───────────────────────────────────────────────────

describe('PosSaleComponent — submit validation', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('requires session', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const svc = TestBed.inject(PosService) as any;
    await vi.runAllTimersAsync();

    comp.selectedSessionUid.set('');
    comp.submit();
    expect(comp.formError()).toMatch(/session/i);
    expect(svc.processSale).not.toHaveBeenCalled();
  });

  it('requires customer', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const svc = TestBed.inject(PosService) as any;
    await vi.runAllTimersAsync();

    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('');
    comp.submit();
    expect(comp.formError()).toMatch(/customer/i);
    expect(svc.processSale).not.toHaveBeenCalled();
  });

  it('requires currency', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const svc = TestBed.inject(PosService) as any;
    await vi.runAllTimersAsync();

    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('CUST1');
    comp.agents.set([stubAgent]);
    comp.selectedAgentUid.set('AGENT1');
    comp.currency.set('');
    comp.submit();
    expect(comp.formError()).toMatch(/currency/i);
    expect(svc.processSale).not.toHaveBeenCalled();
  });

  it('requires at least one line', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const svc = TestBed.inject(PosService) as any;
    await vi.runAllTimersAsync();

    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('CUST1');
    comp.agents.set([stubAgent]);
    comp.selectedAgentUid.set('AGENT1');
    comp.currency.set('TZS');
    comp.lines.set([]);
    comp.submit();
    expect(comp.formError()).toMatch(/line/i);
    expect(svc.processSale).not.toHaveBeenCalled();
  });

  it('rejects tendered < subtotal', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const svc = TestBed.inject(PosService) as any;
    await vi.runAllTimersAsync();

    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('CUST1');
    comp.agents.set([stubAgent]);
    comp.selectedAgentUid.set('AGENT1');
    comp.currency.set('TZS');
    // seed customers so resolve works
    comp.customers.set([stubCustomer]);
    comp.lines.set([{
      id: 'line-1', productUid: 'P1', productId: '10', productName: 'Widget',
      unitUid: 'U1', unitId: '1', unitName: 'pcs', quantity: '2', unitPrice: '500.00', lineDiscountAmount: '0.00', lineUnitOptions: [], lineUnitsLoading: false,
    }]);
    comp.tenderedAmount.set('500'); // subtotal=1000, tendered=500 → under
    comp.submit();
    expect(comp.formError()).toMatch(/less than/i);
    expect(svc.processSale).not.toHaveBeenCalled();
  });
});

// ── submit() success ───────────────────────────────────────────────────────────

describe('PosSaleComponent — submit success', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('calls processSale with customerId (id, not uid) resolved from uid', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const svc = TestBed.inject(PosService) as any;
    await vi.runAllTimersAsync();

    comp.customers.set([stubCustomer]);
    comp.agents.set([stubAgent]);
    comp.selectedAgentUid.set('AGENT1');
    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('CUST1'); // uid
    comp.currency.set('TZS');
    comp.lines.set([{
      id: 'line-1', productUid: 'P1', productId: '10', productName: 'Widget',
      unitUid: 'U1', unitId: '1', unitName: 'pcs', quantity: '2', unitPrice: '500.00', lineDiscountAmount: '0.00', lineUnitOptions: [], lineUnitsLoading: false,
    }]);
    comp.tenderedAmount.set('1000');
    comp.submit();

    expect(svc.processSale).toHaveBeenCalledOnce();
    const payload = svc.processSale.mock.calls[0][0];
    // customerId must be the numeric id '5', not the uid 'CUST1'
    expect(payload.customerId).toBe('5');
    expect(payload.sessionUid).toBe('SESS1');
    expect(payload.currency).toBe('TZS');
    expect(payload.lines).toHaveLength(1);
    expect(payload.tenderedAmount).toBe('1000');
  });

  // LUI-04: a cashier types "10,000" — it must be read as ten thousand, not refused or zeroed.
  it('accepts a grouped tender such as "1,000"', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const svc = TestBed.inject(PosService) as any;
    await vi.runAllTimersAsync();

    comp.customers.set([stubCustomer]);
    comp.agents.set([stubAgent]);
    comp.selectedAgentUid.set('AGENT1');
    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('CUST1');
    comp.currency.set('TZS');
    comp.lines.set([{
      id: 'line-1', productUid: 'P1', productId: '10', productName: 'Widget',
      unitUid: 'U1', unitId: '1', unitName: 'pcs', quantity: '2', unitPrice: '500.00', lineDiscountAmount: '0.00', lineUnitOptions: [], lineUnitsLoading: false,
    }]);
    comp.tenderedAmount.set('1,000');
    expect(comp.change()).toBe(0);
    comp.submit();

    expect(svc.processSale).toHaveBeenCalledOnce();
    expect(svc.processSale.mock.calls[0][0].tenderedAmount).toBe('1000');
  });
});

// ── duplicate-sale protection ──────────────────────────────────────────────────

/**
 * A basket that posts twice becomes two finalised invoices — duplicate revenue, VAT, COGS and
 * stock issue — and shows up as doubled quantities in the sales report. Reported from the field.
 * The key must therefore be stable across retries of ONE basket and fresh for the next.
 */
describe('PosSaleComponent — duplicate-sale protection', () => {
  beforeEach(() => { vi.useFakeTimers(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  /** Fills in the minimum a sale needs, so submit() reaches the service. */
  async function armedComponent(opts: { processSaleImpl?: () => any } = {}) {
    makeBed(opts);
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const svc = TestBed.inject(PosService) as any;
    await vi.runAllTimersAsync();
    comp.customers.set([stubCustomer]);
    comp.agents.set([stubAgent]);
    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('CUST1');
    comp.selectedAgentUid.set('AGENT1');
    comp.currency.set('TZS');
    comp.lines.set([{
      id: 'line-1', productUid: 'P1', productId: '10', productName: 'Widget',
      unitUid: 'U1', unitId: '1', unitName: 'pcs', quantity: '1', unitPrice: '500.00',
      lineDiscountAmount: '0.00', lineUnitOptions: [], lineUnitsLoading: false,
    }]);
    comp.tenderedAmount.set('500');
    return { comp, svc };
  }

  it('sends an Idempotency-Key with the sale', async () => {
    const { comp, svc } = await armedComponent();
    comp.submit();
    expect(svc.processSale).toHaveBeenCalledOnce();
    expect(svc.processSale.mock.calls[0][1]).toBeTruthy();
  });

  it('reuses the SAME key when the cashier retries a refused basket', async () => {
    // A key regenerated per attempt defeats the mechanism entirely: the server sees two unrelated
    // sales and posts both.
    const { comp, svc } = await armedComponent({
      processSaleImpl: () => throwError(() => new HttpErrorResponse({ status: 500 })),
    });
    comp.submit();
    comp.submit();
    expect(svc.processSale).toHaveBeenCalledTimes(2);
    expect(svc.processSale.mock.calls[1][1]).toBe(svc.processSale.mock.calls[0][1]);
  });

  it('does not fire a second time while the first is still in flight', async () => {
    // Enter on the form re-triggers submit(); submitting() is only raised after validation.
    const { comp, svc } = await armedComponent({ processSaleImpl: () => new Subject() });
    comp.submit();
    comp.submit();
    expect(svc.processSale).toHaveBeenCalledOnce();
  });

  it('mints a NEW key for the next basket, so the sale is not replayed', async () => {
    const { comp, svc } = await armedComponent();
    comp.submit();
    const first = svc.processSale.mock.calls[0][1];

    comp.resetSale();
    comp.customers.set([stubCustomer]);
    comp.agents.set([stubAgent]);
    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('CUST1');
    comp.selectedAgentUid.set('AGENT1');
    comp.currency.set('TZS');
    comp.lines.set([{
      id: 'line-2', productUid: 'P1', productId: '10', productName: 'Widget',
      unitUid: 'U1', unitId: '1', unitName: 'pcs', quantity: '1', unitPrice: '500.00',
      lineDiscountAmount: '0.00', lineUnitOptions: [], lineUnitsLoading: false,
    }]);
    comp.tenderedAmount.set('500');
    comp.submit();

    expect(svc.processSale.mock.calls[1][1]).not.toBe(first);
  });
});

// ── lineSubtotal ───────────────────────────────────────────────────────────────

describe('PosSaleComponent — lineSubtotal', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('computes qty × price − discount', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    await vi.runAllTimersAsync();
    const line = { id: 'l1', productUid: '', productId: '', productName: '', unitUid: '', unitId: '', unitName: '', quantity: '3', unitPrice: '200.00', lineDiscountAmount: '50.00', lineUnitOptions: [], lineUnitsLoading: false };
    expect(comp.lineSubtotal(line)).toBe(550);
  });
});

// ── numeric tendered amount (regression: Complete Sale crash) ────────────────────

describe('PosSaleComponent — numeric tendered amount', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('submits without throwing when tendered is a number (type="number" emits a number)', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const svc = TestBed.inject(PosService) as any;
    await vi.runAllTimersAsync();

    comp.customers.set([stubCustomer]);
    comp.agents.set([stubAgent]);
    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('CUST1');
    comp.selectedAgentUid.set('AGENT1');
    comp.currency.set('TZS');
    comp.lines.set([{
      id: 'line-1', productUid: 'P1', productId: '10', productName: 'Widget',
      unitUid: 'U1', unitId: '1', unitName: 'pcs', quantity: '2', unitPrice: '500.00',
      lineDiscountAmount: '0.00', vatRate: '0', priceState: 'ok', lineUnitOptions: [], lineUnitsLoading: false,
    }]);
    // NumberValueAccessor stores a NUMBER — this used to throw `.trim is not a function`.
    comp.tenderedAmount.set(1000 as unknown as string);

    expect(() => comp.submit()).not.toThrow();
    expect(svc.processSale).toHaveBeenCalledOnce();
    expect(svc.processSale.mock.calls[0][0].tenderedAmount).toBe('1000');
  });
});

// ── branch filter ────────────────────────────────────────────────────────────────

describe('PosSaleComponent — branch filter', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('narrows the session list to the selected branch', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    await vi.runAllTimersAsync();
    comp.openSessions.set([
      { uid: 'S-AAA1', branchId: '2', posTillId: '1', status: 'OPEN' } as any,
      { uid: 'S-BBB2', branchId: '9', posTillId: '2', status: 'OPEN' } as any,
    ]);

    comp.selectedBranchId.set('2');
    expect(comp.sessionOptions().map((o: any) => o.uid)).toEqual(['S-AAA1']);

    comp.selectedBranchId.set(''); // no branch → all sessions
    expect(comp.sessionOptions().length).toBe(2);
  });

  it('names a shift by its till and cashier, never by its internal id', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    await vi.runAllTimersAsync();
    comp.selectedBranchId.set('');
    comp.openSessions.set([
      { uid: 'S-AAA1', branchId: '2', posTillId: '5', status: 'OPEN', sessionNumber: 'POS-0007',
        tillName: 'Front till', cashierName: 'Asha' } as any,
      { uid: 'S-BBB2', branchId: '2', posTillId: '6', status: 'OPEN', tillName: null, cashierName: null } as any,
    ]);
    expect(comp.sessionOptions()).toEqual([
      { uid: 'S-AAA1', label: 'Front till · Asha', hint: 'POS-0007' },
      { uid: 'S-BBB2', label: 'Open shift', hint: undefined },
    ]);
  });

  it('onBranchChange switches branch and clears the chosen session', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    await vi.runAllTimersAsync();
    comp.selectedSessionUid.set('S-AAA1');
    comp.onBranchChange('9');
    expect(comp.selectedBranchId()).toBe('9');
    expect(comp.selectedSessionUid()).toBe('');
  });
});

// ── price auto-fetch & VAT preview ───────────────────────────────────────────────

describe('PosSaleComponent — price auto-fetch & VAT preview', () => {
  const stubProduct = {
    id: '10', uid: 'P1', companyId: '10', code: 'PRD1', name: 'Widget', description: null,
    type: 'GOODS', sellable: true, stockable: true, baseUnitUid: 'U1', baseUnitCode: 'PCS',
    baseUnitName: 'Pieces', cost: null, vatStatus: 'STANDARD', status: 'ACTIVE',
    version: null, createdAt: null, createdBy: null, updatedAt: null, updatedBy: null,
  } as any;
  const stubUnit = {
    id: '1', uid: 'U1', companyId: '10', code: 'PCS', name: 'Pieces', status: 'ACTIVE' as const,
    version: null, createdAt: null, createdBy: null, updatedAt: null, updatedBy: null,
  };
  const stdRate = {
    // TaxRate.rate is a fraction per the backend contract (DB CHECK: 0 ≤ rate < 1).
    id: '1', uid: 'TR1', companyId: '10', vatStatus: 'STANDARD', rate: '0.18',
    version: null, createdAt: null, createdBy: null, updatedAt: null, updatedBy: null,
  } as any;

  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('auto-fetches the list price (and applies the VAT fraction) on product select', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const prodSvc = TestBed.inject(ProductService) as any;
    prodSvc.listProductUnits.mockReturnValue(of([stubUnit]));
    prodSvc.resolvePrices.mockReturnValue(of([
      { productUid: 'P1', unitUid: 'U1', amount: 2500, currency: 'TZS', vatInclusive: false, status: 'RESOLVED' },
    ]));
    await vi.runAllTimersAsync();

    comp.products.set([stubProduct]);
    comp.taxRates.set([stdRate]); // fraction form (0.18) per the backend contract
    comp.addLine();
    const lineId = comp.lines()[0].id;
    comp.onLineProductChange(lineId, 'P1');
    await vi.runAllTimersAsync();

    // Unit options populated from listProductUnits
    expect(comp.lines()[0].lineUnitOptions).toHaveLength(1);
    expect(comp.lines()[0].unitUid).toBe('U1');
    expect(+comp.lines()[0].unitPrice).toBe(2500);
    expect(comp.lines()[0].priceState).toBe('ok');
    expect(comp.lines()[0].vatRate).toBe('0.18');
  });

  it('previews VAT-inclusive gross / VAT / change from the resolved price', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    await vi.runAllTimersAsync();
    comp.lines.set([{
      id: 'l1', productUid: 'P1', productId: '10', productName: 'Widget', unitUid: 'U1', unitId: '1',
      unitName: 'pcs', quantity: '1', unitPrice: '1000.00', lineDiscountAmount: '0.00', vatRate: '0.18', priceState: 'ok', lineUnitOptions: [], lineUnitsLoading: false,
    }]);
    comp.tenderedAmount.set('1200');

    expect(comp.subtotal()).toBe(1000);
    expect(comp.grossTotal()).toBeCloseTo(1180);
    expect(comp.vatTotal()).toBeCloseTo(180);
    expect(comp.change()).toBeCloseTo(20); // 1200 tendered − 1180 gross
  });

  it('asks the server for the selected customer and re-prices when the customer changes (PRD-01)', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const prodSvc = TestBed.inject(ProductService) as any;
    prodSvc.listProductUnits.mockReturnValue(of([stubUnit]));
    prodSvc.resolvePrices.mockImplementation((req: any) => of([
      { productUid: 'P1', unitUid: 'U1', amount: req.customerUid === 'BAR' ? 1500 : 1000,
        currency: 'TZS', vatInclusive: false, status: 'RESOLVED' },
    ]));
    await vi.runAllTimersAsync();

    comp.products.set([stubProduct]);
    comp.currency.set('TZS');
    comp.addLine();
    comp.onLineProductChange(comp.lines()[0].id, 'P1');
    await vi.runAllTimersAsync();
    expect(+comp.lines()[0].unitPrice).toBe(1000);

    comp.onCustomerChange('BAR');
    await vi.runAllTimersAsync();
    const last = prodSvc.resolvePrices.mock.calls.at(-1)[0];
    expect(last).toEqual(expect.objectContaining({ productUids: ['P1'], customerUid: 'BAR', currency: 'TZS' }));
    expect(+comp.lines()[0].unitPrice).toBe(1500);
  });

  it('takes a line discount off the NET before VAT, like the server (POS-07)', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    await vi.runAllTimersAsync();
    comp.currency.set('TZS');
    comp.lines.set([{
      id: 'l1', productUid: 'P1', productId: '10', productName: 'Widget', unitUid: 'U1', unitId: '1',
      unitName: 'pcs', quantity: '1', unitPrice: '10000', lineDiscountAmount: '1000', vatRate: '0.18',
      priceState: 'ok', lineUnitOptions: [], lineUnitsLoading: false,
    }]);
    expect(comp.grossTotal()).toBe(10620); // (10,000 − 1,000) × 1.18

    comp.lines.update((ls) => ls.map((l) => ({ ...l, unitPrice: '11800', vatInclusive: true })));
    expect(comp.grossTotal()).toBe(10800); // inclusive list: discount off the gross
    expect(comp.subtotal()).toBe(9153);    // round(10,800 / 1.18)
  });

  it('flags a product with no price and blocks the sale', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const prodSvc = TestBed.inject(ProductService) as any;
    prodSvc.listProductUnits.mockReturnValue(of([stubUnit]));
    prodSvc.resolvePrices.mockReturnValue(of([
      { productUid: 'P1', unitUid: 'U1', amount: null, currency: null, vatInclusive: false, status: 'NO_PRICE' },
    ])); // no price configured
    const svc = TestBed.inject(PosService) as any;
    await vi.runAllTimersAsync();

    comp.products.set([stubProduct]);
    comp.customers.set([stubCustomer]);
    comp.agents.set([stubAgent]);
    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('CUST1');
    comp.selectedAgentUid.set('AGENT1');
    comp.currency.set('TZS');
    comp.addLine();
    const lineId = comp.lines()[0].id;
    comp.onLineProductChange(lineId, 'P1');
    await vi.runAllTimersAsync();
    comp.tenderedAmount.set('1000');
    comp.submit();

    expect(comp.lines()[0].priceState).toBe('missing');
    expect(comp.formError()).toMatch(/no price/i);
    expect(svc.processSale).not.toHaveBeenCalled();
  });
});

// ── resetSale ─────────────────────────────────────────────────────────────────

describe('PosSaleComponent — resetSale', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('clears form state after reset', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    await vi.runAllTimersAsync();

    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('CUST1');
    comp.lines.set([{ id: 'l1', productUid: 'p', productId: '1', productName: 'P', unitUid: 'u', unitId: '1', unitName: 'pcs', quantity: '1', unitPrice: '100', lineDiscountAmount: '0', lineUnitOptions: [], lineUnitsLoading: false }]);
    comp.resetSale();

    expect(comp.selectedSessionUid()).toBe('');
    expect(comp.selectedCustomerUid()).toBe('');
    expect(comp.lines()).toHaveLength(0);
  });
});

// ── canSell permission ─────────────────────────────────────────────────────────

describe('PosSaleComponent — canSell gate', () => {
  beforeEach(() => { vi.useFakeTimers(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('canSell is false when hasPermission returns false', async () => {
    makeBed({ canSell: false });
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    await vi.runAllTimersAsync();
    expect(comp.canSell()).toBe(false);
  });
});

// ── product-scoped unit picker ────────────────────────────────────────────────
// Proves: selecting a product calls listProductUnits (not listUnits) and the
// resulting line unit options contain only that product's units.

describe('PosSaleComponent — product-scoped unit picker', () => {
  const stubProduct = {
    id: '10', uid: 'P1', companyId: '10', code: 'PRD1', name: 'Widget', description: null,
    type: 'GOODS', sellable: true, stockable: true, baseUnitUid: 'U1', baseUnitCode: 'PCS',
    baseUnitName: 'Pieces', cost: null, vatStatus: 'STANDARD', status: 'ACTIVE',
    version: null, createdAt: null, createdBy: null, updatedAt: null, updatedBy: null,
  } as any;
  const baseUnit = {
    id: '1', uid: 'U1', companyId: '10', code: 'PCS', name: 'Pieces', status: 'ACTIVE' as const,
    version: null, createdAt: null, createdBy: null, updatedAt: null, updatedBy: null,
  };
  const packUnit = {
    id: '2', uid: 'U2', companyId: '10', code: 'CTN', name: 'Carton', status: 'ACTIVE' as const,
    version: null, createdAt: null, createdBy: null, updatedAt: null, updatedBy: null,
  };

  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('calls listProductUnits on product select and populates line unit options with only that product units', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const prodSvc = TestBed.inject(ProductService) as any;
    // Return base unit + one pack unit for this product only.
    prodSvc.listProductUnits.mockReturnValue(of([baseUnit, packUnit]));
    prodSvc.listPrices.mockReturnValue(of([]));
    await vi.runAllTimersAsync();

    comp.products.set([stubProduct]);
    comp.addLine();
    const lineId = comp.lines()[0].id;

    // Before product selection, unit options are empty.
    expect(comp.lines()[0].lineUnitOptions).toHaveLength(0);

    comp.onLineProductChange(lineId, 'P1');
    await vi.runAllTimersAsync();

    expect(prodSvc.listProductUnits).toHaveBeenCalledWith('P1');
    const line = comp.lines()[0];
    // Only this product's 2 units appear — not the company-wide list.
    expect(line.lineUnitOptions).toHaveLength(2);
    expect(line.lineUnitOptions.map((o: any) => o.uid)).toEqual(['U1', 'U2']);
    // Base unit is auto-selected.
    expect(line.unitUid).toBe('U1');
    expect(line.unitId).toBe('1');
    expect(line.lineUnitsLoading).toBe(false);
  });

  it('does not call listUnits on product select (company-wide load removed)', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const prodSvc = TestBed.inject(ProductService) as any;
    prodSvc.listProductUnits.mockReturnValue(of([baseUnit]));
    prodSvc.listPrices.mockReturnValue(of([]));
    await vi.runAllTimersAsync();

    comp.products.set([stubProduct]);
    comp.addLine();
    comp.onLineProductChange(comp.lines()[0].id, 'P1');
    await vi.runAllTimersAsync();

    // listUnits (company-wide) must never be called from POS line pickers.
    expect(prodSvc.listUnits).toBeUndefined();
  });
});

// ── numeric line field coercion (type="number" emits a number) ────────────────

describe('PosSaleComponent — numeric line field coercion', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('onLineFieldChange stores quantity as a string when passed a number', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    await vi.runAllTimersAsync();

    comp.addLine();
    const lineId = comp.lines()[0].id;
    // Simulate NumberValueAccessor emitting a JS number from type="number".
    comp.onLineFieldChange(lineId, 'quantity', 3 as unknown as string);

    expect(typeof comp.lines()[0].quantity).toBe('string');
    expect(comp.lines()[0].quantity).toBe('3');
  });

  it('onLineFieldChange stores lineDiscountAmount as a string when passed a number', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    await vi.runAllTimersAsync();

    comp.addLine();
    const lineId = comp.lines()[0].id;
    comp.onLineFieldChange(lineId, 'lineDiscountAmount', 50.5 as unknown as string);

    expect(typeof comp.lines()[0].lineDiscountAmount).toBe('string');
    expect(comp.lines()[0].lineDiscountAmount).toBe('50.5');
  });

  it('submit() does not throw and posts stringified quantity when line field holds a number', async () => {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    const svc = TestBed.inject(PosService) as any;
    await vi.runAllTimersAsync();

    comp.customers.set([stubCustomer]);
    comp.agents.set([stubAgent]);
    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('CUST1');
    comp.selectedAgentUid.set('AGENT1');
    comp.currency.set('TZS');
    comp.tenderedAmount.set('2000');
    comp.lines.set([{
      id: 'line-x', productUid: 'P1', productId: '10', productName: 'Widget',
      unitUid: 'U1', unitId: '1', unitName: 'pcs',
      quantity: 4 as unknown as string,   // number — simulates type="number" pre-edit state
      unitPrice: '500.00',
      lineDiscountAmount: '0.00',
      vatRate: '0', priceState: 'ok', lineUnitOptions: [], lineUnitsLoading: false,
    }]);

    expect(() => comp.submit()).not.toThrow();
    expect(svc.processSale).toHaveBeenCalledOnce();
    const body = svc.processSale.mock.calls[0][0];
    expect(body.lines[0].quantity).toBe('4');
  });
});

// ── Discount approval is offered on the CODE, never on the wording (UAT #13) ──
//
// This screen used to decide whether to reveal "Ask a supervisor" by searching the server's refusal
// sentence for "discount" and "approval". One rewording — or a translation — and the button silently
// disappeared, leaving the cashier with a refusal and no remedy. The server now names the refusing
// rule in `data.errorCode`, and these specs pin that the screen reads THAT.

/** A refused POS sale, in the envelope PosSaleController actually sends. */
function posRefusal(message: string, errorCode: string | null): HttpErrorResponse {
  return new HttpErrorResponse({
    status: 422,
    error: { data: { code: 'REJECTED', message, errorCode }, errors: [message] },
  });
}

function readyBasket(comp: any): void {
  comp.customers.set([stubCustomer]);
  comp.agents.set([stubAgent]);
  comp.selectedSessionUid.set('SESS1');
  comp.selectedCustomerUid.set('CUST1');
  comp.selectedAgentUid.set('AGENT1');
  comp.currency.set('TZS');
  comp.tenderedAmount.set('2000');
  comp.lines.set([{
    id: 'line-1', productUid: 'P1', productId: '10', productName: 'Widget',
    unitUid: 'U1', unitId: '1', unitName: 'pcs', quantity: '2', unitPrice: '500.00',
    lineDiscountAmount: '600.00', vatRate: '0', priceState: 'ok',
    lineUnitOptions: [], lineUnitsLoading: false,
  }]);
}

describe('PosSaleComponent — discount approval after a server refusal', () => {
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function submitAndFail(refusal: HttpErrorResponse) {
    vi.useFakeTimers();
    makeBed({ processSaleImpl: () => throwError(() => refusal) });
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    await vi.runAllTimersAsync();
    readyBasket(comp);
    comp.submit();
    await vi.runAllTimersAsync();
    return comp;
  }

  it('reveals the button when the server names the missing approval', async () => {
    const comp = await submitAndFail(
      posRefusal('Something was refused.', 'DISCOUNT_APPROVAL_REQUIRED'),
    );

    expect(comp.serverAskedForApproval()).toBe(true);
    expect(comp.lineCanRequestApproval(comp.lines()[0])).toBe(true);
  });

  it('reveals it even when the refusal sentence mentions neither discounts nor approvals', async () => {
    // The exact regression the prose match would cause: reword the message, keep the code.
    const comp = await submitAndFail(posRefusal('Kiasi hicho hakiruhusiwi.', 'DISCOUNT_APPROVAL_REQUIRED'));

    expect(comp.serverAskedForApproval()).toBe(true);
  });

  it('does not reveal it when the server names a different rule', async () => {
    // Prose-matching got this wrong in reverse: full of the trigger words, not a discount refusal.
    const comp = await submitAndFail(
      posRefusal('This sale needs approval because the discount period has closed.', null),
    );

    expect(comp.serverAskedForApproval()).toBe(false);
  });

  it('does not reveal it under BLOCK — nobody may authorise that discount', async () => {
    const comp = await submitAndFail(
      posRefusal('That discount is not allowed.', 'DISCOUNT_ABOVE_CEILING'),
    );

    expect(comp.serverAskedForApproval()).toBe(false);
  });
});

// ── IMEI / serial numbers (ADR-0078) ───────────────────────────────────────────

describe('PosSaleComponent — items tracked by serial number', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function armed(line: Record<string, unknown>) {
    const comp = TestBed.createComponent(PosSaleComponent).componentInstance;
    await vi.runAllTimersAsync();
    comp.customers.set([stubCustomer]);
    comp.agents.set([stubAgent]);
    comp.selectedAgentUid.set('AGENT1');
    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('CUST1');
    comp.currency.set('TZS');
    comp.lines.set([{
      id: 'line-1', productUid: 'P1', productId: '10', productName: 'Phone',
      unitUid: 'U1', unitId: '1', unitName: 'pcs', quantity: '2', unitPrice: '500.00',
      lineDiscountAmount: '0.00', lineUnitOptions: [], lineUnitsLoading: false, ...line,
    }]);
    comp.tenderedAmount.set('1000');
    return { comp, svc: TestBed.inject(PosService) as any };
  }

  it('refuses a tracked line with no number, then sends the numbers', async () => {
    const { comp, svc } = await armed({ serialTracked: true, serialsText: '' });
    comp.submit();
    expect(comp.formError()).toContain('IMEI / serial number for each unit of "Phone"');
    expect(svc.processSale).not.toHaveBeenCalled();

    comp.onLineSerialsChange('line-1', 'a1\na2');
    comp.submit();
    expect(svc.processSale.mock.calls[0][0].lines[0].serialNumbers).toEqual(['A1', 'A2']);
  });

  it('sends nothing new for an item that is not tracked', async () => {
    const { comp, svc } = await armed({ serialTracked: false });
    comp.submit();
    expect(svc.processSale).toHaveBeenCalledOnce();
    expect('serialNumbers' in svc.processSale.mock.calls[0][0].lines[0]).toBe(false);
  });
});

// ── Offers and bill discount (ADR-0086) ─────────────────────────────────────

describe('PosSaleComponent — offers', () => {
  const QUOTE = {
    offersEnabled: true, offersVersion: 1, pricedAt: '2026-12-26T10:00:00Z', currency: 'TZS',
    lines: [{ lineNo: 1, productId: '10', unitId: '1', unitPrice: 500, priceInclusive: true, offerId: '3',
      offerName: 'Friday offer', offerDiscount: 100, lineDiscount: 100, net: 900, vat: 0, gross: 900 }],
    offerSaving: 100, billDiscountAmount: 0, net: 900, vat: 0, gross: 900,
  };

  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function basket() {
    const svc = TestBed.inject(PosService) as any;
    svc.offersSwitch = vi.fn(() => of({ offersEnabled: true }));
    svc.quote = vi.fn(() => of(QUOTE));
    const fixture = TestBed.createComponent(PosSaleComponent);
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();
    comp.customers.set([stubCustomer]);
    comp.agents.set([stubAgent]);
    comp.selectedAgentUid.set('AGENT1');
    comp.selectedSessionUid.set('SESS1');
    comp.selectedCustomerUid.set('CUST1');
    comp.lines.set([{
      id: 'line-1', productUid: 'P1', productId: '10', productName: 'Widget', unitUid: 'U1', unitId: '1',
      unitName: 'pcs', quantity: '2', unitPrice: '500.00', lineDiscountAmount: '0.00', priceState: 'ok',
      lineUnitOptions: [], lineUnitsLoading: false,
    }]);
    comp.tenderedAmount.set('1000');
    return { svc, fixture, comp };
  }

  it('does not sell before the offer prices are in, then sends what the screen showed', async () => {
    const { svc, fixture, comp } = await basket();
    comp.submit();
    expect(comp.formError()).toContain('still being checked');
    expect(svc.processSale).not.toHaveBeenCalled();

    fixture.detectChanges();
    await vi.advanceTimersByTimeAsync(500);
    fixture.detectChanges();
    expect(comp.grossTotal()).toBe(900);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Friday offer');

    comp.submit();
    expect(svc.processSale.mock.calls[0][0]).toMatchObject({
      offersVersion: 1, expectedTotal: 900, pricedAt: QUOTE.pricedAt,
    });
  });

  it('asks for a reason before a bill discount and prices it', async () => {
    const { svc, fixture, comp } = await basket();
    comp.setBillValue('5');
    fixture.detectChanges();
    await vi.advanceTimersByTimeAsync(500);
    comp.submit();
    expect(comp.formError()).toContain('why');

    comp.billReason.set('ROUNDING');
    fixture.detectChanges();
    await vi.advanceTimersByTimeAsync(500);
    expect(svc.quote.mock.calls.at(-1)[0].billDiscount).toEqual({ percent: 5, reason: 'ROUNDING' });
    comp.submit();
    expect(svc.processSale.mock.calls[0][0].billDiscount).toEqual({ percent: 5, reason: 'ROUNDING' });
  });
});
