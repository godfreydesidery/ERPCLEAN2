/**
 * CashierExceptionsReportComponent (G-29) — behaviour specs.
 *
 *  1. Opens on the month to date and runs; never calls the API without POS.CASHUP.VIEW.
 *  2. Per-cashier lines and events reach the DOM; the type picker narrows the events.
 *  3. The cashier picker is filled from the report's own cashier list.
 *  4. Export sends the same filter and the summary/events choice; hidden without REPORT.EXPORT.
 */
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { CashierExceptionsReportComponent } from './cashier-exceptions-report.component';
import { CashierExceptionsService } from './cashier-exceptions.service';
import { CashierExceptionRowDto, CashierExceptionsReportDto } from './models/cashier-exceptions.model';
import { ReportFilterOptionsService, firstOfMonthIso, todayIso } from './report-filter-options.service';

const ZERO_ROW: CashierExceptionRowDto = {
  cashierUid: null, cashierName: null,
  voidCount: 0, voidAmount: 0, returnCount: 0, returnAmount: 0,
  discountCount: 0, discountAmount: 0, compCount: 0, compAmount: 0,
  paidOutCount: 0, paidOutAmount: 0, overCount: 0, overAmount: 0,
  shortCount: 0, shortAmount: 0, kitchenVoids: 0,
};

const FIXTURE: CashierExceptionsReportDto = {
  company: {
    name: 'Test Bar', legalName: null, addressLine1: null, addressLine2: null,
    city: null, region: null, country: null, contactPhone: null, contactEmail: null,
    taxId: null, vrn: null,
  },
  fromDate: '2026-12-01',
  toDate: '2026-12-22',
  branchName: null,
  cashierName: null,
  rows: [
    { ...ZERO_ROW, cashierUid: 'U1', cashierName: 'Asha', voidCount: 1, voidAmount: 11800,
      shortCount: 1, shortAmount: 3000 },
  ],
  totals: { ...ZERO_ROW, voidCount: 1, voidAmount: 11800, shortCount: 1, shortAmount: 3000 },
  events: [
    { at: '2026-12-20T18:00:00Z', type: 'TILL_SHORT', cashierName: 'Asha', branchName: 'Main',
      reference: 'S-1', amount: 3000, quantity: null, reason: null, actorName: null,
      authorisedBy: null },
    { at: '2026-12-20T09:00:00Z', type: 'VOID_SALE', cashierName: 'Asha', branchName: 'Main',
      reference: 'INV-9', amount: 11800, quantity: null, reason: 'Wrong item',
      actorName: 'Baraka', authorisedBy: null },
  ],
  eventLimit: 2000,
  eventsTruncated: false,
  cashiers: [{ uid: 'U1', name: 'Asha' }],
  generatedAt: '2026-12-22T08:00:00Z',
};

function makeBed(permissions: string[]) {
  const report = vi.fn(() => of(FIXTURE));
  const exportSpy = vi.fn(() => of(new Blob(['x'])));
  TestBed.configureTestingModule({
    imports: [CashierExceptionsReportComponent],
    providers: [
      provideRouter([]),
      { provide: CashierExceptionsService, useValue: { report, export: exportSpy } },
      { provide: ReportFilterOptionsService, useValue: { branchOptions: vi.fn(() => of([])) } },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: vi.fn((code: string) => permissions.includes(code)),
          user: signal({ isRoot: false }),
        },
      },
    ],
  });
  const fixture = TestBed.createComponent(CashierExceptionsReportComponent);
  fixture.detectChanges();
  return { fixture, report, exportSpy, comp: fixture.componentInstance };
}

describe('CashierExceptionsReportComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('never calls the API without POS.CASHUP.VIEW', () => {
    const { report, fixture } = makeBed(['POS.SESSION.VIEW']);
    expect(report).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain("You don't have permission");
  });

  it('opens on the month to date and renders cashiers, events and the picker', () => {
    const { report, fixture, comp } = makeBed(['POS.CASHUP.VIEW']);
    expect(report).toHaveBeenCalledWith({
      fromDate: firstOfMonthIso(), toDate: todayIso(), branchUid: null, cashierUid: null,
    });
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(el.textContent).toContain('Asha');
    expect(el.textContent).toContain('11,800.00');
    expect(el.textContent).toContain('Wrong item');
    expect(el.textContent).toContain('Items taken out of a basket before payment are not');
    expect(comp.cashierOptions()).toEqual([{ uid: 'U1', label: 'Asha' }]);
    expect(el.textContent).not.toContain('Events Excel');
  });

  it('narrows the events by type on screen', () => {
    const { comp } = makeBed(['POS.CASHUP.VIEW']);
    expect(comp.visibleEvents()).toHaveLength(2);
    comp.typeFilter.set('VOID_SALE');
    expect(comp.visibleEvents()).toHaveLength(1);
    expect(comp.visibleEvents()[0].reference).toBe('INV-9');
  });

  it('exports the event list with the same filter when REPORT.EXPORT is held', () => {
    const { fixture, exportSpy, comp } = makeBed(['POS.CASHUP.VIEW', 'REPORT.EXPORT']);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Events Excel');
    comp.cashierUid.set('U1');
    comp.export('XLSX', true);
    expect(exportSpy).toHaveBeenCalledWith(
      { fromDate: firstOfMonthIso(), toDate: todayIso(), branchUid: null, cashierUid: 'U1' },
      'XLSX',
      true,
    );
  });
});
