import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { environment } from '../../../../environments/environment';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { OneOffInvoiceFormComponent } from './one-off-invoice-form.component';
import { SubscriptionInvoice, SubscriptionPayment, TenantSubscription } from './subscription.model';
import { TenantSubscriptionComponent } from './tenant-subscription.component';

const api = environment.apiBaseUrl;
const subUrl = `${api}/organisations/uid/T1/subscription`;

const invoice = (over: Partial<SubscriptionInvoice> = {}): SubscriptionInvoice => ({
  uid: 'O1', invoiceNo: 'SUB-000007', organisationUid: 'T1', organisationName: 'Acme Traders',
  planCode: null, planName: null, billingCycle: null, periodStart: null, periodEnd: null,
  issuedOn: '2026-12-01', dueOn: '2026-12-20', currencyCode: 'TZS', subtotal: 500000, vatRate: 18,
  vatAmount: 90000, total: 590000, status: 'OPEN', paidOn: null, voidReason: null,
  seller: { name: 'Orbix Systems', tin: '1', vrn: '2' }, buyer: { name: 'Acme Traders', tin: '3', vrn: null },
  lines: [{ lineNo: 1, itemCode: 'TRAINING', description: 'Staff training', amount: 500000, quantity: 2, unitPrice: 250000 }],
  kind: 'ONE_OFF', amountPaid: 0, balance: 590000, smsMessages: null,
  ...over,
});
const partPaid = invoice({ amountPaid: 200000, balance: 390000 });

const payment = (over: Partial<SubscriptionPayment> = {}): SubscriptionPayment => ({
  uid: 'P1', amount: 200000, currencyCode: 'TZS', paidOn: '2026-12-10', paidUntil: null, reference: 'MP-9',
  note: null, recordedAt: '2026-12-10T08:00:00Z', recordedBy: 'root', invoiceNo: 'SUB-000007',
  cancelledAt: null, cancelReason: null,
  ...over,
});

/** No plan assigned: one-off invoices work all the same. */
const sub = (over: Partial<TenantSubscription> = {}): TenantSubscription => ({
  organisationUid: 'T1', organisationName: 'Acme Traders', assigned: false, planCode: null, planName: null,
  addOnRestaurant: false, addOnOrbixHq: false, addOnMobilePos: false, billingCycle: null, trialEndsOn: null,
  paidUntil: null, graceDays: 7, readOnlyDays: 7, notes: null, stage: 'UNRESTRICTED', dueDate: null,
  readOnlyFrom: null, suspendedFrom: null, caps: [], modules: [], payments: [], contractAmount: null,
  contractCurrency: null, billingEmail: null, paymentMethods: [], invoices: [],
  ...over,
});

