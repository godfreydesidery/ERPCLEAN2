import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { signal } from '@angular/core';

import { RecordPaymentComponent } from './record-payment.component';
import { ApService } from './ap.service';
import { SupplierService } from '../parties/supplier.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { PendingOperationsService } from '../approvals/pending-operations.service';
import { assertA11y } from '../../../../testing/a11y.helper';
import { CashbankService } from '../cashbank/cashbank.service';

// Record Payment guard: submit must be disabled when zero bills are selected,
// and enabled as soon as at least one bill is checked.
// Payload shape: supplierUid, dueOnOrBefore, paymentDate, tenderType, bankReference, billUids.

function makeSession(canPay = true) {
  return {
    hasPermission: vi.fn(() => canPay),
    isAuthenticated: signal(true),
    user: signal(null),
    permissions: signal([]),
    activeBranchUid: signal(null),
  };
}

function makeBed(canPay = true, queryParams: Record<string, string> = {}) {
  TestBed.configureTestingModule({
    imports: [RecordPaymentComponent],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([{ path: '**', redirectTo: '' }]),
      {
        provide: ApService,
        useValue: {
          listBills: vi.fn(() => of({ rows: [], meta: {} })),
          paymentRun: vi.fn(() => of(null)),
          getBill: vi.fn(() => of({ ...makePayableBill('B2', 300), supplierUid: 'SUP9', supplierName: 'Serengeti Breweries' })),
        },
      },
      { provide: SupplierService, useValue: { list: vi.fn(() => of({ rows: [], meta: {} })) } },
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1', id: '1', name: 'Acme' })) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([{ uid: 'CO1', id: '10', name: 'Main Co' }])) } },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: SessionStore, useValue: makeSession(canPay) },
      { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(queryParams) } } },
      {
        provide: CashbankService,
        useValue: {
          listAllAccounts: vi.fn(() => of([
            { uid: 'ACC-BANK', name: 'CRDB Main', bankAccountNo: '0150', currency: 'TZS', isDefault: true, active: true },
            { uid: 'ACC-MPESA', name: 'M-Pesa Till', bankAccountNo: null, currency: 'TZS', isDefault: false, active: true },
          ])),
        },
      },
    ],
  });
}

/** Prime the component into a state with a supplier selected, a date set, company set. */
function primeSupplierSelected(comp: any) {
  comp.selectedCompanyId.set('10');
  comp.selectedSupplier.set({ uid: 'SUP1', label: 'Acme Supplies' });
  comp.paymentDate.set('2026-06-09');
}

function makePayableBill(uid: string, outstanding = 1000): any {
  return {
    uid,
    billNumber: `BILL-${uid}`,
    supplierInvoiceNo: `INV-${uid}`,
    billDate: '2026-05-01',
    dueDate: '2026-06-01',
    grossAmount: outstanding,
    outstandingAmount: outstanding,
    currency: 'TZS',
    status: 'MATCHED',
    lines: [],
    supplierId: 'SUP1',
    companyId: '10',
    branchId: 'BR1',
    source: 'PURCHASE_ORDER',
    purchaseOrderUid: null,
    netAmount: outstanding,
    vatAmount: 0,
    postedGlEntryUid: null,
  };
}

