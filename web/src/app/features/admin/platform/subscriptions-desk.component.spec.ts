import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { environment } from '../../../../environments/environment';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { DueTenant, SubscriptionInvoice, SubscriptionOverview, UpgradeRequest } from './subscription.model';
import { SubscriptionsDeskComponent } from './subscriptions-desk.component';

const api = `${environment.apiBaseUrl}/subscriptions`;
const overview: SubscriptionOverview = {
  monthlyRecurringRevenue: [{ currencyCode: 'TZS', amount: 1500000 }],
  outstanding: [{ currencyCode: 'TZS', amount: 82600 }],
  tenantsByStage: { ACTIVE: 4, GRACE: 1 },
  openUpgradeRequests: 1,
  tenantsWithoutPrice: 2,
};
const due: DueTenant[] = [
  {
    organisationUid: 'T1', organisationName: 'Acme Traders', planName: 'Basic', stage: 'ACTIVE',
    dueDate: '2026-12-15', daysToDue: 5, readOnlyFrom: null, suspendedFrom: null,
    openInvoiceUid: 'I1', openInvoiceNo: 'SUB-000001', openInvoiceTotal: 82600, openInvoiceCurrency: 'TZS', problem: null,
  },
  {
    organisationUid: 'T2', organisationName: 'Bravo Ltd', planName: 'Standard', stage: 'GRACE',
    dueDate: '2026-12-01', daysToDue: -9, readOnlyFrom: null, suspendedFrom: null,
    openInvoiceUid: null, openInvoiceNo: null, openInvoiceTotal: null, openInvoiceCurrency: null,
    problem: 'No price for the Standard plan, monthly.',
  },
];
const unpaid: SubscriptionInvoice = {
  uid: 'O1', invoiceNo: 'SUB-000007', organisationUid: 'T3', organisationName: 'Coast Shop', planCode: null,
  planName: null, billingCycle: null, periodStart: null, periodEnd: null, issuedOn: '2026-11-01', dueOn: '2026-11-20',
  currencyCode: 'TZS', subtotal: 500000, vatRate: 18, vatAmount: 90000, total: 590000, status: 'OPEN', paidOn: null,
  voidReason: null, seller: { name: 'Orbix', tin: null, vrn: null }, buyer: { name: 'Coast Shop', tin: null, vrn: null },
  lines: [], kind: 'ONE_OFF', amountPaid: 200000, balance: 390000, smsMessages: null,
};
const request: UpgradeRequest = {
  uid: 'U1', organisationUid: 'T1', organisationName: 'Acme Traders', moduleCode: 'RESTAURANT', moduleName: 'Restaurant',
  note: 'We open a cafe', status: 'OPEN', requestedBy: 'owner', createdAt: '2026-12-09T08:00:00Z',
  handledBy: null, handledAt: null, handledNote: null,
};

describe('SubscriptionsDeskComponent', () => {
  let fixture: ComponentFixture<SubscriptionsDeskComponent>;
  let comp: SubscriptionsDeskComponent;
  let http: HttpTestingController;

  function setup(perms = ['ORG.CREATE', 'ORG.SUSPEND'], requests: UpgradeRequest[] = [request], oneOff = [unpaid]): void {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const session = TestBed.inject(SessionStore);
    session.clear();
    session.setPermissions(perms);
    fixture = TestBed.createComponent(SubscriptionsDeskComponent);
    comp = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(`${api}/overview`).flush(overview);
    const d = http.expectOne((r) => r.url === `${api}/due`);
    expect(d.request.params.get('days')).toBe('14');
    d.flush(due);
    http.expectOne(`${environment.apiBaseUrl}/subscription-invoices/unpaid-one-off`).flush(oneOff);
    const u = http.expectOne((r) => r.url === `${api}/upgrade-requests`);
    expect(u.request.params.get('openOnly')).toBe('true');
    u.flush(requests);
    fixture.detectChanges();
  }

  afterEach(() => {
    http.verify({ ignoreCancelled: true });
    TestBed.inject(SessionStore).clear();
  });

  const q = (id: string): HTMLElement => fixture.nativeElement.querySelector(`[data-testid="${id}"]`);

  it('shows overview figures', () => {
    setup();
    expect(q('mrr').textContent).toContain('TZS 1,500,000.00');
    expect(q('outstanding').textContent).toContain('TZS 82,600.00');
    expect(q('by-stage').textContent).toContain('Active: 4');
    expect(q('open-requests').textContent).toContain('1');
    expect(q('without-price').textContent).toContain('2');
  });

  it('lists due tenants with links to their subscription page and the problem text', () => {
    setup();
    const links = Array.from(q('due-list').querySelectorAll('a')).map((a) => a.getAttribute('href'));
    expect(links).toEqual([
      '/admin/platform/tenants/uid/T1/subscription',
      '/admin/platform/tenants/uid/T2/subscription',
    ]);
    expect(q('due-list').textContent!.replace(/\s+/g, ' ')).toContain('SUB-000001 (TZS 82,600.00)');
    expect(q('due-problem').textContent).toContain('No price for the Standard plan');
    expect(q('due-list').textContent).toContain('9 days overdue');
  });

  it('changing the days selector reloads the due list', () => {
    setup();
    comp.setDays('30');
    const d = http.expectOne((r) => r.url === `${api}/due`);
    expect(d.request.params.get('days')).toBe('30');
    d.flush([]);
    fixture.detectChanges();
    expect(q('no-due').textContent).toContain('30 days');
  });

  it('marks a request done with its note', () => {
    setup();
    comp.setNote('U1', ' Added ');
    comp.handle(request, 'DONE');
    const put = http.expectOne(`${api}/upgrade-requests/uid/U1`);
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toEqual({ status: 'DONE', note: 'Added' });
    put.flush({ ...request, status: 'DONE' });
    http.expectOne((r) => r.url === `${api}/upgrade-requests`).flush([]);
    http.expectOne(`${api}/overview`).flush(overview);
  });

  it('declined without a note sends no note', () => {
    setup();
    comp.handle(request, 'DECLINED');
    const put = http.expectOne(`${api}/upgrade-requests/uid/U1`);
    expect(put.request.body).toEqual({ status: 'DECLINED' });
    put.flush({ ...request, status: 'DECLINED' });
    http.expectOne((r) => r.url === `${api}/upgrade-requests`).flush([]);
    http.expectOne(`${api}/overview`).flush(overview);
  });

  it('read-only operators see requests but no Done/Declined', () => {
    setup(['ORG.CREATE']);
    expect(q('requests')).not.toBeNull();
    expect(q('requests').textContent).not.toContain('Declined');
  });

  it('shows the empty states', () => {
    setup(['ORG.CREATE'], [], []);
    expect(q('no-requests')).not.toBeNull();
    expect(q('no-unpaid')).not.toBeNull();
  });

  it('lists unpaid one-off and SMS invoices with the balance and a link to the tenant', () => {
    setup(undefined, undefined, [unpaid, { ...unpaid, uid: 'O2', kind: 'SMS', smsMessages: 1000 }]);
    const kinds = Array.from(q('unpaid').querySelectorAll('tbody tr')).map((r) => r.querySelectorAll('td')[1].textContent!.trim());
    expect(kinds).toEqual(['One-off', 'SMS']);
    expect(q('unpaid').querySelector('a')!.getAttribute('href')).toBe('/admin/platform/tenants/uid/T3/subscription');
    for (const s of ['SUB-000007', 'TZS 390,000.00', 'days overdue']) expect(q('unpaid').textContent).toContain(s);
  });

  it('has no axe violations', async () => {
    setup();
    await assertA11y(fixture);
  }, 20_000);
});
