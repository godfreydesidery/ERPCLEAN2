import { describe, it, expect, afterEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { signal } from '@angular/core';

import { CustomerDetailComponent } from './customer-detail.component';
import { CustomerService } from './customer.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { BranchService } from '../branch/branch.service';
import { ArService } from '../ar/ar.service';
import { AlertService } from '../../../core/feedback/alert.service';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SessionStore } from '../../../core/auth/session.store';

// ARC-21: the customer screen shows what the customer owes and how much credit is left.

const CUSTOMER = {
  uid: 'KIBO', companyId: '10', code: 'C001', displayName: 'Kibo Bar', status: 'ACTIVE',
  customerKind: 'CREDIT_ACCOUNT', partyType: 'ORGANISATION', vatRegistered: false,
  creditLimit: { amount: '1000000', currency: 'TZS' }, paymentTermsDays: 30,
};

function setup(perms: string[] = ['CUSTOMER.MANAGE', 'AR.VIEW'], balance = 1150000) {
  const ar = { getBalance: vi.fn(() => of({ customerId: '5', balance, currency: 'TZS', unconverted: [] })) };
  TestBed.configureTestingModule({
    imports: [CustomerDetailComponent],
    providers: [
      provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
      {
        provide: CustomerService,
        useValue: { getByUid: vi.fn(() => of(CUSTOMER)), listBranches: vi.fn(() => of([])) },
      },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([])) } },
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1' })) } },
      { provide: BranchService, useValue: { list: vi.fn(() => of([])) } },
      { provide: ArService, useValue: ar },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: vi.fn((c: string) => perms.includes(c)),
          isAuthenticated: signal(true), user: signal(null), permissions: signal(perms), activeBranchUid: signal(null),
        },
      },
    ],
  });
  const fixture = TestBed.createComponent(CustomerDetailComponent);
  fixture.componentRef.setInput('uid', 'KIBO');
  return { comp: fixture.componentInstance, ar, fixture, el: fixture.nativeElement as HTMLElement };
}

describe('CustomerDetailComponent — account balance (ARC-21)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('loads the balance and shows the credit left (negative when over the limit)', async () => {
    const { comp, ar } = setup();
    await Promise.resolve();
    expect(ar.getBalance).toHaveBeenCalledWith('10', 'KIBO');
    expect(+comp.arBalance()!.balance).toBe(1150000);
    expect(comp.availableCredit()).toBe(-150000);
  });

  it('ARC-29: a refused archive shows the server\'s reason as an alert', async () => {
    const { comp } = setup();
    const cs = TestBed.inject(CustomerService) as unknown as { archive: ReturnType<typeof vi.fn> };
    const alerts = TestBed.inject(AlertService) as unknown as { error: ReturnType<typeof vi.fn> };
    cs.archive = vi.fn(() => throwError(() => new HttpErrorResponse({
      status: 409, error: { errors: ['This customer cannot be archived while they have an unpaid balance.'] },
    })));
    await comp.archive();
    expect(alerts.error).toHaveBeenCalledWith('Customer not archived',
      'This customer cannot be archived while they have an unpaid balance.');
    expect(comp.archiving()).toBe(false);
  });

  it('does not ask for the balance without AR.VIEW', async () => {
    const { ar } = setup(['CUSTOMER.MANAGE']);
    await Promise.resolve();
    expect(ar.getBalance).not.toHaveBeenCalled();
  });
});

describe('CustomerDetailComponent — VAT exemption (ADR-0082)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('saves the certificate, and sends back the defaults this form does not show', async () => {
    const { comp } = setup();
    await Promise.resolve();
    const cs = TestBed.inject(CustomerService) as unknown as { update: ReturnType<typeof vi.fn> };
    cs.update = vi.fn(() => of(CUSTOMER));
    comp.customer.set({ ...comp.customer()!, defaultPriceListId: '7', country: 'TZ' });

    comp.fTaxExempt.set(true);
    comp.fTaxExemptionRef.set(' CERT-9 ');
    comp.save();
    expect(cs.update).toHaveBeenLastCalledWith('KIBO', expect.objectContaining({
      taxExempt: true, taxExemptionRef: 'CERT-9', defaultPriceListId: '7', country: 'TZ',
    }));

    comp.customer.set({ ...comp.customer()!, taxExemptionRef: 'CERT-9' });
    comp.fTaxExempt.set(false);
    comp.save();
    expect(cs.update).toHaveBeenLastCalledWith('KIBO', expect.objectContaining({
      taxExempt: false, taxExemptionRef: undefined,
    }));
  });
});

describe('CustomerDetailComponent — credit (ADR-0084 C-2)', () => {
  afterEach(() => TestBed.resetTestingModule());

  type Stub = Record<'update' | 'updateCredit' | 'getByUid', ReturnType<typeof vi.fn>>;
  const service = () => TestBed.inject(CustomerService) as unknown as Stub;

  it('shows the limit read-only without the credit permission and saves it back unchanged', async () => {
    const { comp, fixture, el } = setup(['CUSTOMER.MANAGE']);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(el.textContent).toContain('TZS 1,000,000.00');
    expect(el.querySelector('#fCreditAmount')).toBeNull();
    expect([...el.querySelectorAll('button')].some((b) => b.textContent?.trim() === 'Credit')).toBe(false);

    service().update = vi.fn(() => of(CUSTOMER));
    comp.save();
    expect(service().update.mock.calls[0][1].creditLimit).toEqual({ amount: '1000000', currency: 'TZS' });
  });

  it('puts a customer on hold with a reason, then shows the badge', async () => {
    const { comp, fixture, el } = setup(['CUSTOMER.MANAGE', 'CUSTOMER.CREDIT.MANAGE']);
    await fixture.whenStable();
    fixture.detectChanges();
    const button = [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Credit');
    button!.click();
    comp.creditOnHold.set(true);
    fixture.detectChanges();
    await assertA11y(fixture);

    service().updateCredit = vi.fn(() => of({ ...CUSTOMER, onHold: true, holdReason: 'Late payment' }));
    comp.saveCredit();
    expect(comp.creditError()).toBe('Say why the customer is on hold.');
    comp.creditHoldReason.set(' Late payment ');
    comp.saveCredit();
    expect(service().updateCredit).toHaveBeenCalledExactlyOnceWith('KIBO', {
      creditLimitAmount: '1000000', creditLimitCurrency: 'TZS', onHold: true, holdReason: 'Late payment',
    });
    fixture.detectChanges();
    expect(comp.creditOpen()).toBe(false);
    expect(el.textContent).toContain('On hold');
    expect(el.textContent).toContain('Reason: Late payment');
  }, 15_000);

  it('an empty limit is sent as no limit, and a refusal stays in the dialog', async () => {
    const { comp, fixture } = setup(['CUSTOMER.CREDIT.MANAGE']);
    await fixture.whenStable();
    comp.openCredit(comp.customer()!);
    comp.creditAmount.set('abc');
    comp.saveCredit();
    expect(comp.creditError()).toContain('credit limit');
    comp.creditAmount.set('');
    service().updateCredit = vi.fn(() => throwError(() => new HttpErrorResponse({ status: 409, error: { errors: ['Try again later.'] } })));
    comp.saveCredit();
    expect(service().updateCredit).toHaveBeenCalledWith('KIBO', { onHold: false });
    expect(comp.creditError()).toBe('Try again later.');
    expect(comp.creditOpen()).toBe(true);
  });
});
