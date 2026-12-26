import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, Type, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { approvalCheck } from './approval-check';
import { PendingOperationDetailComponent } from './pending-operation-detail.component';
import { PendingOperationListComponent } from './pending-operation-list.component';

const RUN = {
  uid: 'OP1', documentType: 'PAYMENT_RUN', summary: 'Payment to Baraka Supplies', amount: 5000, currency: 'TZS',
  status: 'PENDING', approvalStatus: 'PENDING', approvalRequestUid: 'AR1', createdByName: 'Asha',
  createdAt: '2026-01-05T08:00:00Z', postedUid: null, postedByName: null, postedAt: null,
  payload: { paymentDate: '2026-01-05', tenderType: 'BANK_TRANSFER', bankReference: 'REF1', billUids: ['B1', 'B2'], billAmounts: { B2: 200 } },
};
const JOURNAL = {
  ...RUN, uid: 'OP2', documentType: 'MANUAL_JOURNAL', summary: 'Rent', approvalStatus: 'APPROVED',
  payload: {
    companyUid: 'CO1', postingDate: '2026-01-05', description: 'Rent', sourceType: 'MANUAL',
    lines: [{ accountUid: 'A1', debitAmount: 5000, creditAmount: 0 }, { accountUid: 'A2', debitAmount: 0, creditAmount: 5000 }],
  },
};

