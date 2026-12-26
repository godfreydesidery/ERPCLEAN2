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
  return { comp: fixture.componentInstance, ar };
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
