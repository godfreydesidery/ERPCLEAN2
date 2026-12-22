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
import { SupplierService } from '../parties/supplier.service';
import { ApService } from './ap.service';
import { DebitNotesListComponent } from './debit-notes-list.component';
import { ApDebitNoteDto } from './models/ap.model';

const META = { page: 0, size: 100, totalElements: 2, totalPages: 1, hasNext: false };
const note = (n: number, over: Partial<ApDebitNoteDto> = {}): ApDebitNoteDto => ({
  id: String(n), uid: `dn-${n}`, companyId: '1', branchId: '1', supplierId: '7', debitNoteNumber: `DN-${n}`,
  supplierBillId: null, noteDate: `2026-01-0${n}`, amount: '100.00', netAmount: '100.00', vatAmount: '0',
  currency: 'TZS', reason: 'Returned goods', glEntryUid: null, unappliedAmount: '100.00', status: 'UNAPPLIED', ...over,
});

describe('DebitNotesListComponent', () => {
  let ap: { listDebitNotes: ReturnType<typeof vi.fn>; listBills: ReturnType<typeof vi.fn>; applyDebitNote: ReturnType<typeof vi.fn> };

  beforeEach(() => {
    ap = {
      listDebitNotes: vi.fn(() => of({ rows: [note(1), note(2, { status: 'APPLIED', unappliedAmount: '0' })], meta: META })),
      listBills: vi.fn(() => of({ rows: [
        { uid: 'b1', billNumber: 'BILL-1', billDate: '2026-01-01', dueDate: null, outstandingAmount: '60.00', status: 'APPROVED' },
        { uid: 'b2', billNumber: 'BILL-2', billDate: '2026-01-02', dueDate: null, outstandingAmount: '80.00', status: 'PARTIALLY_PAID' },
        { uid: 'b3', billNumber: 'BILL-3', billDate: '2026-01-03', dueDate: null, outstandingAmount: '90.00', status: 'DRAFT' },
      ], meta: META })),
      applyDebitNote: vi.fn(() => of(note(1, { status: 'APPLIED', unappliedAmount: '0' }))),
    };
    TestBed.configureTestingModule({
      imports: [DebitNotesListComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ApService, useValue: ap },
        { provide: AlertService, useValue: { success: vi.fn() } },
        { provide: OrganisationService, useValue: { current: () => of({ uid: 'org-1' }) } },
        { provide: CompanyService, useValue: { list: () => of([{ id: '1', uid: 'co-1', name: 'Acme' }]) } },
        {
          provide: SupplierService,
          useValue: { list: () => of({ rows: [{ id: '7', uid: 'su-7', code: 'S7', displayName: 'Seven Supplies' }], meta: META }) },
        },
        {
          provide: SessionStore,
          useValue: { hasPermission: vi.fn(() => true), isAuthenticated: signal(true), user: signal(null),
            permissions: signal([]), activeBranchUid: signal(null) },
        },
      ],
    });
  });

  it('sends the supplier filter to the server as supplierId and filters status client-side', () => {
    const f = TestBed.createComponent(DebitNotesListComponent);
    f.detectChanges();
    const c = f.componentInstance;
    c.onSupplierChange('su-7');
    expect(ap.listDebitNotes).toHaveBeenLastCalledWith('1', '7', 0, 100);
    c.fStatus.set('APPLIED');
    expect(c.filtered().map((r) => r.uid)).toEqual(['dn-2']);
  });

  it('applies a debit note to open (payable) bills only', () => {
    const f = TestBed.createComponent(DebitNotesListComponent);
    f.detectChanges();
    const c = f.componentInstance;
    expect(c.canApplyRow(c.rows()[0])).toBe(true);
    expect(c.canApplyRow(c.rows()[1])).toBe(false);
    c.openApply(c.rows()[0]);
    expect(ap.listBills).toHaveBeenCalledWith('1', 'su-7', undefined, 0, 200);
    expect(c.applyRows().map((r) => r.bill.uid)).toEqual(['b1', 'b2']);
    c.fillOldestFirst();
    c.saveApply();
    expect(ap.applyDebitNote).toHaveBeenCalledWith('dn-1', [
      { supplierBillUid: 'b1', allocatedAmount: '60.00' },
      { supplierBillUid: 'b2', allocatedAmount: '40.00' },
    ]);
    expect(c.rows()[0].status).toBe('APPLIED');
  });

  it('has no axe violations', async () => {
    const f = TestBed.createComponent(DebitNotesListComponent);
    f.detectChanges();
    await assertA11y(f);
  }, 20_000);
});