describe('RecordPaymentComponent — bill-selection guard', () => {
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('submit disabled initially (no supplier, no bills)', () => {
    vi.useFakeTimers();
    makeBed();
    const comp = TestBed.createComponent(RecordPaymentComponent).componentInstance as any;
    expect(comp.submitDisabled()).toBe(true);
  });

  it('submit disabled when supplier set but zero bills selected', () => {
    vi.useFakeTimers();
    makeBed();
    const comp = TestBed.createComponent(RecordPaymentComponent).componentInstance as any;
    primeSupplierSelected(comp);
    comp.bills.set([makePayableBill('B1'), makePayableBill('B2')]);
    // selectedBillUids is empty — guard must fire
    expect(comp.selectedCount()).toBe(0);
    expect(comp.submitDisabled()).toBe(true);
  });

  it('submit enabled when at least one bill is selected', () => {
    vi.useFakeTimers();
    makeBed();
    const comp = TestBed.createComponent(RecordPaymentComponent).componentInstance as any;
    primeSupplierSelected(comp);
    comp.bills.set([makePayableBill('B1'), makePayableBill('B2')]);
    comp.toggleBill('B1', true);
    expect(comp.selectedCount()).toBe(1);
    expect(comp.submitDisabled()).toBe(false);
  });

  it('selectAll selects all bills; clearSelection removes all', () => {
    vi.useFakeTimers();
    makeBed();
    const comp = TestBed.createComponent(RecordPaymentComponent).componentInstance as any;
    primeSupplierSelected(comp);
    const bills = [makePayableBill('B1'), makePayableBill('B2'), makePayableBill('B3')];
    comp.bills.set(bills);
    comp.selectAll();
    expect(comp.selectedCount()).toBe(3);
    expect(comp.submitDisabled()).toBe(false);
    comp.clearSelection();
    expect(comp.selectedCount()).toBe(0);
    expect(comp.submitDisabled()).toBe(true);
  });

  it('selectedTotal coerces outstanding as number (wire sends numbers)', () => {
    vi.useFakeTimers();
    makeBed();
    const comp = TestBed.createComponent(RecordPaymentComponent).componentInstance as any;
    primeSupplierSelected(comp);
    // outstandingAmount arrives as number on the wire
    comp.bills.set([makePayableBill('B1', 500), makePayableBill('B2', 300)]);
    comp.toggleBill('B1', true);
    comp.toggleBill('B2', true);
    expect(comp.selectedTotal()).toBeCloseTo(800, 5);
  });

  it('paymentRun payload contains correct billUids', () => {
    vi.useFakeTimers();
    makeBed();
    const fixture = TestBed.createComponent(RecordPaymentComponent);
    const comp = fixture.componentInstance as any;
    const apService = TestBed.inject(ApService) as any;
    apService.paymentRun.mockReturnValue(of({ uid: 'PAY1', paymentNumber: 'PMT-001', amount: 500, currency: 'TZS', tenderType: 'BANK_TRANSFER', bankReference: 'REF1', allocations: [] }));

    primeSupplierSelected(comp);
    comp.bills.set([makePayableBill('B1', 500), makePayableBill('B2', 300)]);
    comp.toggleBill('B1', true);
    comp.bankReference.set('REF1');
    comp.submit();

    expect(apService.paymentRun).toHaveBeenCalledWith(
      expect.objectContaining({
        supplierUid: 'SUP1',
        billUids: ['B1'],
        bankReference: 'REF1',
      }),
    );
  });

  it('AP-07: a part-payment amount is sent per bill; a full one is not', () => {
    vi.useFakeTimers();
    makeBed();
    const comp = TestBed.createComponent(RecordPaymentComponent).componentInstance as any;
    const apService = TestBed.inject(ApService) as any;
    apService.paymentRun.mockReturnValue(of({ uid: 'PAY1', paymentNumber: 'PMT-001', amount: 500, currency: 'TZS', tenderType: 'CASH', bankReference: null, allocations: [] }));

    primeSupplierSelected(comp);
    comp.bills.set([makePayableBill('B1', 500), makePayableBill('B2', 300)]);
    comp.toggleBill('B1', true);
    comp.toggleBill('B2', true);
    comp.setPayAmount('B1', '200');
    expect(comp.selectedTotal()).toBeCloseTo(500, 5);
    comp.submit();

    const req = apService.paymentRun.mock.calls[0][0];
    expect(req.billAmounts).toEqual({ B1: '200' });
  });

  it('AP-07: an amount above what is owed is refused before sending', () => {
    vi.useFakeTimers();
    makeBed();
    const comp = TestBed.createComponent(RecordPaymentComponent).componentInstance as any;
    const apService = TestBed.inject(ApService) as any;

    primeSupplierSelected(comp);
    comp.bills.set([makePayableBill('B1', 500)]);
    comp.toggleBill('B1', true);
    comp.setPayAmount('B1', '501');
    comp.submit();

    expect(apService.paymentRun).not.toHaveBeenCalled();
    expect(comp.formError()).toContain('more than is still owed');
  });

  it('AP-07: allocate oldest-first fills the oldest bills and part-pays the last one', () => {
    vi.useFakeTimers();
    makeBed();
    const comp = TestBed.createComponent(RecordPaymentComponent).componentInstance as any;

    primeSupplierSelected(comp);
    const newer = { ...makePayableBill('NEW', 300), dueDate: '2026-09-30', billDate: '2026-09-01' };
    const older = { ...makePayableBill('OLD', 500), dueDate: '2026-08-31', billDate: '2026-08-01' };
    comp.bills.set([newer, older]);
    comp.allocateTotal.set('600');
    comp.allocateOldestFirst();

    expect([...comp.selectedBillUids()].sort()).toEqual(['NEW', 'OLD']);
    expect(comp.payAmountOf('OLD')).toBe('');
    expect(comp.payAmountOf('NEW')).toBe('100.00');
    expect(comp.selectedTotal()).toBeCloseTo(600, 5);
  });

  it('AP-08: the company default account is preselected and the chosen account is sent', () => {
    vi.useFakeTimers();
    makeBed();
    const fixture = TestBed.createComponent(RecordPaymentComponent);
    const comp = fixture.componentInstance as any;
    const apService = TestBed.inject(ApService) as any;
    apService.paymentRun.mockReturnValue(of({ uid: 'PAY1', paymentNumber: 'PMT-001', amount: 500, currency: 'TZS', tenderType: 'MOBILE_MONEY', bankReference: null, allocations: [] }));

    expect(comp.cashAccountUid()).toBe('ACC-BANK');
    primeSupplierSelected(comp);
    comp.bills.set([makePayableBill('B1', 500)]);
    comp.toggleBill('B1', true);
    comp.cashAccountUid.set('ACC-MPESA');
    comp.submit();

    expect(apService.paymentRun).toHaveBeenCalledWith(
      expect.objectContaining({ cashBankAccountUid: 'ACC-MPESA' }),
    );
  });

  it('AP-28: Pay from a bill selects its supplier and ticks the bill', () => {
    vi.useFakeTimers();
    makeBed(true, { billUid: 'B2', supplierUid: 'SUP9' });
    const apService = TestBed.inject(ApService) as any;
    apService.listBills.mockReturnValue(of({
      rows: [makePayableBill('B1', 500), makePayableBill('B2', 300)], meta: {},
    }));
    const comp = TestBed.createComponent(RecordPaymentComponent).componentInstance as any;

    expect(apService.getBill).toHaveBeenCalledWith('B2');
    expect(comp.selectedSupplier()).toEqual({ uid: 'SUP9', label: 'Serengeti Breweries' });
    expect(apService.listBills).toHaveBeenCalledWith('10', 'SUP9', undefined, 0, 200);
    expect(comp.isBillSelected('B2')).toBe(true);
    expect(comp.isBillSelected('B1')).toBe(false);
  });

  it('AP-17: the success screen renders the ONE payment the run returns', () => {
    vi.useFakeTimers();
    makeBed();
    const fixture = TestBed.createComponent(RecordPaymentComponent);
    const comp = fixture.componentInstance as any;
    const apService = TestBed.inject(ApService) as any;
    // The backend returns a single object, not an array.
    apService.paymentRun.mockReturnValue(of({
      uid: 'PAY1', paymentNumber: 'PMT-001', amount: 500, currency: 'TZS',
      tenderType: 'BANK_TRANSFER', bankReference: 'REF1', allocations: [],
      cashBankAccountName: 'CRDB Main', cashBankAccountNumber: '0150-1',
    }));

    primeSupplierSelected(comp);
    comp.bills.set([makePayableBill('B1', 500)]);
    comp.toggleBill('B1', true);
    comp.submit();
    fixture.detectChanges();

    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Payment recorded');
    expect(text).toContain('PMT-001');
    expect(text).toContain('Paid from CRDB Main');
    expect(text).not.toContain('undefined');
  });
});

