import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { BranchService } from '../branch/branch.service';
import { TakingsAccountsComponent } from './takings-accounts.component';

const CARD_ALL = {
  uid: 'S1', tenderType: 'CARD', branchUid: null, branchName: null, tillUid: null, tillName: null,
  cashBankAccountUid: 'A1', accountCode: 'BNK-1', accountName: 'Card bank',
};
const MOBILE_TILL = {
  uid: 'S2', tenderType: 'MOBILE_MONEY', branchUid: 'B1', branchName: 'Main', tillUid: 'T1', tillName: 'Till 1',
  cashBankAccountUid: 'A2', accountCode: 'BNK-2', accountName: 'M-Pesa',
};

function setup(rows: object[], perms = ['CASH.VIEW', 'CASH.ACCOUNT.MANAGE', 'POS.TILL.VIEW']) {
  TestBed.configureTestingModule({
    imports: [TakingsAccountsComponent],
    providers: [
      provideHttpClient(), provideHttpClientTesting(),
      { provide: BranchService, useValue: { list: vi.fn(() => of([{ uid: 'B1', id: '20', name: 'Main', code: 'M' }])) } },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: ConfirmService, useValue: { confirm: vi.fn(async () => true) } },
      { provide: SessionStore, useValue: {
        hasPermission: vi.fn((p: string) => perms.includes(p)),
        isAuthenticated: signal(true), user: signal(null), permissions: signal([]), activeBranchUid: signal(null),
      } },
    ],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(TakingsAccountsComponent);
  fixture.componentRef.setInput('companyId', '10');
  fixture.componentRef.setInput('companyUid', 'CO1');
  fixture.detectChanges();
  const list = http.expectOne((r) => r.method === 'GET' && r.url.endsWith('/pos/tender-accounts'));
  expect(list.request.params.get('companyId')).toBe('10');
  list.flush(rows);
  fixture.detectChanges();
  return { http, fixture, cmp: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
}

describe('TakingsAccountsComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('warns that card and mobile money are booked as Cash when nothing is set', async () => {
    const { el, fixture } = setup([]);
    expect(el.querySelector('.alert-warning')?.textContent).toContain('card and mobile money');
    expect(el.querySelector('.alert-warning')?.textContent).toContain('booked as Cash');
    await assertA11y(fixture);
  });

  it('keeps warning while only one till has an account, and says what each row covers', async () => {
    const { el, fixture } = setup([CARD_ALL, MOBILE_TILL]);
    const warning = el.querySelector('.alert-warning')?.textContent ?? '';
    expect(warning).toContain('set for mobile money');
    expect(warning).not.toContain('card');
    expect(el.textContent).toContain('Whole company');
    expect(el.textContent).toContain('Till 1 (Main)');
    await assertA11y(fixture);
  });

  it('says so when a set account no longer receives its takings', async () => {
    const { el, fixture } = setup([{ ...CARD_ALL, bookedAsCash: true }]);
    expect(el.textContent).toContain('ledger account is switched off');
    await assertA11y(fixture);
  });

  it('does not warn about cheques', () => {
    const { el } = setup([CARD_ALL, { ...MOBILE_TILL, branchUid: null, tillUid: null }]);
    expect(el.querySelector('.alert-warning')).toBeNull();
  });

  it('is read-only without CASH.ACCOUNT.MANAGE', () => {
    const { el } = setup([CARD_ALL], ['POS.TILL.VIEW']);
    expect(el.querySelector('button')).toBeNull();
    expect(el.textContent).toContain('Card bank');
  });

  it('saves a till setting, and shows the server message when refused', async () => {
    const { http, fixture, cmp, el } = setup([]);
    cmp.openForm();
    http.expectOne((r) => r.url.endsWith('/cash/accounts/options'))
      .flush([{ uid: 'A2', id: '2', code: 'BNK-2', name: 'M-Pesa' }]);
    cmp.onBranchChange('B1');
    http.expectOne((r) => r.url.endsWith('/pos/tills'))
      .flush([{ uid: 'T1', id: '5', name: 'Till 1', status: 'ACTIVE' }]);
    fixture.detectChanges();
    await assertA11y(fixture);

    cmp.save();
    expect(cmp.formError()).toContain('Choose the account');
    http.expectNone((r) => r.method === 'PUT');

    cmp.tender.set('MOBILE_MONEY');
    cmp.tillUid.set('T1');
    cmp.accountUid.set('A2');
    cmp.save();
    const refused = http.expectOne((r) => r.method === 'PUT');
    expect(refused.request.body).toEqual({
      companyUid: 'CO1', branchUid: 'B1', tillUid: 'T1', tenderType: 'MOBILE_MONEY', cashBankAccountUid: 'A2',
    });
    refused.flush({ errors: ['This account is inactive.'] }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();
    expect(document.body.textContent).toContain('This account is inactive.');

    cmp.save();
    http.expectOne((r) => r.method === 'PUT').flush(MOBILE_TILL);
    http.expectOne((r) => r.method === 'GET' && r.url.endsWith('/pos/tender-accounts')).flush([MOBILE_TILL]);
    fixture.detectChanges();
    expect(cmp.showForm()).toBe(false);
    expect(el.textContent).toContain('M-Pesa');
    http.verify();
  });

  it('removes a setting after confirmation', async () => {
    const { http, cmp } = setup([CARD_ALL]);
    await cmp.remove(cmp.rows()[0]);
    http.expectOne((r) => r.method === 'DELETE' && r.url.endsWith('/pos/tender-accounts/uid/S1')).flush(null);
    http.expectOne((r) => r.method === 'GET').flush([]);
    expect(cmp.rows()).toEqual([]);
    http.verify();
  });
});
