import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { environment } from '../../../../environments/environment';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { MySubscription, SmsCredit } from '../platform/subscription.model';
import { MySubscriptionComponent } from './my-subscription.component';
import { NotInPlanComponent } from './not-in-plan.component';
import { UPGRADE_SENT_MESSAGE } from './upgrade-request';

const api = environment.apiBaseUrl;

const mine = (over: Partial<MySubscription> = {}): MySubscription => ({
  planCode: 'STANDARD',
  planName: 'Standard',
  stage: 'ACTIVE',
  billingCycle: 'MONTHLY',
  trialEndsOn: null,
  paidUntil: '2026-12-31',
  dueDate: '2026-12-31',
  readOnlyFrom: '2027-01-08',
  suspendedFrom: '2027-01-15',
  addOnRestaurant: false,
  addOnOrbixHq: false,
  addOnMobilePos: false,
  caps: [
    { resource: 'USERS', planLimit: 10, override: null, effectiveLimit: 10, inUse: 10 },
    { resource: 'PRODUCTS', planLimit: 2000, override: null, effectiveLimit: 2000, inUse: 120 },
    { resource: 'COMPANIES', planLimit: null, override: null, effectiveLimit: null, inUse: 1 },
  ],
  modules: [{ code: 'POS', name: 'Point of sale' }],
  lockedModules: [
    { code: 'MANUFACTURING', name: 'Manufacturing', availableOn: 'Premium plan', prefixes: ['MFG.'], codes: [], exceptions: [] },
  ],
  invoices: [
    {
      uid: 'I1', invoiceNo: 'SUB-000001', organisationUid: 'T1', organisationName: 'Acme', planCode: 'STANDARD',
      planName: 'Standard', billingCycle: 'MONTHLY', periodStart: '2027-01-01', periodEnd: '2027-01-31',
      issuedOn: '2026-12-20', dueOn: '2027-01-01', currencyCode: 'TZS', subtotal: 100000, vatRate: 18,
      vatAmount: 18000, total: 118000, status: 'OPEN', paidOn: null, voidReason: null,
      seller: { name: 'Orbix', tin: '1', vrn: '2' }, buyer: { name: 'Acme', tin: '3', vrn: null },
      lines: [{ lineNo: 1, itemCode: 'STANDARD', description: 'Standard plan', amount: 100000, quantity: null, unitPrice: null }],
      kind: 'SUBSCRIPTION', amountPaid: 0, balance: 118000, smsMessages: null,
    },
  ],
  payments: [
    { uid: 'P1', amount: 118000, currencyCode: 'TZS', paidOn: '2026-11-30', paidUntil: '2026-12-31', reference: 'MP-1', note: null, recordedAt: '2026-11-30T08:00:00Z', recordedBy: null, invoiceNo: null, cancelledAt: null, cancelReason: null },
  ],
  upgradeRequestOpen: false,
  billingEmail: null,
  paymentMethods: [],
  smsBundles: [],
  catalogue: { plans: [], addOns: [] },
  ...over,
});

