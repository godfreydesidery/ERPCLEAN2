import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { environment } from '../../../../environments/environment';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SmsCreditComponent } from './sms-credit.component';
import { SmsInvoiceFormComponent } from './sms-invoice-form.component';
import { SmsBundle, SmsCredit, SubscriptionInvoice, SubscriptionPayment, TenantSubscription } from './subscription.model';
import { TenantSubscriptionComponent } from './tenant-subscription.component';

const api = environment.apiBaseUrl;
const subUrl = `${api}/organisations/uid/T1/subscription`;
const creditUrl = `${api}/platform/notification-sending/SMS/tenants/uid/T1/credit`;
const bundlesUrl = `${api}/subscription-sms-bundles`;

const small: SmsBundle = { uid: 'B1', name: 'Small bundle', messages: 1000, price: 30000, currencyCode: 'TZS', active: true };

const invoice = (over: Partial<SubscriptionInvoice> = {}): SubscriptionInvoice => ({
  uid: 'S1', invoiceNo: 'SUB-000009', organisationUid: 'T1', organisationName: 'Acme Traders',
  planCode: null, planName: null, billingCycle: null, periodStart: null, periodEnd: null,
  issuedOn: '2026-12-01', dueOn: '2026-12-20', currencyCode: 'TZS', subtotal: 30000, vatRate: 18,
  vatAmount: 5400, total: 35400, status: 'OPEN', paidOn: null, voidReason: null,
  seller: { name: 'Orbix Systems', tin: '1', vrn: '2' }, buyer: { name: 'Acme Traders', tin: '3', vrn: null },
  lines: [{ lineNo: 1, itemCode: 'SMS', description: 'Small bundle (1,000 messages)', amount: 30000, quantity: 1, unitPrice: 30000 }],
  kind: 'SMS', amountPaid: 0, balance: 35400, smsMessages: 1000,
  ...over,
});
const paid = invoice({ status: 'PAID', amountPaid: 35400, balance: 0, paidOn: '2026-12-10' });

const payment: SubscriptionPayment = {
  uid: 'P1', amount: 35400, currencyCode: 'TZS', paidOn: '2026-12-10', paidUntil: null, reference: 'MP-9',
  note: null, recordedAt: '2026-12-10T08:00:00Z', recordedBy: 'root', invoiceNo: 'SUB-000009',
  cancelledAt: null, cancelReason: null,
};

const none: SmsCredit = { balance: 0, low: false, moves: [] };
const credit: SmsCredit = {
  balance: 150, low: true, moves: [
    { uid: 'M2', kind: 'ADJUSTMENT', messages: -50, reason: 'Typed twice', createdAt: '2026-12-11T08:00:00Z', createdBy: 'root' },
    { uid: 'M1', kind: 'PURCHASE', messages: 1000, reason: null, createdAt: '2026-12-10T08:00:00Z', createdBy: null },
  ],
};

/** No plan assigned: SMS is sold all the same. */
const sub = (over: Partial<TenantSubscription> = {}): TenantSubscription => ({
  organisationUid: 'T1', organisationName: 'Acme Traders', assigned: false, planCode: null, planName: null,
  addOnRestaurant: false, addOnOrbixHq: false, addOnMobilePos: false, billingCycle: null, trialEndsOn: null,
  paidUntil: null, graceDays: 7, readOnlyDays: 7, notes: null, stage: 'UNRESTRICTED', dueDate: null,
  readOnlyFrom: null, suspendedFrom: null, caps: [], modules: [], payments: [], contractAmount: null,
  contractCurrency: null, billingEmail: null, paymentMethods: [], invoices: [],
  ...over,
});

