import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { environment } from '../../../../environments/environment';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SubscriptionInvoice, TenantSubscription } from './subscription.model';
import { TenantSubscriptionComponent } from './tenant-subscription.component';

const api = environment.apiBaseUrl;
const subUrl = `${api}/organisations/uid/T1/subscription`;

const invoice = (over: Partial<SubscriptionInvoice> = {}): SubscriptionInvoice => ({
  uid: 'I1',
  invoiceNo: 'SUB-000001',
  organisationUid: 'T1',
  organisationName: 'Acme Traders',
  planCode: 'BASIC',
  planName: 'Basic',
  billingCycle: 'MONTHLY',
  periodStart: '2026-12-01',
  periodEnd: '2026-12-31',
  issuedOn: '2026-11-25',
  dueOn: '2026-12-01',
  currencyCode: 'TZS',
  subtotal: 70000,
  vatRate: 18,
  vatAmount: 12600,
  total: 82600,
  status: 'OPEN',
  paidOn: null,
  voidReason: null,
  seller: { name: 'Orbix Systems', tin: '111-222-333', vrn: '40-000111-X' },
  buyer: { name: 'Acme Traders', tin: '444-555-666', vrn: null },
  lines: [{ lineNo: 1, itemCode: 'BASIC', description: 'Basic plan, 1 Dec to 31 Dec 2026', amount: 70000, quantity: null, unitPrice: null }],
  kind: 'SUBSCRIPTION', amountPaid: 0, balance: 82600, smsMessages: null,
  ...over,
});

const sub = (over: Partial<TenantSubscription> = {}): TenantSubscription => ({
  organisationUid: 'T1',
  organisationName: 'Acme Traders',
  assigned: true,
  planCode: 'BASIC',
  planName: 'Basic',
  addOnRestaurant: false,
  addOnOrbixHq: false,
  addOnMobilePos: false,
  billingCycle: 'MONTHLY',
  trialEndsOn: null,
  paidUntil: '2026-11-30',
  graceDays: 7,
  readOnlyDays: 7,
  notes: null,
  stage: 'ACTIVE',
  dueDate: '2026-11-30',
  readOnlyFrom: '2026-12-08',
  suspendedFrom: '2026-12-15',
  caps: [{ resource: 'PRODUCTS', planLimit: 500, override: 800, effectiveLimit: 800, inUse: 120 }],
  modules: [],
  payments: [],
  contractAmount: null,
  contractCurrency: null,
  billingEmail: null,
  paymentMethods: [],
  invoices: [invoice()],
  ...over,
});