describe('RecordPaymentComponent — approval (ADR-0084)', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function render(required: boolean) {
    makeBed();
    const pending = {
      isRequired: vi.fn(() => of(required)),
      submit: vi.fn(() => of({ uid: 'OP1', summary: 'Payment to Acme Supplies' })),
    };
    TestBed.overrideProvider(PendingOperationsService, { useValue: pending });
    const fixture = TestBed.createComponent(RecordPaymentComponent);
    const comp = fixture.componentInstance as any;
    primeSupplierSelected(comp);
    comp.bills.set([makePayableBill('B1', 500)]);
    comp.toggleBill('B1', true);
    fixture.detectChanges();
    await vi.advanceTimersByTimeAsync(300);
    fixture.detectChanges();
    return { pending, fixture, comp, ap: TestBed.inject(ApService) as any, el: fixture.nativeElement as HTMLElement };
  }

  it('sends for approval, with the same body, instead of recording', async () => {
    const { pending, fixture, comp, ap, el } = await render(true);
    expect(pending.isRequired).toHaveBeenCalledWith('PAYMENT_RUN', 500, undefined);
    expect(el.querySelector('button[type=submit]')?.textContent).toContain('Send for approval');
    vi.useRealTimers();
    await assertA11y(fixture);
    comp.submit();
    expect(ap.paymentRun).not.toHaveBeenCalled();
    expect(pending.submit).toHaveBeenCalledWith('PAYMENT_RUN', expect.objectContaining({ supplierUid: 'SUP1', billUids: ['B1'] }));
  }, 15_000);

  it('changes to Send for approval when the server refuses to record it', async () => {
    const { pending, fixture, comp, ap, el } = await render(false);
    expect(el.querySelector('button[type=submit]')?.textContent).toContain('Record Payment');
    ap.paymentRun.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 409, error: { errors: ['This payment needs approval. Send it for approval.'] },
    })));
    pending.isRequired.mockReturnValue(of(true));
    comp.submit();
    fixture.detectChanges();
    expect(el.textContent).toContain('This payment needs approval. Send it for approval.');
    expect(el.querySelector('button[type=submit]')?.textContent).toContain('Send for approval');
  });
});