describe('TenantSubscriptionComponent: prepaid SMS', () => {
  let fixture: ComponentFixture<TenantSubscriptionComponent>;
  let comp: TenantSubscriptionComponent;
  let http: HttpTestingController;

  function setup(s: TenantSubscription, c: SmsCredit = none, perms = ['ORG.CREATE', 'ORG.SUSPEND']): void {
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
    http.expectOne(creditUrl).flush(c);
    fixture.detectChanges();
  }

  afterEach(() => {
    http.match((r) => r.method === 'GET' && r.url.endsWith('/subscription/emails'));
    http.verify({ ignoreCancelled: true });
    TestBed.inject(SessionStore).clear();
  });

  const q = (id: string): HTMLElement | null => fixture.nativeElement.querySelector(`[data-testid="${id}"]`);
  const button = (label: string): HTMLButtonElement | undefined =>
    Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>).find((b) =>
      (b.getAttribute('aria-label') ?? b.textContent!).trim().startsWith(label),
    );
  function openForm(bundles: SmsBundle[]): SmsInvoiceFormComponent {
    button('New SMS invoice')!.click();
    fixture.detectChanges();
    http.expectOne(bundlesUrl).flush(bundles);
    fixture.detectChanges();
    return fixture.debugElement.query(By.directive(SmsInvoiceFormComponent)).componentInstance;
  }
  const card = (): SmsCreditComponent => fixture.debugElement.query(By.directive(SmsCreditComponent)).componentInstance;

  it('issues an SMS invoice for a bundle on sale, without a plan', async () => {
    setup(sub());
    const form = openForm([small, { ...small, uid: 'B2', name: 'Old bundle', active: false }]);
    expect(fixture.nativeElement.querySelector('#siBundle').textContent).not.toContain('Old bundle');
    form.save();
    fixture.detectChanges();
    expect(form.errors()).toEqual(['Choose a bundle.', 'Enter the due date.']);
    await assertA11y(fixture);

    form.bundleUid.set('B1');
    form.dueOn.set('2999-01-31');
    fixture.detectChanges();
    expect(q('sms-chosen')!.textContent).toContain('1,000 messages');
    expect(q('sms-chosen')!.textContent).toContain('30,000.00 TZS');
    form.save();
    const post = http.expectOne(`${subUrl}/sms-invoices`);
    expect(post.request.body).toEqual({ bundleUid: 'B1', dueOn: '2999-01-31' });
    post.flush(invoice(), { status: 201, statusText: 'Created' });
    http.expectOne(subUrl).flush(sub({ invoices: [invoice()] }));
    fixture.detectChanges();
    http.expectOne(creditUrl).flush(none);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('app-sms-invoice-form')).toBeNull();
    expect(q('invoices')!.textContent).toContain('SMS, 1,000 messages');
  }, 20_000);

  it('keeps the pop-up open and shows what the server refused', () => {
    setup(sub());
    const form = openForm([small]);
    form.bundleUid.set('B1');
    form.dueOn.set('2999-01-31');
    form.save();
    http.expectOne(`${subUrl}/sms-invoices`).flush({ errors: ['Not now.'] }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('app-sms-invoice-form').textContent).toContain('Not now.');
  });

  it('with nothing on sale, points to the bundles', () => {
    setup(sub());
    openForm([{ ...small, active: false }]);
    expect(q('no-active-bundles')!.querySelector('a')!.getAttribute('href')).toBe('/admin/platform/sms-bundles');
  });

  it('is paid in full only, then reads the balance again', () => {
    setup(sub({ invoices: [invoice()] }));
    expect(q('no-sms-moves')).not.toBeNull();
    q('pay-invoice')!.click();
    fixture.detectChanges();
    expect(comp.payAmount()).toBe(35400);
    expect(q('pay-invoice-note')!.textContent).toContain('must be paid in full');
    for (const wrong of [0, 35000, 36000]) {
      comp.payAmount.set(wrong);
      expect(comp.payErrors().join(' ')).toContain('must be paid in full');
    }
    comp.recordPayment();
    http.expectNone(`${subUrl}/payments`);
    comp.payAmount.set(35400);
    comp.recordPayment();
    const post = http.expectOne(`${subUrl}/payments`);
    expect(post.request.body).toMatchObject({ amount: 35400, invoiceUid: 'S1', paidUntil: null });
    post.flush(sub({ invoices: [paid], payments: [payment] }));
    fixture.detectChanges();
    http.expectOne(creditUrl).flush(none);
    fixture.detectChanges();

    button('Refresh SMS messages')!.click();
    http.expectOne(creditUrl).flush(credit);
    fixture.detectChanges();
    expect(q('sms-balance')!.textContent).toContain('150');
    expect(q('sms-balance')!.textContent).toContain('Low');
    for (const s of ['Bought', '+1,000', 'Correction', '-50', 'Typed twice']) expect(q('sms-moves')!.textContent).toContain(s);
  });

  it('cancelling its payment says the messages are taken back', () => {
    setup(sub({ invoices: [paid], payments: [payment] }), credit);
    button('Cancel the payment')!.click();
    fixture.detectChanges();
    expect(q('cancel-sms-note')!.textContent).toContain('1,000 messages');
    comp.cancelPayReason.set('Bounced');
    comp.confirmCancelPayment();
    http.expectOne(`${subUrl}/payments/uid/P1/cancel`).flush(sub({ invoices: [invoice()] }));
    fixture.detectChanges();
    http.expectOne(creditUrl).flush({ ...credit, balance: -850 });
    fixture.detectChanges();
    expect(q('sms-balance')!.textContent).toContain('-850');
    expect(q('sms-balance')!.textContent).toContain('None left');
  });

  it('corrects the balance with a reason, and shows what the server refused', async () => {
    setup(sub(), credit);
    button('Correct balance')!.click();
    fixture.detectChanges();
    const c = card();
    c.messages.set(0);
    c.save();
    fixture.detectChanges();
    expect(c.errors()).toHaveLength(2);
    await assertA11y(fixture);
    c.messages.set(-500);
    c.reason.set(' Wrong tenant ');
    c.save();
    const post = http.expectOne(`${creditUrl}/adjustments`);
    expect(post.request.body).toEqual({ messages: -500, reason: 'Wrong tenant' });
    post.flush({ errors: ['The balance is too small.'] }, { status: 409, statusText: 'Conflict' });
    expect(c.saveError()).toBe('The balance is too small.');
    c.messages.set(-100);
    c.save();
    http.expectOne(`${creditUrl}/adjustments`).flush({ ...credit, balance: 50 });
    fixture.detectChanges();
    expect(c.editing()).toBe(false);
    expect(q('sms-balance')!.textContent).toContain('50');
  }, 20_000);

  it('without ORG.SUSPEND the balance shows but nothing can be sold or corrected', () => {
    setup(sub(), credit, ['ORG.CREATE']);
    expect(q('sms-balance')!.textContent).toContain('150');
    expect(button('New SMS invoice')).toBeUndefined();
    expect(button('Correct balance')).toBeUndefined();
  });
});