describe('TenantSubscriptionComponent: invoices, contract price, earlier paid-until', () => {
  let fixture: ComponentFixture<TenantSubscriptionComponent>;
  let comp: TenantSubscriptionComponent;
  let http: HttpTestingController;

  function setup(s: TenantSubscription, perms = ['ORG.CREATE', 'ORG.SUSPEND']): void {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const session = TestBed.inject(SessionStore);
    session.clear();
    session.setPermissions(perms);
    fixture = TestBed.createComponent(TenantSubscriptionComponent);
    fixture.componentRef.setInput('uid', 'T1');
    comp = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(subUrl).flush(s);
    http.expectOne(`${api}/subscription-plans`).flush({ plans: [], addOns: [] });
    fixture.detectChanges();
  }

  afterEach(() => {
    http.match((r) => r.method === 'GET' && (r.url.endsWith('/subscription/emails') || r.url.endsWith('/credit'))); // the email list
    http.verify({ ignoreCancelled: true });
    TestBed.inject(SessionStore).clear();
  });

  const text = (): string => fixture.nativeElement.textContent as string;
  const button = (label: string): HTMLButtonElement =>
    Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>).find((b) =>
      b.textContent!.includes(label),
    )!;

  it('lists invoices and shows the Products cap label', () => {
    setup(sub());
    expect(fixture.nativeElement.querySelector('[data-testid="invoices"]').textContent).toContain('SUB-000001');
    expect(text()).toContain('Products');
  });

  it('sends an invoice again and shows how each email ended', async () => {
    setup(sub());
    http.expectOne(`${subUrl}/emails`).flush([
      { uid: 'E2', kind: 'INVOICE', invoiceNo: 'SUB-000001', sentTo: 'boss@acme.example', status: 'UNKNOWN', problem: 'No answer.', createdAt: '2026-12-29T08:00:00Z', requestedBy: 'root' },
      { uid: 'E1', kind: 'INVOICE', invoiceNo: 'SUB-000001', sentTo: '', status: 'FAILED', problem: 'No billing email is set.', createdAt: '2026-12-28T08:00:00Z', requestedBy: null },
    ]);
    fixture.detectChanges();
    const table = fixture.nativeElement.querySelector('[data-testid="emails"]').textContent as string;
    for (const s of ['Unclear', 'Not sent', 'Nobody', 'Automatic', 'boss@acme.example']) expect(table).toContain(s);

    button('Send again').click();
    http.expectOne(`${api}/subscription-invoices/uid/I1/emails`).flush(null, { status: 202, statusText: 'Accepted' });
    fixture.detectChanges();
    expect(text()).toContain('Invoice SUB-000001 is being sent.');
    await assertA11y(fixture);
  }, 20_000);

  it('without ORG.SUSPEND nothing can be sent or changed', () => {
    setup(sub(), ['ORG.CREATE']);
    expect(button('Send again')).toBeUndefined();
    expect(button('Save email')).toBeUndefined();
  });

  it('save request carries the products override and the contract price', () => {
    setup(sub());
    comp.contractAmount.set(100000);
    comp.contractCurrency.set('tzs');
    const req = comp.buildSaveRequest();
    expect(req.maxProductsOverride).toBe(800);
    expect(req.contractAmount).toBe(100000);
    expect(req.contractCurrency).toBe('TZS');
    comp.contractAmount.set(null);
    comp.contractCurrency.set('');
    expect(comp.buildSaveRequest().contractCurrency).toBeNull();
  });

  it('contract amount and currency must be given together', () => {
    setup(sub());
    comp.contractAmount.set(5000);
    comp.contractCurrency.set('');
    expect(comp.planErrors().join(' ')).toContain('both the contract amount and its currency');
    comp.contractCurrency.set('TZS');
    expect(comp.planErrors()).toEqual([]);
  });

  it('hides the period-end input unless the cycle is CUSTOM; issues with no body otherwise', () => {
    setup(sub());
    expect(fixture.nativeElement.querySelector('#issuePeriodEnd')).toBeNull();
    button('Issue invoice now').click();
    const post = http.expectOne(`${subUrl}/invoices`);
    expect(post.request.body).toEqual({});
    post.flush(invoice({ uid: 'I2', invoiceNo: 'SUB-000002' }));
    http.expectOne(subUrl).flush(sub());
  });

  it('CUSTOM cycle: needs a period end, then sends it', () => {
    setup(sub({ billingCycle: 'CUSTOM' }));
    expect(fixture.nativeElement.querySelector('#issuePeriodEnd')).not.toBeNull();
    comp.issueInvoice();
    http.expectNone(`${subUrl}/invoices`);
    expect(comp.invoiceError()).toContain('period end');
    comp.issuePeriodEnd.set('2027-01-31');
    comp.issueInvoice();
    const post = http.expectOne(`${subUrl}/invoices`);
    expect(post.request.body).toEqual({ periodEnd: '2027-01-31' });
    post.flush(invoice());
    http.expectOne(subUrl).flush(sub());
  });

  it('shows a server refusal to issue as given', () => {
    setup(sub());
    comp.issueInvoice();
    http.expectOne(`${subUrl}/invoices`).flush({ errors: ['An invoice is already open.'] }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="invoice-error"]').textContent).toContain(
      'An invoice is already open.',
    );
  });

  it('view shows seller and buyer TIN/VRN, lines, subtotal, VAT and total', () => {
    setup(sub());
    comp.viewInvoice(sub().invoices[0]);
    fixture.detectChanges();
    const d = fixture.nativeElement.querySelector('[data-testid="invoice-detail"]') as HTMLElement;
    expect(d.querySelector('[data-testid="seller"]')!.textContent).toContain('111-222-333');
    expect(d.querySelector('[data-testid="seller"]')!.textContent).toContain('40-000111-X');
    expect(d.querySelector('[data-testid="buyer"]')!.textContent).toContain('444-555-666');
    expect(d.textContent).toContain('Basic plan, 1 Dec to 31 Dec 2026');
    expect(d.querySelector('[data-testid="inv-subtotal"]')!.textContent).toContain('70,000.00');
    expect(d.querySelector('[data-testid="inv-vat"]')!.textContent).toContain('12,600.00');
    expect(d.querySelector('[data-testid="inv-total"]')!.textContent).toContain('82,600.00 TZS');
  });

  it('void needs a reason, then posts it', () => {
    setup(sub());
    comp.startVoid(sub().invoices[0]);
    comp.confirmVoid();
    http.expectNone(`${api}/subscription-invoices/uid/I1/void`);
    comp.voidReason.set('  Wrong plan  ');
    comp.confirmVoid();
    const post = http.expectOne(`${api}/subscription-invoices/uid/I1/void`);
    expect(post.request.body).toEqual({ reason: 'Wrong plan' });
    post.flush(invoice({ status: 'VOID' }));
    http.expectOne(subUrl).flush(sub({ invoices: [] }));
    expect(comp.voidTarget()).toBeNull();
  });

  it('record payment against an invoice pre-fills amount and currency and sends invoiceUid', () => {
    setup(sub());
    comp.payAgainstInvoice(sub().invoices[0]);
    fixture.detectChanges();
    expect(comp.payAmount()).toBe(82600);
    expect(comp.payCurrency()).toBe('TZS');
    expect(fixture.nativeElement.querySelector('#payPaidUntil')).toBeNull();
    comp.recordPayment();
    const post = http.expectOne(`${subUrl}/payments`);
    expect(post.request.body).toMatchObject({ amount: 82600, currencyCode: 'TZS', invoiceUid: 'I1', paidUntil: null });
    expect(post.request.body.allowEarlierPaidUntil).toBeUndefined();
    post.flush(sub({ invoices: [invoice({ status: 'PAID' })] }));
    expect(comp.payInvoice()).toBeNull();
  });

  it('paid-until moving earlier asks for confirmation, then resends with allowEarlierPaidUntil', () => {
    setup(sub());
    comp.payAmount.set(1000);
    comp.payPaidUntil.set('2026-10-31');
    comp.recordPayment();
    http.expectNone(`${subUrl}/payments`);
    expect(comp.earlierPending()).toBe(true);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-testid="earlier-confirm"]')).not.toBeNull();
    comp.confirmEarlierPayment();
    const post = http.expectOne(`${subUrl}/payments`);
    expect(post.request.body).toMatchObject({ paidUntil: '2026-10-31', allowEarlierPaidUntil: true });
    post.flush(sub());
  });

  it('a later paid-until needs no confirmation', () => {
    setup(sub());
    comp.payAmount.set(1000);
    comp.payPaidUntil.set('2026-12-31');
    comp.recordPayment();
    const post = http.expectOne(`${subUrl}/payments`);
    expect(post.request.body.allowEarlierPaidUntil).toBeUndefined();
    post.flush(sub());
  });

  it('cannot record a payment dated in the future', () => {
    setup(sub());
    comp.payAmount.set(1000);
    comp.payPaidOn.set('2999-01-01');
    comp.recordPayment();
    http.expectNone(`${subUrl}/payments`);
    expect(comp.payErrors().join(' ')).toContain('cannot be in the future');
  });

  it('read-only operators get no issue, void or pay buttons', () => {
    setup(sub(), ['ORG.CREATE']);
    expect(text()).not.toContain('Issue invoice now');
    expect(fixture.nativeElement.querySelector('[data-testid="pay-invoice"]')).toBeNull();
  });

  it('has no axe violations (invoices, void form and invoice detail open)', async () => {
    setup(sub());
    comp.startVoid(sub().invoices[0]);
    comp.viewInvoice(sub().invoices[0]);
    comp.payAgainstInvoice(sub().invoices[0]);
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
