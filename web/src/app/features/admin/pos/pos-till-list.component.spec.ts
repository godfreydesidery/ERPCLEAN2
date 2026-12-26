import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { BranchService } from '../branch/branch.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { PosTillListComponent } from './pos-till-list.component';

const TILL = { id: '5', uid: 'T1', companyId: '10', branchId: '20', name: 'Till 1', status: 'ACTIVE', offlineAllowed: false };

function setup(canManage: boolean, tills: object[] = [TILL]) {
  TestBed.configureTestingModule({
    imports: [PosTillListComponent],
    providers: [
      provideHttpClient(), provideHttpClientTesting(),
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1' })) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([{ uid: 'CO1', id: '10', name: 'Co' }])) } },
      { provide: BranchService, useValue: { list: vi.fn(() => of([{ uid: 'B1', id: '20', name: 'Main', code: 'M', status: 'ACTIVE' }])) } },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: SessionStore, useValue: {
        hasPermission: vi.fn((p: string) => p === 'POS.TILL.VIEW' || (canManage && p === 'POS.TILL.MANAGE')),
        isAuthenticated: signal(true), user: signal(null), permissions: signal([]), activeBranchUid: signal(null),
      } },
    ],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(PosTillListComponent);
  fixture.detectChanges();
  http.expectOne((r) => r.url.endsWith('/pos/tills') && r.method === 'GET').flush(tills);
  http.expectOne((r) => r.url.endsWith('/pos/tender-accounts') && r.method === 'GET').flush([]);
  fixture.detectChanges();
  return { http, fixture, el: fixture.nativeElement as HTMLElement };
}

describe('PosTillListComponent offline switch', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('PUTs the new offlineAllowed value and updates the row', () => {
    const { http, fixture, el } = setup(true);
    const sw = el.querySelector('input[role="switch"]') as HTMLInputElement;
    expect(sw).toBeTruthy();
    expect(el.textContent).toContain('keeps selling cash, mobile money and card sales');
    sw.click();
    const put = http.expectOne((r) => r.method === 'PUT' && r.url.endsWith('/pos/tills/uid/T1/offline'));
    expect(put.request.body).toEqual({ offlineAllowed: true });
    put.flush({ ...TILL, offlineAllowed: true });
    fixture.detectChanges();
    expect(fixture.componentInstance.rows()[0].offlineAllowed).toBe(true);
    http.verify();
  });

  it('hides the switch without POS.TILL.MANAGE but still shows the state', () => {
    const { http, el } = setup(false);
    expect(el.querySelector('input[role="switch"]')).toBeNull();
    expect(el.textContent).toContain('Offline selling');
    http.verify();
  });

  it('tags a phone till and offers no offline switch on it (ADR-0074)', () => {
    const phone = { ...TILL, uid: 'T2', name: 'Mobile — Asha', mobileUserId: '7' };
    const { http, el } = setup(true, [phone]);
    expect(el.textContent).toContain('Phone');
    expect(el.textContent).toContain('Phone tills sell online only');
    expect(el.querySelector('input[role="switch"]')).toBeNull();
    http.verify();
  });
});

describe('PosTillListComponent safe (ADR-0084)', () => {
  afterEach(() => TestBed.resetTestingModule());

  const ACCOUNTS = [
    { id: '1', uid: 'A1', code: 'SAFE', name: 'Main safe', accountType: 'CASH' },
    { id: '2', uid: 'A2', code: 'BNK', name: 'Bank', accountType: 'BANK' },
  ];

  it('offers cash accounts only and saves the chosen safe', async () => {
    const { http, fixture, el } = setup(true);
    (el.querySelector('button[aria-label="Edit till Till 1"]') as HTMLButtonElement).click();
    http.expectOne((r) => r.url.endsWith('/cash/accounts/options')).flush(ACCOUNTS);
    fixture.detectChanges();
    const cmp = fixture.componentInstance;
    expect(cmp.safeOptions().map((o) => o.uid)).toEqual(['A1']);
    await assertA11y(fixture);

    cmp.newSafeUid.set('A1');
    cmp.submitForm();
    const put = http.expectOne((r) => r.method === 'PUT' && r.url.endsWith('/pos/tills/uid/T1'));
    expect(put.request.body).toEqual({ name: 'Till 1', safeAccountUid: 'A1' });
    put.flush({ ...TILL, safeAccountUid: 'A1', safeAccountName: 'Main safe' });
    http.expectOne((r) => r.method === 'GET' && r.url.endsWith('/pos/tills')).flush([]);
    http.verify();
  }, 15_000);

  it('sends null to take the safe off a till, and shows the current one', () => {
    const { http, fixture, el } = setup(true, [{ ...TILL, safeAccountUid: 'A9', safeAccountName: 'Old safe' }]);
    expect(el.textContent).toContain('Old safe');
    const cmp = fixture.componentInstance;
    cmp.openEditForm(cmp.rows()[0]);
    http.expectOne((r) => r.url.endsWith('/cash/accounts/options')).flush(ACCOUNTS);
    expect(cmp.safeOptions().map((o) => o.uid)).toEqual(['A9', 'A1']);
    cmp.newSafeUid.set('');
    cmp.submitForm();
    const put = http.expectOne((r) => r.method === 'PUT');
    expect(put.request.body).toEqual({ name: 'Till 1', safeAccountUid: null });
  });
});