function setup<T>(type: Type<T>, perms: string[]) {
  TestBed.configureTestingModule({
    imports: [type],
    providers: [
      provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
      { provide: OrganisationService, useValue: { current: () => of({ uid: 'O1' }) } },
      { provide: CompanyService, useValue: { list: () => of([{ uid: 'CO1', id: '10', name: 'Shop' }]) } },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: ConfirmService, useValue: { confirm: vi.fn(async () => true) } },
      { provide: SessionStore, useValue: { hasPermission: (p: string) => perms.includes(p) } },
    ],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(type);
  return { http, fixture, cmp: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
}

describe('Waiting to post', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('lists what is not posted yet, and offers only the kinds the user may post', async () => {
    const { http, fixture, cmp, el } = setup(PendingOperationListComponent, ['AP.PAYMENT.RUN']);
    const req = http.expectOne((r) => r.url.endsWith('/pending-operations'));
    expect(req.request.params.get('companyId')).toBe('10');
    expect(req.request.params.get('status')).toBe('PENDING');
    req.flush({ data: [RUN, { ...RUN, uid: 'OP3', approvalStatus: 'APPROVED' }], errors: [] });
    fixture.detectChanges();
    expect(cmp.types()).toEqual(['SUPPLIER_PAYMENT', 'PAYMENT_RUN']);
    expect(el.textContent).toContain('Waiting for approval');
    expect(el.textContent).toContain('Approved, ready to post');
    expect(el.querySelector('a[href="/admin/approvals/waiting/uid/OP1"]')).toBeTruthy();
    await assertA11y(fixture);
  }, 15_000);

  it('offers no Post before approval, and shows the bills', async () => {
    const { http, fixture, el } = setup(PendingOperationDetailComponent, ['AP.PAYMENT.RUN', 'AP.VIEW']);
    fixture.componentRef.setInput('uid', 'OP1');
    fixture.detectChanges();
    http.expectOne((r) => r.url.endsWith('/pending-operations/uid/OP1')).flush(RUN);
    http.expectOne((r) => r.url.endsWith('/supplier-bills/uid/B1')).flush({ uid: 'B1', billNumber: 'BILL-1' });
    http.expectOne((r) => r.url.endsWith('/supplier-bills/uid/B2')).flush({ uid: 'B2', billNumber: 'BILL-2' });
    fixture.detectChanges();
    expect(el.textContent).toContain('BILL-1');
    expect(el.textContent).toContain('paid in full');
    expect(el.textContent).toContain('200.00');
    expect([...el.querySelectorAll('button')].map((b) => b.textContent?.trim())).toEqual(['Cancel entry']);
    await assertA11y(fixture);
  }, 15_000);

  it('lets an approver read an entry without the buttons to post or cancel it', () => {
    const { http, fixture, cmp, el } = setup(PendingOperationDetailComponent, ['APPROVALS.DECIDE']);
    fixture.componentRef.setInput('uid', 'OP2');
    fixture.detectChanges();
    http.expectOne((r) => r.url.endsWith('/pending-operations/uid/OP2')).flush(JOURNAL);
    fixture.detectChanges();
    expect(cmp.canPost()).toBe(false);
    expect(el.textContent).not.toContain('Cancel entry');
    expect(el.querySelector('a[href="/admin/approvals/waiting"]')).toBeNull();
  });

  it('posts an approved journal and links to it; a refusal is shown in place', async () => {
    const { http, fixture, cmp, el } = setup(PendingOperationDetailComponent, ['GL.POST']);
    fixture.componentRef.setInput('uid', 'OP2');
    fixture.detectChanges();
    http.expectOne((r) => r.url.endsWith('/pending-operations/uid/OP2')).flush(JOURNAL);
    http.match((r) => r.url.includes('/gl/accounts')).forEach((r) => r.flush({
      data: [{ uid: 'A1', accountCode: '5100', name: 'Rent', active: true }, { uid: 'A2', accountCode: '1000', name: 'Cash', active: true }], errors: [],
    }));
    fixture.detectChanges();
    expect(el.textContent).toContain('5100 Rent');
    await assertA11y(fixture);

    await cmp.post();
    http.expectOne((r) => r.url.endsWith('/uid/OP2/post'))
      .flush({ errors: ['The period is closed.'] }, { status: 409, statusText: 'Conflict' });
    expect(cmp.actionError()).toBe('The period is closed.');

    await cmp.post();
    http.expectOne((r) => r.url.endsWith('/uid/OP2/post'))
      .flush({ ...JOURNAL, status: 'POSTED', postedUid: 'JE1', postedByName: 'Neema', postedAt: '2026-01-06T08:00:00Z' });
    fixture.detectChanges();
    expect(el.querySelector('a[href="/admin/gl/journals/uid/JE1"]')).toBeTruthy();
    expect(cmp.canPost()).toBe(false);
  }, 15_000);

  it('cancels an entry', async () => {
    const { http, fixture, cmp } = setup(PendingOperationDetailComponent, ['AP.PAYMENT.RUN']);
    fixture.componentRef.setInput('uid', 'OP1');
    fixture.detectChanges();
    http.expectOne((r) => r.url.endsWith('/uid/OP1')).flush(RUN);
    await cmp.cancel();
    http.expectOne((r) => r.url.endsWith('/uid/OP1/cancel')).flush({ ...RUN, status: 'CANCELLED' });
    expect(cmp.status()?.label).toBe('Cancelled');
  });
});

describe('approvalCheck', () => {
  @Component({ template: '' })
  class HostComponent {
    readonly amount = signal(0);
    readonly check = approvalCheck('PAYMENT_RUN', this.amount);
  }

  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('follows the amount, asks nothing for zero, and falls back to the normal button on failure', async () => {
    const { http, fixture, cmp } = setup(HostComponent, []);
    fixture.detectChanges();
    await vi.advanceTimersByTimeAsync(300);
    http.expectNone((r) => r.url.endsWith('/required'));

    cmp.amount.set(900);
    fixture.detectChanges();
    await vi.advanceTimersByTimeAsync(300);
    const req = http.expectOne((r) => r.url.endsWith('/pending-operations/required'));
    expect(req.request.params.get('documentType')).toBe('PAYMENT_RUN');
    expect(req.request.params.get('amount')).toBe('900');
    req.flush({ required: true });
    expect(cmp.check.required()).toBe(true);

    cmp.check.recheck().subscribe();
    http.expectOne((r) => r.url.endsWith('/required')).flush(null, { status: 500, statusText: 'Error' });
    expect(cmp.check.required()).toBe(false);
  });
});