describe('TenantSubscriptionComponent: one-off invoices', () => {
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
    http.match((r) => r.method === 'GET' && (r.url.endsWith('/subscription/emails') || r.url.endsWith('/credit')));
    http.verify({ ignoreCancelled: true });
    TestBed.inject(SessionStore).clear();
  });

  const q = (id: string): HTMLElement | null => fixture.nativeElement.querySelector(`[data-testid="${id}"]`);
  const button = (label: string): HTMLButtonElement | undefined =>
    Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>).find((b) =>
      (b.getAttribute('aria-label') ?? b.textContent!).trim().startsWith(label),
    );

  it('issues an invoice with two lines for a tenant without a plan', () => {
    setup(sub());
    button('New one-off invoice')!.click();
    fixture.detectChanges();
    const form = fixture.debugElement.query(By.directive(OneOffInvoiceFormComponent))
      .componentInstance as OneOffInvoiceFormComponent;

    form.save();
    http.expectNone(`${subUrl}/one-off-invoices`);
    expect(form.errors()).toContain('Enter the due date.');
    expect(form.errors()).toContain('Line 1: choose what it is for.');

    form.currency.set('tzs');
    form.dueOn.set('2999-01-31');
    form.addLine();
    const [a, b] = form.lines();
    form.patch(a.id, { item: 'TRAINING', description: ' Staff training ', quantity: 2, unitPrice: 250000 });
    form.patch(b.id, { item: 'DEVICE', description: 'Cable', quantity: 1.5, unitPrice: 0.33 });
    expect(form.subtotal()).toBeCloseTo(500000.5, 2);
    expect(form.errors()).toEqual([]);
    form.save();
    const post = http.expectOne(`${subUrl}/one-off-invoices`);
    expect(JSON.parse(JSON.stringify(post.request.body))).toEqual({
      currencyCode: 'TZS',
      dueOn: '2999-01-31',
      lines: [
        { item: 'TRAINING', description: 'Staff training', quantity: 2, unitPrice: 250000 },
        { item: 'DEVICE', description: 'Cable', quantity: 1.5, unitPrice: 0.33 },
      ],
    });
    post.flush(invoice(), { status: 201, statusText: 'Created' });
    http.expectOne(subUrl).flush(sub({ invoices: [invoice()] }));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('app-one-off-invoice-form')).toBeNull();
    expect(q('invoices')!.textContent).toContain('One-off');
  });

  it('keeps the pop-up open and shows what the server refused', () => {
    setup(sub());
    comp.showOneOff.set(true);
    fixture.detectChanges();
    const form = fixture.debugElement.query(By.directive(OneOffInvoiceFormComponent))
      .componentInstance as OneOffInvoiceFormComponent;
    form.dueOn.set('2999-01-31');
    form.patch(form.lines()[0].id, { item: 'SETUP', description: 'Setup', unitPrice: 10 });
    form.save();
    http.expectOne(`${subUrl}/one-off-invoices`).flush({ errors: ['Not now.'] }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('app-one-off-invoice-form').textContent).toContain('Not now.');
  });

  it('records a part payment: starts at the balance, allows less, refuses more', () => {
    setup(sub({ invoices: [partPaid] }));
    q('pay-invoice')!.click();
    fixture.detectChanges();
    expect(comp.payAmount()).toBe(390000);
    expect(fixture.nativeElement.querySelector('#payPaidUntil')).toBeNull();
    comp.payAmount.set(390001);
    comp.recordPayment();
    http.expectNone(`${subUrl}/payments`);
    expect(comp.payErrors().join(' ')).toContain('cannot be more than the balance');
    comp.payAmount.set(0);
    expect(comp.payErrors()).toHaveLength(1);
    comp.payAmount.set(100000);
    comp.recordPayment();
    const post = http.expectOne(`${subUrl}/payments`);
    expect(post.request.body).toMatchObject({ amount: 100000, invoiceUid: 'O1', paidUntil: null });
    post.flush(sub({ invoices: [invoice({ amountPaid: 300000, balance: 290000 })], payments: [payment()] }));
    fixture.detectChanges();
    expect(q('invoices')!.textContent).toContain('290,000.00');
  });

  it('cannot void while it has payments, and says why', () => {
    setup(sub({ invoices: [partPaid] }));
    expect(button('Void invoice')).toBeUndefined();
    expect(q('invoices')!.textContent).toContain('Cancel its payments before you void it');
  });

  it('a one-off invoice without payments can be voided', () => {
    setup(sub({ invoices: [invoice()] }));
    expect(button('Void invoice SUB-000007')).toBeDefined();
  });

  it('cancels a payment with a reason, and updates the open invoice view', () => {
    setup(sub({ invoices: [partPaid], payments: [payment()] }));
    comp.viewInvoice(partPaid);
    fixture.detectChanges();
    expect(q('inv-balance')!.textContent).toContain('390,000.00');
    button('Cancel the payment')!.click();
    fixture.detectChanges();
    comp.confirmCancelPayment();
    http.expectNone(`${subUrl}/payments/uid/P1/cancel`);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#cancelPayReasonErr')).not.toBeNull();
    comp.cancelPayReason.set(' Typed twice ');
    comp.confirmCancelPayment();
    const post = http.expectOne(`${subUrl}/payments/uid/P1/cancel`);
    expect(post.request.body).toEqual({ reason: 'Typed twice' });
    post.flush(sub({
      invoices: [invoice()],
      payments: [payment({ cancelledAt: '2026-12-11T08:00:00Z', cancelReason: 'Typed twice' })],
    }));
    fixture.detectChanges();
    expect(comp.cancelPayTarget()).toBeNull();
    expect(q('payments')!.textContent).toContain('Cancelled');
    expect(q('payments')!.textContent).toContain('Typed twice');
    expect(button('Cancel the payment')).toBeUndefined();
    expect(button('Send again: email the confirmation')).toBeUndefined();
    expect(q('inv-balance')).toBeNull();
  });

  it('a subscription payment cannot be cancelled', () => {
    setup(sub({ payments: [payment({ paidUntil: '2027-01-31' })] }));
    expect(button('Cancel the payment')).toBeUndefined();
    expect(button('Send again: email the confirmation')).toBeDefined();
  });

  it('shows quantity, unit price and balance, and no plan or period', () => {
    setup(sub({ invoices: [partPaid] }));
    comp.viewInvoice(partPaid);
    fixture.detectChanges();
    const d = q('invoice-detail')!;
    for (const s of ['Quantity', '250,000.00', 'Paid', '200,000.00', '390,000.00']) expect(d.textContent).toContain(s);
    expect(d.textContent).not.toContain('Plan');
    expect(d.textContent).not.toContain('Period');
  });

  it('labels a reminder in the email list', () => {
    setup(sub({ invoices: [invoice()] }));
    http.expectOne(`${subUrl}/emails`).flush([
      { uid: 'E1', kind: 'REMINDER', invoiceNo: 'SUB-000007', sentTo: 'boss@acme.example', status: 'SENT', problem: null, createdAt: '2026-12-21T08:00:00Z', requestedBy: null },
    ]);
    fixture.detectChanges();
    expect(q('emails')!.textContent).toContain('Reminder SUB-000007');
  });

  it('without ORG.SUSPEND nothing can be issued, paid or cancelled', () => {
    setup(sub({ invoices: [invoice()], payments: [payment()] }), ['ORG.CREATE']);
    expect(button('New one-off invoice')).toBeUndefined();
    expect(button('Cancel the payment')).toBeUndefined();
    expect(q('pay-invoice')).toBeNull();
  });

  it('has no axe violations with the invoice pop-up open and errors shown', async () => {
    setup(sub({ invoices: [partPaid], payments: [payment()] }));
    comp.payAgainstInvoice(partPaid);
    comp.viewInvoice(partPaid);
    comp.showOneOff.set(true);
    fixture.detectChanges();
    const form = fixture.debugElement.query(By.directive(OneOffInvoiceFormComponent))
      .componentInstance as OneOffInvoiceFormComponent;
    form.addLine();
    form.save();
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);

  it('has no axe violations with the cancel payment pop-up open', async () => {
    setup(sub({ invoices: [partPaid], payments: [payment()] }));
    comp.startCancelPayment(payment());
    comp.confirmCancelPayment();
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
