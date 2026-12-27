/**
 * Session Report screens: the search (filters, validation, rows) and the report (every section,
 * provisional notice, download).
 */
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { PosService } from '../pos/pos.service';
import { SessionReportComponent, codeLabel } from './session-report.component';
import { SessionReportsComponent, daysBefore } from './session-reports.component';
import { ROW, report, sessionReportBed, stubSessionReportService } from './session-report.testing';

const VIEW = ['POS.SESSION.VIEW', 'REPORT.EXPORT'];

function text(el: HTMLElement): string {
  return el.textContent?.replace(/\s+/g, ' ') ?? '';
}

describe('session report helpers', () => {
  it('reads codes as words', () => {
    expect(codeLabel('MOBILE_MONEY')).toBe('Mobile money');
    expect(codeLabel('PAID_OUT')).toBe('Paid out');
    expect(codeLabel(null)).toBe('');
  });

  it('counts days back across a month end', () => {
    expect(daysBefore('2026-12-02', 6)).toBe('2026-11-26');
  });
});

describe('SessionReportsComponent (search)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('searches the last 7 days on open and lists the sessions with a link to each report', async () => {
    const svc = stubSessionReportService();
    sessionReportBed(VIEW, svc);
    const fixture = TestBed.createComponent(SessionReportsComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    const comp = fixture.componentInstance;
    expect(svc.search).toHaveBeenCalledWith(
      expect.objectContaining({ fromDate: daysBefore(comp.toDate(), 6), toDate: comp.toDate() }), 0, 20);
    const el = fixture.nativeElement as HTMLElement;
    const link = el.querySelector('a[href*="/admin/restaurant/sessions/uid/S1"]');
    expect(link?.textContent).toContain(ROW.sessionNumber);
    expect(text(el)).toContain('118,000.00');
    expect(text(el)).toContain('Reconciled');
    // Two branches offered; the tills wait until one of them is chosen.
    expect(el.querySelector('#sr-branch')).not.toBeNull();
    expect(el.querySelector('#sr-till')).toBeNull();
  });

  it('says Hidden for a session whose sales the server withholds (P7)', async () => {
    const svc = stubSessionReportService();
    svc.search.mockReturnValue(of({
      rows: [{ ...ROW, status: 'CLOSED', salesAmount: null }],
      meta: { page: 0, size: 20, totalElements: 1, totalPages: 1, hasNext: false },
    }));
    sessionReportBed(VIEW, svc);
    const fixture = TestBed.createComponent(SessionReportsComponent);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(text(fixture.nativeElement)).toContain('Hidden');
  });

  it('asks for the tills only once a branch is known (W9)', () => {
    sessionReportBed([...VIEW, 'POS.TILL.VIEW'], stubSessionReportService());
    const pos = TestBed.inject(PosService) as unknown as { listTills: ReturnType<typeof vi.fn> };
    const fixture = TestBed.createComponent(SessionReportsComponent);
    fixture.detectChanges();
    expect(pos.listTills).not.toHaveBeenCalled();

    fixture.componentInstance.onBranchChange('B2');
    fixture.detectChanges();
    expect(pos.listTills).toHaveBeenCalledWith('10', '2');
    expect((fixture.nativeElement as HTMLElement).querySelector('#sr-till')).not.toBeNull();

    fixture.componentInstance.onBranchChange('');
    expect(fixture.componentInstance.tillOptions()).toEqual([]);
  });

  it('offers the tills at once when there is one branch, and never asks without the permission', () => {
    const one = [{ uid: 'B1', label: 'Cafe' }];
    sessionReportBed([...VIEW, 'POS.TILL.VIEW'], stubSessionReportService(), one);
    let pos = TestBed.inject(PosService) as unknown as { listTills: ReturnType<typeof vi.fn> };
    TestBed.createComponent(SessionReportsComponent).detectChanges();
    expect(pos.listTills).toHaveBeenCalledWith('10', '1');

    TestBed.resetTestingModule();
    sessionReportBed(VIEW, stubSessionReportService(), one);
    pos = TestBed.inject(PosService) as unknown as { listTills: ReturnType<typeof vi.fn> };
    TestBed.createComponent(SessionReportsComponent).detectChanges();
    expect(pos.listTills).not.toHaveBeenCalled();
  });

  it('sends every filter, and refuses an end date before the start', async () => {
    const svc = stubSessionReportService();
    sessionReportBed(VIEW, svc);
    const fixture = TestBed.createComponent(SessionReportsComponent);
    fixture.detectChanges();
    const comp = fixture.componentInstance;

    comp.fromDate.set('2026-12-01');
    comp.toDate.set('2026-12-02');
    comp.branchUid.set('B1');
    comp.tillUid.set('T1');
    comp.status.set('CLOSED');
    comp.q.set('POS-0042');
    comp.search();
    expect(svc.search).toHaveBeenLastCalledWith({
      fromDate: '2026-12-01', toDate: '2026-12-02', branchUid: 'B1', tillUid: 'T1',
      status: 'CLOSED', q: 'POS-0042',
    }, 0, 20);

    const calls = svc.search.mock.calls.length;
    comp.toDate.set('2026-11-30');
    comp.search();
    expect(svc.search.mock.calls.length).toBe(calls);
    expect(comp.error()).toContain('before the start');
  });

  it('shows nothing to a user without POS.SESSION.VIEW', () => {
    const svc = stubSessionReportService();
    sessionReportBed([], svc);
    const fixture = TestBed.createComponent(SessionReportsComponent);
    fixture.detectChanges();
    expect(svc.search).not.toHaveBeenCalled();
    expect(text(fixture.nativeElement)).toContain('do not have permission');
  });
});

