import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { describe, it, expect, beforeEach, vi } from 'vitest';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { CustomerService } from '../parties/customer.service';
import { ArService } from './ar.service';
import { ArWriteOffsListComponent } from './ar-write-offs-list.component';

const META = { page: 0, size: 100, totalElements: 2, totalPages: 1, hasNext: false };

describe('ArWriteOffsListComponent', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ArWriteOffsListComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        {
          provide: ArService,
          useValue: { listWriteOffs: vi.fn(() => of({ rows: [
            { uid: 'w1', customerId: '7', writeOffDate: '2026-01-01', amount: '50', currency: 'TZS', reason: 'Bad debt' },
            { uid: 'w2', customerId: '8', writeOffDate: '2026-02-01', amount: '20', currency: 'TZS', reason: 'Closed' },
          ], meta: META })) },
        },
        { provide: OrganisationService, useValue: { current: () => of({ uid: 'org-1' }) } },
        { provide: CompanyService, useValue: { list: () => of([{ id: '1', uid: 'co-1', name: 'Acme' }]) } },
        {
          provide: CustomerService,
          useValue: { list: () => of({ rows: [{ id: '7', uid: 'cu-7', code: 'C7', displayName: 'Seven Ltd' }], meta: META }) },
        },
        {
          provide: SessionStore,
          useValue: { hasPermission: vi.fn(() => true), isAuthenticated: signal(true), user: signal(null),
            permissions: signal([]), activeBranchUid: signal(null) },
        },
      ],
    });
  });

  it('loads write-offs and filters by customer and date', () => {
    const f = TestBed.createComponent(ArWriteOffsListComponent);
    f.detectChanges();
    const c = f.componentInstance;
    expect(c.filtered().length).toBe(2);
    c.fCustomerUid.set('cu-7');
    expect(c.filtered().map((r) => r.uid)).toEqual(['w1']);
    c.clearFilters();
    c.fTo.set('2026-01-31');
    expect(c.filtered().map((r) => r.uid)).toEqual(['w1']);
  });

  it('has no axe violations', async () => {
    const f = TestBed.createComponent(ArWriteOffsListComponent);
    f.detectChanges();
    await assertA11y(f);
  }, 20_000);
});
