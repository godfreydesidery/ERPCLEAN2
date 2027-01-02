import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { RecordExpenseComponent } from './record-expense.component';

function bed(perms: string[]) {
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: SessionStore, useValue: { hasPermission: (c: string) => perms.includes(c) } },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: OrganisationService, useValue: { current: () => of({ uid: 'ORG1' }) } },
      { provide: CompanyService, useValue: { list: () => of([{ id: '7', uid: 'CO7', name: 'Shop' }]) } },
    ],
  });
  return TestBed.inject(HttpTestingController);
}

describe('RecordExpenseComponent (ADR-0093)', () => {
  let http: HttpTestingController;
  afterEach(() => { http.verify(); TestBed.resetTestingModule(); });

  const past = {
    uid: 'T1', txnNumber: 'CT-1', kind: 'RENT', what: 'Rent', amount: 300000, currency: 'TZS',
    paidOn: '2026-12-01', cashBankAccountUid: 'CB2', paidFrom: 'Bank', note: 'December',
  };

  function open(perms = ['CASH.ENTRY.RECORD', 'CASH.VIEW']) {
    http = bed(perms);
    const fixture = TestBed.createComponent(RecordExpenseComponent);
    http.expectOne((r) => r.url.endsWith('/cash/expenses/kinds'))
      .flush([{ kind: 'RENT', label: 'Rent' }, { kind: 'OTHER', label: 'Other' }]);
    http.expectOne((r) => r.url.endsWith('/cash/accounts/options')).flush([
      { id: '1', uid: 'CB1', code: 'C1', name: 'Shop cash', accountType: 'CASH', inCurrentBranch: true },
      { id: '2', uid: 'CB2', code: 'C2', name: 'Bank', accountType: 'BANK', isDefault: true },
    ]);
    http.expectOne((r) => r.url.endsWith('/cash/expenses')).flush([past, { ...past, uid: 'T2', kind: null, what: 'Bank charges' }]);
    fixture.detectChanges();
    return fixture;
  }

  it('records in plain words and never asks for a ledger account', async () => {
    const fixture = open();
    const c = fixture.componentInstance;
    expect(c.accountUid()).toBe('CB1');
    c.kind.set('RENT');
    c.amount.set('300,000');
    c.submit();
    const req = http.expectOne((r) => r.method === 'POST' && r.url.endsWith('/cash/expenses'));
    expect(req.request.body).toMatchObject({ companyUid: 'CO7', kind: 'RENT', amount: '300000', cashBankAccountUid: 'CB1' });
    req.flush({ ...past, uid: 'T3' });
    http.expectOne((r) => r.url.endsWith('/cash/expenses')).flush([past]);
    expect(c.amount()).toBe('');
    fixture.detectChanges();
    await assertA11y(fixture);
  });

  it('Repeat fills the form in and posts nothing until the button is pressed', () => {
    const fixture = open();
    const buttons = (fixture.nativeElement as HTMLElement).querySelectorAll<HTMLButtonElement>('tbody button');
    expect(buttons.length).toBe(1); // another account's expense cannot be repeated here
    buttons[0].click();
    const c = fixture.componentInstance;
    expect([c.kind(), c.amount(), c.accountUid(), c.note()]).toEqual(['RENT', '300000', 'CB2', 'December']);
    expect(c.paidOn()).toBe(c.today);
  });

  it('checks what was typed, and shows why the server refused', () => {
    const fixture = open(['CASH.ENTRY.RECORD']);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Expenses you recorded');
    const c = fixture.componentInstance;
    c.submit();
    expect(c.formError()).toContain('what the money was for');
    c.kind.set('OTHER');
    c.amount.set('100');
    c.vatAmount.set('100');
    c.submit();
    expect(c.formError()).toContain('VAT must be less');
    c.vatAmount.set('');
    c.submit();
    http.expectOne((r) => r.method === 'POST').flush({ errors: ['Recorded a moment ago.'] }, { status: 409, statusText: 'x' });
    expect(c.formError()).toBe('Recorded a moment ago.');
  });
});