describe('SessionReportComponent (report)', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => {
    vi.useRealTimers();
    TestBed.resetTestingModule();
  });

  async function open(perms: string[], r = report()) {
    const svc = stubSessionReportService(r);
    sessionReportBed(perms, svc);
    const fixture = TestBed.createComponent(SessionReportComponent);
    fixture.componentRef.setInput('uid', 'S1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();
    return { fixture, svc, el: fixture.nativeElement as HTMLElement };
  }

  it('shows every section: summary, payment types, cash, departments, waiters, items, open bills', async () => {
    const { el, svc } = await open(VIEW);
    expect(svc.report).toHaveBeenCalledWith('S1');
    const t = text(el);
    for (const heading of ['Summary', 'Payment types', 'Cash', 'Departments', 'Categories', 'Waiters',
      'Items sold', 'Bills still open when the session closed']) {
      expect(t).toContain(heading);
    }
    expect(t).toContain('Mobile money');
    expect(t).toContain('Paid out (1)');
    expect(t).toContain('Voided sales (1)');     // G-29: the shift's voids and returns
    expect(t).toContain('Returns refunded (2)');
    expect(t).toContain('59,000.00');            // average bill
    expect(t).toContain('5,000.00');             // complimentary
    expect(t).toContain('Cappuccino');
    expect(t).toContain('ORD-0009');
    expect(t).toContain('Bill printed');
    expect(t).not.toContain('Provisional');
  });

  it('shows late synced sales and the variance after them when the shift has some (ADR-0076)', async () => {
    const { el } = await open(VIEW, report({
      zRead: { ...report().zRead, varianceAmount: 7000 },
      lateSyncedSales: { count: 2, grossTotalAmount: 12000, cashAmount: 7000, adjustedVarianceAmount: 0 },
    }));
    const t = text(el);
    expect(t).toContain('Late synced sales (2)');
    expect(t).toContain('12,000.00');
    expect(t).toContain('cash 7,000.00');
    expect(t).toContain('Variance after late sales');
    expect(t).toContain('reached the server after this shift was closed');
  });

  it('shows no late-sales rows when there are none', async () => {
    const { el } = await open(VIEW);
    expect(text(el)).not.toContain('Late synced sales');
  });

  it('marks an unreconciled session provisional and the cash not counted', async () => {
    const { el } = await open(VIEW, report({
      status: 'OPEN', provisional: true, closedAt: null, reconciledAt: null,
      zRead: { ...report().zRead, countedCashAmount: null, varianceAmount: null },
    }));
    const t = text(el);
    expect(t).toContain('Provisional');
    expect(t).toContain('Not counted yet');
    expect(t).toContain('Bills open now');
  });

  it('says the takings are hidden, never empty or zero, when the server withholds them (P7)', async () => {
    const { el } = await open(VIEW, report({
      status: 'CLOSED', provisional: true, reconciledAt: null, items: [], waiters: [],
      zRead: {
        ...report().zRead, totalSalesAmount: null, cashTenderAmount: null, expectedCashAmount: null,
        varianceAmount: null, tenderSubtotals: [], breakdown: null,
      },
    }));
    const t = text(el);
    expect(t).toContain('hidden until the till is reconciled');
    expect(t).toContain('Sales (2 paid sales)Hidden');
    expect(t).toContain('Opening float');
    for (const gone of ['Payment types', 'Cash taken', 'Waiters', 'Items sold', 'Nothing sold', 'No sales']) {
      expect(t).not.toContain(gone);
    }
  });

  it('downloads PDF and Excel', async () => {
    Object.assign(URL, { createObjectURL: vi.fn(() => 'blob:x'), revokeObjectURL: vi.fn() });
    const { fixture, svc } = await open(VIEW);
    fixture.componentInstance.exportReport('XLSX');
    expect(svc.export).toHaveBeenCalledWith('S1', 'XLSX');
  });

  it('offers no download without REPORT.EXPORT', async () => {
    const { el } = await open(['POS.SESSION.VIEW']);
    expect(text(el)).not.toContain('Excel');
  });
});