describe('MySubscriptionComponent', () => {
  let fixture: ComponentFixture<MySubscriptionComponent>;
  let comp: MySubscriptionComponent;
  let http: HttpTestingController;

  function setup(s: MySubscription, credit: SmsCredit | null = { balance: 0, low: false, moves: [] }): void {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    TestBed.inject(SessionStore).clear();
    fixture = TestBed.createComponent(MySubscriptionComponent);
    comp = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(`${api}/my-subscription`).flush(s);
    const sms = http.expectOne(`${api}/my-subscription/sms-credit`);
    if (credit) sms.flush(credit);
    else sms.flush({ errors: ['x'] }, { status: 500, statusText: 'Err' });
    fixture.detectChanges();
  }

  afterEach(() => http.verify({ ignoreCancelled: true }));

  const el = (): HTMLElement => fixture.nativeElement;
  const q = (id: string): HTMLElement | null => el().querySelector(`[data-testid="${id}"]`);
  const upgradeButton = (): HTMLButtonElement | undefined =>
    Array.from(el().querySelectorAll('button[type="submit"]') as NodeListOf<HTMLButtonElement>).find((b) =>
      b.textContent!.includes('Request upgrade'),
    );

  it('shows the error state with Retry', () => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    fixture = TestBed.createComponent(MySubscriptionComponent);
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(`${api}/my-subscription`).flush({ errors: ['x'] }, { status: 500, statusText: 'Err' });
    http.expectOne(`${api}/my-subscription/sms-credit`).flush({ balance: 0, low: false, moves: [] });
    fixture.detectChanges();
    expect(el().textContent).toContain('Could not load your subscription');
  });

  it('shows plan, usage against limits (Products included), and modules in / not in the plan', () => {
    setup(mine());
    expect(q('my-current')!.textContent).toContain('Standard');
    const caps = q('my-caps')!.textContent!;
    expect(caps).toContain('Products');
    expect(caps).toContain('120 of 2000');
    expect(caps).toContain('1 (no limit)');
    expect(caps).toContain('At limit'); // users 10 of 10
    expect(q('my-modules')!.textContent).toContain('Point of sale');
    expect(q('my-locked')!.textContent).toContain('Manufacturing: available on Premium plan');
  });

  it('lists invoices and opens the detail', () => {
    setup(mine());
    expect(q('my-invoices')!.textContent).toContain('SUB-000001');
    comp.viewedInvoice.set(mine().invoices[0]);
    fixture.detectChanges();
    expect(q('invoice-detail')!.textContent).toContain('118,000.00');
  });

  it('shows how to pay an unpaid invoice, in its own currency only, and downloads the PDF', () => {
    const pay = { kind: 'BANK' as const, accountName: 'Orbix', bankBranch: null, swiftBic: null, instructions: null, sortOrder: 1, active: true };
    setup(mine({ paymentMethods: [
      { ...pay, uid: 'M1', providerName: 'CRDB Bank', accountNo: '0150', currencyCode: 'TZS' },
      { ...pay, uid: 'M2', providerName: 'NMB Bank', accountNo: '0999', currencyCode: 'USD' },
    ] }));
    comp.viewedInvoice.set(mine().invoices[0]);
    fixture.detectChanges();
    expect(q('how-to-pay')!.textContent).toContain('CRDB Bank: 0150');
    expect(q('how-to-pay')!.textContent).not.toContain('NMB');

    Object.assign(URL, { createObjectURL: vi.fn(() => 'blob:x'), revokeObjectURL: vi.fn() });
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    Array.from(el().querySelectorAll('button')).find((b) => b.textContent!.includes('Download PDF'))!.click();
    http.expectOne(`${api}/my-subscription/invoices/uid/I1/pdf`).flush(new Blob(['%PDF']));
    expect(click).toHaveBeenCalled();
    click.mockRestore();

    comp.viewedInvoice.set({ ...mine().invoices[0], status: 'PAID' });
    fixture.detectChanges();
    expect(q('how-to-pay')).toBeNull();
  });

  it('saves the billing email, and refuses two addresses', async () => {
    setup(mine({ billingEmail: 'old@acme.example' }));
    await fixture.whenStable();
    const box = el().querySelector('#billingEmail') as HTMLInputElement;
    expect(box.value).toBe('old@acme.example');
    const save = (v: string): void => {
      box.type = 'text'; // jsdom trims type=email itself; the trimming under test is ours
      box.value = v;
      box.dispatchEvent(new Event('input'));
      Array.from(el().querySelectorAll('button')).find((b) => b.textContent!.includes('Save email'))!.click();
      fixture.detectChanges();
    };
    save('a@b.example, c@d.example');
    expect(el().textContent).toContain('Enter one email address');
    save(' accounts@acme.example ');
    const put = http.expectOne(`${api}/my-subscription/billing-email`);
    expect(put.request.body).toEqual({ billingEmail: 'accounts@acme.example' });
    put.flush(null, { status: 204, statusText: 'No Content' });
    fixture.detectChanges();
    expect(el().textContent).toContain('Billing email saved.');
  });

  it('shows payments', () => {
    setup(mine());
    expect(q('my-payments')!.textContent).toContain('MP-1');
  });

  it('Request upgrade posts the chosen module and note', () => {
    setup(mine());
    comp.moduleCode.set('MANUFACTURING');
    comp.note.set(' we need it ');
    upgradeButton()!.click();
    const post = http.expectOne(`${api}/my-subscription/upgrade-requests`);
    expect(post.request.body).toEqual({ moduleCode: 'MANUFACTURING', note: 'we need it' });
    post.flush(null, { status: 204, statusText: 'No Content' });
    fixture.detectChanges();
    expect(q('upgrade-sent')!.textContent).toContain(UPGRADE_SENT_MESSAGE);
    expect(upgradeButton()).toBeUndefined();
  });

  it('with no module or note, posts an empty body', () => {
    setup(mine());
    comp.requestUpgrade();
    expect(http.expectOne(`${api}/my-subscription/upgrade-requests`).request.body).toEqual({});
  });

  it('when a request is already open: no button, only the sent text', () => {
    setup(mine({ upgradeRequestOpen: true }));
    expect(upgradeButton()).toBeUndefined();
    expect(q('upgrade-sent')!.textContent).toContain('Your request has been sent; your provider will contact you.');
    comp.requestUpgrade();
    http.expectNone(`${api}/my-subscription/upgrade-requests`);
  });

  it('a 409 shows the server message and switches to the sent state', () => {
    setup(mine());
    comp.requestUpgrade();
    http.expectOne(`${api}/my-subscription/upgrade-requests`).flush(
      { errors: ['A request is already open.'] },
      { status: 409, statusText: 'Conflict' },
    );
    expect(comp.requestError()).toBe('A request is already open.');
    expect(comp.requestOpen()).toBe(true);
  });

  it('with no plan: says unrestricted, no usage, no upgrade form', () => {
    setup(mine({ planCode: null, planName: null, stage: 'UNRESTRICTED', caps: [], modules: [], lockedModules: [] }));
    expect(q('my-unrestricted')).not.toBeNull();
    expect(q('my-caps')).toBeNull();
    expect(upgradeButton()).toBeUndefined();
  });

  it('without a plan it still shows one-off invoices and their payments, with nothing to change', async () => {
    const base = mine();
    const oneOff = {
      ...base.invoices[0], uid: 'O1', invoiceNo: 'SUB-000007', planCode: null, planName: null, billingCycle: null,
      periodStart: null, periodEnd: null, kind: 'ONE_OFF' as const, amountPaid: 18000, balance: 100000,
    };
    const paid = { ...base.payments[0], paidUntil: null, invoiceNo: 'SUB-000007' };
    setup(mine({
      planCode: null, planName: null, stage: 'UNRESTRICTED', caps: [], modules: [], lockedModules: [],
      invoices: [oneOff],
      payments: [{ ...paid, amount: 18000 }, { ...paid, uid: 'P2', cancelledAt: '2026-12-02T08:00:00Z' }],
    }));
    expect(q('my-invoices')!.textContent).toContain('One-off');
    expect(q('my-invoices')!.textContent).toContain('100,000.00');
    expect(q('my-payments')!.textContent).toContain('Cancelled');
    comp.viewedInvoice.set(oneOff);
    fixture.detectChanges();
    expect(q('inv-balance')!.textContent).toContain('100,000.00');
    const labels = Array.from(el().querySelectorAll('button')).map((b) => b.textContent!.trim());
    expect(labels).not.toContain('Void');
    expect(labels).not.toContain('Cancel');
    await assertA11y(fixture);
  }, 20_000);

  const bundle = { uid: 'B1', name: 'Small bundle', messages: 1000, price: 30000, currencyCode: 'TZS', active: true };

  it('SMS: hidden with nothing on sale and no balance, shown for a balance alone', () => {
    setup(mine());
    expect(q('my-sms')).toBeNull();
    comp.smsCredit.set({ balance: -5, low: true, moves: [] });
    fixture.detectChanges();
    expect(q('my-sms')!.textContent).toContain('None left');
    expect(q('my-sms-bundles')).toBeNull();
  });

  it('SMS: shows the balance, what is on sale and how to buy, also without a plan', async () => {
    const sms = { ...mine().invoices[0], uid: 'S1', planName: null, periodStart: null, periodEnd: null, kind: 'SMS' as const, smsMessages: 1000 };
    setup(mine({ planCode: null, planName: null, smsBundles: [bundle], invoices: [sms] }), { balance: 1150, low: true, moves: [] });
    expect(q('my-sms')!.textContent).toContain('1,150');
    expect(q('my-sms')!.textContent).toContain('Low');
    expect(q('my-sms')!.textContent).toContain('Contact your provider to buy');
    expect(q('my-sms-bundles')!.textContent).toContain('30,000.00 TZS');
    expect(q('my-invoices')!.textContent).toContain('SMS, 1,000 messages');
    await assertA11y(fixture);
  }, 20_000);

  it('SMS: a balance that cannot be read does not hide the page, and can be retried', () => {
    setup(mine({ smsBundles: [bundle] }), null);
    expect(q('my-current')).not.toBeNull();
    expect(q('my-sms')!.textContent).toContain('Could not load your messages');
    comp.loadSms();
    http.expectOne(`${api}/my-subscription/sms-credit`).flush({ balance: 7, low: false, moves: [] });
    fixture.detectChanges();
    expect(q('my-sms-balance')!.textContent).toBe('7');
  });

  it('has no axe violations', async () => {
    setup(mine());
    comp.viewedInvoice.set(mine().invoices[0]);
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});

describe('NotInPlanComponent', () => {
  const locked = {
    code: 'MANUFACTURING', name: 'Manufacturing', availableOn: 'Premium plan', prefixes: ['MFG.'], codes: [], exceptions: [],
  };
  let fixture: ComponentFixture<NotInPlanComponent>;
  let http: HttpTestingController;

  function setup(perms: string[]): void {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const session = TestBed.inject(SessionStore);
    session.clear();
    session.setPermissions(perms);
    session.setSubscription({
      planCode: 'STANDARD', planName: 'Standard', stage: 'ACTIVE', dueDate: null, readOnlyFrom: null,
      suspendedFrom: null, addOnRestaurant: false, addOnOrbixHq: false, addOnMobilePos: false,
      lockedModules: [locked], openInvoiceNo: null, openInvoiceTotal: null, openInvoiceCurrency: null,
    });
    fixture = TestBed.createComponent(NotInPlanComponent);
    fixture.componentRef.setInput('module', 'MANUFACTURING');
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  }

  afterEach(() => {
    http.verify({ ignoreCancelled: true });
    TestBed.inject(SessionStore).clear();
  });

  const text = (): string => fixture.nativeElement.textContent as string;

  it('names the module, the plan and where it is available', () => {
    setup(['STOCK.VIEW']);
    expect(text()).toContain('Manufacturing is not part of your Standard plan. It is available on Premium plan.');
  });

  it('non-admins are told to ask their administrator, with no button', () => {
    setup(['STOCK.VIEW']);
    expect(text()).toContain('Ask your administrator to request it.');
    expect(fixture.nativeElement.querySelector('button')).toBeNull();
  });

  it('administrators can request the upgrade for that module', () => {
    setup(['COMPANY.MANAGE']);
    (fixture.nativeElement.querySelector('button') as HTMLButtonElement).click();
    const post = http.expectOne(`${api}/my-subscription/upgrade-requests`);
    expect(post.request.body).toEqual({ moduleCode: 'MANUFACTURING' });
    post.flush(null, { status: 204, statusText: 'No Content' });
    fixture.detectChanges();
    expect(text()).toContain(UPGRADE_SENT_MESSAGE);
  });

  it('has no axe violations', async () => {
    setup(['COMPANY.MANAGE']);
    await assertA11y(fixture);
  }, 20_000);
});
