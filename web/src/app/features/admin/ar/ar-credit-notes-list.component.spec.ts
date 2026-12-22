import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { describe, it, expect, beforeEach, vi } from 'vitest';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { assertA11y } from '../../../../testing/a11y.helper';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { CustomerService } from '../parties/customer.service';
import { ArService } from './ar.service';
import { ArCreditNotesListComponent } from './ar-credit-notes-list.component';
import { ArCreditNoteDto } from './models/ar.model';

const META = { page: 0, size: 100, totalElements: 2, totalPages: 1, hasNext: false };
const note = (n: number, over: Partial<ArCreditNoteDto> = {}): ArCreditNoteDto => ({
  uid: `cn-${n}`, customerId: n === 1 ? '7' : '8', creditNoteNumber: `CN-${n}`, noteDate: `2026-01-0${n}`,
  amount: '100.00', netAmount: '100.00', vatAmount: '0', unappliedAmount: '100.00', currency: 'TZS',
  reason: 'Returns', status: 'UNAPPLIED', arInvoiceUid: null, ...over,
});

describe('ArCreditNotesListComponent', () => {
  let ar: { listCreditNotes: ReturnType<typeof vi.fn>; listOpenInvoices: ReturnType<typeof vi.fn>; applyCreditNote: ReturnType<typeof vi.fn> };

  beforeEach(() => {
    ar = {
      listCreditNotes: vi.fn(() => of({ rows: [note(1), note(2, { status: 'APPLIED', unappliedAmount: '0' })], meta: META })),
      listOpenInvoices: vi.fn(() => of([
        { uid: 'inv-1', documentNo: 'INV-1', invoiceDate: '2026-01-01', dueDate: null, outstandingAmount: '60.00' },
        { uid: 'inv-2', documentNo: 'INV-2', invoiceDate: '2026-01-02', dueDate: null, outstandingAmount: '80.00' },
      ])),
      applyCreditNote: vi.fn(() => of(note(1, { status: 'APPLIED', unappliedAmount: '0' }))),
    };
    TestBed.configureTestingModule({
      imports: [ArCreditNotesListComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ArService, useValue: ar },
        { provide: AlertService, useValue: { success: vi.fn() } },
        { provide: OrganisationService, useValue: { current: () => of({ uid: 'org-1' }) } },
        { provide: CompanyService, useValue: { list: () => of([{ id: '1', uid: 'co-1', name: 'Acme' }]) } },
        {
          provide: CustomerService,
          useValue: { list: () => of({ rows: [
            { id: '7', uid: 'cu-7', code: 'C7', displayName: 'Seven Ltd', status: 'ACTIVE' },
            { id: '8', uid: 'cu-8', code: 'C8', displayName: 'Eight Ltd', status: 'ACTIVE' },
          ], meta: META }) },
        },
        {
          provide: SessionStore,
          useValue: { hasPermission: vi.fn(() => true), isAuthenticated: signal(true), user: signal(null),
            permissions: signal([]), activeBranchUid: signal(null) },
        },
      ],
    });
  });

  it('loads notes and filters by status and customer', () => {
    const f = TestBed.createComponent(ArCreditNotesListComponent);
    f.detectChanges();
    const c = f.componentInstance;
    expect(c.filtered().length).toBe(2);
    c.fStatus.set('APPLIED');
    expect(c.filtered().map((r) => r.uid)).toEqual(['cn-2']);
    c.fStatus.set('');
    c.fCustomerUid.set('cu-7');
    expect(c.filtered().map((r) => r.uid)).toEqual(['cn-1']);
    c.fCustomerUid.set('');
    c.fFrom.set('2026-01-02');
    expect(c.filtered().map((r) => r.uid)).toEqual(['cn-2']);
  });

  it('offers Apply only on notes with an unapplied balance', () => {
    const f = TestBed.createComponent(ArCreditNotesListComponent);
    f.detectChanges();
    const c = f.componentInstance;
    expect(c.canApplyRow(c.rows()[0])).toBe(true);
    expect(c.canApplyRow(c.rows()[1])).toBe(false);
  });

  it('applies a note to chosen invoices', () => {
    const f = TestBed.createComponent(ArCreditNotesListComponent);
    f.detectChanges();
    const c = f.componentInstance;
    c.openApply(c.rows()[0]);
    expect(ar.listOpenInvoices).toHaveBeenCalledWith('1', 'cu-7');
    c.fillOldestFirst();
    expect(c.applyTotal()).toBe(100);
    expect(c.applyDisabled()).toBe(false);
    c.saveApply();
    expect(ar.applyCreditNote).toHaveBeenCalledWith('cn-1', [
      { arInvoiceUid: 'inv-1', allocatedAmount: '60.00' },
      { arInvoiceUid: 'inv-2', allocatedAmount: '40.00' },
    ]);
    expect(c.applyNote()).toBeNull();
    expect(c.rows()[0].status).toBe('APPLIED');
  });

  it('blocks applying more than the unapplied balance', () => {
    const f = TestBed.createComponent(ArCreditNotesListComponent);
    f.detectChanges();
    const c = f.componentInstance;
    c.openApply(c.rows()[0]);
    c.updateApply('inv-1', '60');
    c.updateApply('inv-2', '80');
    expect(c.applyInvalid()).toBe(true);
    expect(c.applyDisabled()).toBe(true);
  });

  it('has no axe violations', async () => {
    const f = TestBed.createComponent(ArCreditNotesListComponent);
    f.detectChanges();
    await assertA11y(f);
  }, 20_000);
});
