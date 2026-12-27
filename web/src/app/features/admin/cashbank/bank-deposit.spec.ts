import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { BankDepositDetailComponent } from './bank-deposit-detail.component';
import { BankDepositListComponent } from './bank-deposit-list.component';
import { RecordDepositComponent } from './record-deposit.component';

const DEPOSIT = {
  uid: 'D1', depositNumber: 'BDP-0001', depositDate: '2026-01-05', slipNumber: 'SL-77',
  fromAccountName: 'Main cash', bankAccountName: 'Main bank', amount: 1500, currency: 'TZS',
  createdByName: 'Asha', note: null,
  sessions: [{ uid: 'S1', sessionNumber: 'POS-0001', tillName: 'Till 1', cashierName: 'Juma', closedAt: null, countedCashAmount: 1500, safeDropTotal: 0 }],
};
const ACCOUNTS = [
  { uid: 'CASH', code: 'C1', name: 'Main cash', accountType: 'CASH', isDefault: true },
  { uid: 'SAFE', code: 'C2', name: 'Safe', accountType: 'CASH', isDefault: false },
  { uid: 'BANK', code: 'B1', name: 'Main bank', accountType: 'BANK', isDefault: false },
];
const SESSIONS = [
  { uid: 'S1', sessionNumber: 'POS-0001', tillName: 'Till 1', cashierName: 'Juma', closedAt: null, countedCashAmount: 1000, safeDropTotal: 300 },
  { uid: 'S2', sessionNumber: 'POS-0002', tillName: 'Till 2', cashierName: 'Neema', closedAt: null, countedCashAmount: 500, safeDropTotal: 0 },
];

function setup<T>(type: Type<T>, perms: string[] = ['CASH.DEPOSIT.RECORD']) {
  TestBed.configureTestingModule({
    imports: [type],
    providers: [
      provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
      { provide: OrganisationService, useValue: { current: () => of({ uid: 'O1' }) } },
      { provide: CompanyService, useValue: { list: () => of([{ uid: 'CO1', id: '10', name: 'Shop' }]) } },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: SessionStore, useValue: { hasPermission: (p: string) => perms.includes(p) } },
    ],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(type);
  return { http, fixture, cmp: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
}

describe('Bank deposits', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('lists deposits and filters by date', async () => {
    const { http, fixture, cmp, el } = setup(BankDepositListComponent);
    http.expectOne((r) => r.url.endsWith('/cash/deposits') && r.params.get('companyId') === '10')
      .flush({ data: [DEPOSIT], errors: [], meta: { page: 0, size: 20, totalElements: 1, totalPages: 1, hasNext: false } });
    fixture.detectChanges();
    expect(el.textContent).toContain('SL-77');
    expect(el.textContent).toContain('1,500.00');
    expect(el.querySelector('a[href="/admin/cash/deposits/new"]')).toBeTruthy();
    await assertA11y(fixture);

    cmp.from.set('2026-01-01');
    cmp.load(0);
    const req = http.expectOne((r) => r.url.endsWith('/cash/deposits'));
    expect(req.request.params.get('from')).toBe('2026-01-01');
    expect(req.request.params.has('to')).toBe(false);
  }, 15_000);

  it('hides New deposit from someone who may only look', () => {
    const { fixture, el } = setup(BankDepositListComponent, ['CASH.VIEW']);
    fixture.detectChanges();
    expect(el.querySelector('a[href="/admin/cash/deposits/new"]')).toBeNull();
  });

  it('shows one deposit with its shifts', async () => {
    const { http, fixture, el } = setup(BankDepositDetailComponent);
    fixture.componentRef.setInput('uid', 'D1');
    fixture.detectChanges();
    http.expectOne((r) => r.url.endsWith('/cash/deposits/uid/D1')).flush(DEPOSIT);
    fixture.detectChanges();
    expect(el.textContent).toContain('BDP-0001');
    expect(el.textContent).toContain('POS-0001');
    await assertA11y(fixture);
  }, 15_000);

  function form() {
    const ctx = setup(RecordDepositComponent);
    ctx.http.expectOne((r) => r.url.endsWith('/cash/accounts/options')).flush(ACCOUNTS);
    ctx.http.expectOne((r) => r.url.endsWith('/cash/deposits/open-sessions')).flush(SESSIONS);
    ctx.fixture.detectChanges();
    return ctx;
  }

  it('fills the amount from the ticked shifts, until it is typed', async () => {
    const { fixture, cmp } = form();
    expect(cmp.bankAccountUid()).toBe('BANK');
    cmp.fromAccountUid.set('CASH');
    cmp.toggle('S1');
    cmp.toggle('S2');
    expect(cmp.amount()).toBe('1500');
    cmp.setAmount(1400);
    expect(cmp.amount()).toBe('1400');
    cmp.toggle('S2');
    expect(cmp.amount()).toBe('1000');
    cmp.fromAccountUid.set('SAFE');
    expect(cmp.amount()).toBe('300');
    await assertA11y(fixture);
  }, 15_000);

  it('saves the deposit and opens it; a refusal is shown in place', () => {
    const { http, cmp } = form();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    cmp.fromAccountUid.set('CASH');
    cmp.toggle('S1');
    cmp.submit();
    expect(cmp.formError()).toBe('Enter the slip number.');
    cmp.slipNumber.set(' SL-77 ');
    cmp.submit();
    const first = http.expectOne((r) => r.method === 'POST' && r.url.endsWith('/cash/deposits'));
    expect(first.request.body).toEqual({
      depositDate: cmp.depositDate(), slipNumber: 'SL-77', fromAccountUid: 'CASH', bankAccountUid: 'BANK',
      amount: '1000', sessionUids: ['S1'],
    });
    first.flush({ errors: ['This slip number is already used.'] }, { status: 409, statusText: 'Conflict' });
    expect(cmp.formError()).toBe('This slip number is already used.');
    cmp.submit();
    http.expectOne((r) => r.method === 'POST').flush(DEPOSIT);
    expect(navigate).toHaveBeenCalledWith(['/admin/cash/deposits/uid', 'D1']);
  });
});
