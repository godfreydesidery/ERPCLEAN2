/**
 * PosSessionDetailComponent specs.
 *
 * 1. Numeric-input string-op crash class: payoutAmount and countedCash are bound to type="number"
 *    inputs. NumberValueAccessor stores a JS number in the signal; recordPayout() and
 *    closeSession() previously called .trim() on the raw number (crash) — they coerce first now.
 * 2. Shift report vs session status: the page used to call x-read unconditionally, which the
 *    server refuses (409) once a session is RECONCILED — so a manager who closed the shift saw an
 *    error and concluded the till figures were gone. A reconciled session must read z-read.
 *
 * The SessionStore stub is a NON-root manager holding only the POS permissions: root bypasses
 * every check server-side and would mask a gap.
 */
import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import type { PosSessionDto } from './models/pos.model';
import { PosService } from './pos.service';
import { PosSessionDetailComponent } from './pos-session-detail.component';

const stubSession: PosSessionDto = {
  id: '5', uid: 'SESS1', sessionNumber: 'POS-0001', companyId: '10',
  branchId: '2', branchName: 'Kilimanjaro',
  posTillId: '1', tillName: 'Counter 1',
  cashierId: '99', cashierName: 'Asha Mrema',
  status: 'OPEN', openedAt: '2025-01-01T08:00:00', closedAt: null, reconciledAt: null,
  openingFloatAmount: '100.00', countedCashAmount: null, expectedCashAmount: null,
  varianceAmount: null, varianceJournalId: null, notes: null,
};

const reconciledSession: PosSessionDto = {
  ...stubSession,
  status: 'RECONCILED',
  closedAt: '2025-01-01T18:00:00',
  reconciledAt: '2025-01-01T18:05:00',
  countedCashAmount: '740.00',
  expectedCashAmount: '750.00',
  varianceAmount: '-10.00',
};

const stubXRead = {
  sessionUid: 'SESS1',
  posTillId: '1', tillName: 'Counter 1',
  cashierId: '99', cashierName: 'Asha Mrema',
  branchId: '2', branchName: 'Kilimanjaro',
  openedAt: '2025-01-01T08:00:00',
  openingFloatAmount: '100.00', totalSalesAmount: '650.00', totalPayoutsNetAmount: '0.00',
  expectedCashAmount: '750.00', invoiceCount: 3,
};

const stubZRead = {
  ...stubXRead,
  closedAt: '2025-01-01T18:00:00', reconciledAt: '2025-01-01T18:05:00',
  totalSalesAmount: '900.00', countedCashAmount: '740.00', varianceAmount: '-10.00',
  varianceJournalId: null, invoiceCount: 4, notes: null,
};

/** A non-root manager: permissions come from the granted list, never from an isRoot bypass. */
function makeSessionStore(granted: string[] = ['POS.SESSION.VIEW', 'POS.SESSION.CLOSE', 'POS.SESSION.RECONCILE']) {
  return {
    hasPermission: vi.fn((code: string) => granted.includes(code)),
    isAuthenticated: signal(true),
    user: signal({ isRoot: false }),
    permissions: signal(granted),
    activeBranchUid: signal(null),
  };
}

function makeBed(session: PosSessionDto = stubSession, svcOverrides: Record<string, unknown> = {}) {
  const svc = {
    getSessionByUid: vi.fn(() => of(session)),
    xRead: vi.fn(() => of(stubXRead)),
    zRead: vi.fn(() => of(stubZRead)),
    listTopUps: vi.fn(() => of([])),
    tipBalances: vi.fn(() => of([] as unknown[])),
    recordPayout: vi.fn(() => of(undefined)),
    checkCount: vi.fn(() => of([] as unknown[])),
    closeSession: vi.fn(() => of({ ...session, status: 'CLOSED' })),
    reconcileSession: vi.fn(() => of(stubZRead)),
    ...svcOverrides,
  };

  TestBed.configureTestingModule({
    imports: [PosSessionDetailComponent],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: PosService, useValue: svc },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: SessionStore, useValue: makeSessionStore() },
    ],
  });
  return svc;
}

// ── recordPayout numeric coercion ─────────────────────────────────────────────

describe('PosSessionDetailComponent — recordPayout numeric amount', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('recordPayout() does not throw when payoutAmount holds a number (type="number")', async () => {
    const fixture = TestBed.createComponent(PosSessionDetailComponent);
    fixture.componentRef.setInput('uid', 'SESS1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    comp.payoutReason.set('Cash float top-up');
    // Simulate NumberValueAccessor storing a JS number.
    comp.payoutAmount.set(150 as unknown as string);

    expect(() => comp.recordPayout()).not.toThrow();
    const svc = TestBed.inject(PosService) as any;
    expect(svc.recordPayout).toHaveBeenCalledOnce();
    expect(svc.recordPayout.mock.calls[0][1].amount).toBe('150');
  });
});

// ── closeSession numeric coercion ─────────────────────────────────────────────

describe('PosSessionDetailComponent — closeSession numeric countedCash', () => {
  beforeEach(() => { vi.useFakeTimers(); makeBed(); });
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  it('closeSession() does not throw when countedCash holds a number (type="number")', async () => {
    const fixture = TestBed.createComponent(PosSessionDetailComponent);
    fixture.componentRef.setInput('uid', 'SESS1');
    const comp = fixture.componentInstance;
    await vi.runAllTimersAsync();

    // Simulate NumberValueAccessor storing a JS number.
    comp.countedCash.set(200 as unknown as string);

    expect(() => comp.closeSession()).not.toThrow();
    const svc = TestBed.inject(PosService) as any;
    expect(svc.closeSession).toHaveBeenCalledOnce();
    expect(svc.closeSession.mock.calls[0][1].countedCashAmount).toBe('200');
  });
});

// ── shift report follows the session status ───────────────────────────────────

describe('PosSessionDetailComponent — shift report matches the session status', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function renderFor(session: PosSessionDto, svcOverrides: Record<string, unknown> = {}) {
    const svc = makeBed(session, svcOverrides);
    const fixture = TestBed.createComponent(PosSessionDetailComponent);
    fixture.componentRef.setInput('uid', 'SESS1');
    await vi.runAllTimersAsync();
    await fixture.whenStable();
    fixture.detectChanges();
    return { svc, fixture, text: fixture.nativeElement.textContent as string };
  }

  it('a RECONCILED session reads z-read and never fires the x-read the server refuses', async () => {
    const { svc, text } = await renderFor(reconciledSession);

    expect(svc.zRead).toHaveBeenCalledWith('SESS1');
    expect(svc.xRead).not.toHaveBeenCalled();
    // The figures a manager came for survive the shift being closed and the till reset.
    expect(text).toContain('Z-Read');
    expect(text).not.toContain('X-Read');
    expect(text).toContain('900.00');
  });

  it('an OPEN session reads x-read and labels it as a mid-shift snapshot', async () => {
    const { svc, text } = await renderFor(stubSession);

    expect(svc.xRead).toHaveBeenCalledWith('SESS1');
    expect(svc.zRead).not.toHaveBeenCalled();
    expect(text).toContain('X-Read');
    expect(text).toContain('Mid-Shift Snapshot');
    expect(text).not.toContain('Z-Read');
  });

  it('shows tips owed, and tip and deposit payouts by name (ADR-0085)', async () => {
    const { fixture, text } = await renderFor(stubSession, {
      tipBalances: vi.fn(() => of([
        { waiterUid: 'W1', waiterName: 'Neema', unpaid: 4500 },
        { waiterUid: 'W2', waiterName: 'Juma', unpaid: 0 },
      ])),
      xRead: vi.fn(() => of({
        ...stubXRead, totalPayoutsNetAmount: '9000.00',
        tips: [{ tenderType: 'CASH', amount: 0, count: 0 }, { tenderType: 'MOBILE_MONEY', amount: 2500, count: 1 }],
        payoutSubtotals: [
          { payoutType: 'PAID_OUT', amount: 1000, count: 1 },
          { payoutType: 'TIP_PAYOUT', amount: 3000, count: 1 },
          { payoutType: 'DEPOSIT_REFUND', amount: 5000, count: 1 },
        ],
      })),
    });
    expect(text).toContain('Tips not paid out yet');
    expect(text).toContain('Neema');
    expect(text).not.toContain('Juma');
    expect(text).toContain('Tips paid to waiters');
    expect(text).toContain('Tips (Mobile money)');
    expect(text).not.toContain('Tips (Cash)');
    expect(text).toContain('Booking deposits given back');
    expect(text).not.toContain('TIP_PAYOUT');
    vi.useRealTimers();
    await assertA11y(fixture);
  }, 20_000);

  it('says the sales are hidden, never zero, to someone who counts blind (P7)', async () => {
    const { text } = await renderFor(stubSession, {
      xRead: vi.fn(() => of({ ...stubXRead, totalSalesAmount: null, expectedCashAmount: null })),
    });
    expect(text).toContain('Hidden. Shown to people who may reconcile the till.');
    expect(text).not.toContain('Expected Cash');
  });

  it('says nothing about tips where there is no restaurant', async () => {
    const { text } = await renderFor(stubSession, {
      tipBalances: vi.fn(() => throwError(() => new HttpErrorResponse({ status: 403 }))),
    });
    expect(text.toLowerCase()).not.toContain('tips');
  });

  it('a CLOSED session hides the mid-shift X-read panel and does not load it', async () => {
    const { svc, text } = await renderFor({ ...stubSession, status: 'CLOSED', closedAt: '2025-01-01T18:00:00' });

    expect(svc.xRead).not.toHaveBeenCalled();
    expect(svc.zRead).not.toHaveBeenCalled();
    expect(text).not.toContain('X-Read');
    expect(text).not.toContain('Live');
    expect(text).toContain('This shift is closed');
  });

  it('renders a friendly, detail-free message when the report cannot be loaded', async () => {
    const { text } = await renderFor(reconciledSession, {
      zRead: vi.fn(() =>
        throwError(() => new HttpErrorResponse({
          status: 403,
          statusText: 'Forbidden',
          error: { errors: ['Access denied: POS.SESSION.VIEW'] },
        })),
      ),
    });

    expect(text).toContain("We couldn't load this shift's figures");
    // Error-hygiene rule: no status code, no permission code, no exception text on screen.
    expect(text).not.toContain('403');
    expect(text).not.toContain('POS.SESSION.VIEW');
    expect(text).not.toContain('Forbidden');
  });
});

// ── UAT 2026-08: the shift has to be readable at a glance ─────────────────────
// The defect: the page carried cashierId "99", posTillId "1" and branchId "2" and no labels,
// so "whose shift, on which till, at which branch?" needed three cross-reference lookups.

describe('PosSessionDetailComponent — names the cashier, till and branch', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function render(session: PosSessionDto) {
    makeBed(session);
    const fixture = TestBed.createComponent(PosSessionDetailComponent);
    fixture.componentRef.setInput('uid', 'SESS1');
    await vi.runAllTimersAsync();
    await fixture.whenStable();
    fixture.detectChanges();
    const cards = fixture.nativeElement.querySelectorAll('.erp-card') as NodeListOf<HTMLElement>;
    return {
      text: fixture.nativeElement.textContent as string,
      // The Session Overview card — asserted on its own so the shift-report panel below it
      // (which is fed by its own X/Z-read stub) cannot satisfy an assertion by accident.
      overview: cards[0].textContent ?? '',
    };
  }

  it('shows the names on the session overview, not just the ids', async () => {
    const { overview } = await render(stubSession);

    expect(overview).toContain('Asha Mrema');
    expect(overview).toContain('Counter 1');
    expect(overview).toContain('Kilimanjaro');
  });

  it('names the shift on the Z-read, which is the document it is signed off on', async () => {
    const { text } = await render(reconciledSession);

    expect(text).toContain('Z-Read');
    expect(text).toContain('Asha Mrema');
    expect(text).toContain('Counter 1');
    expect(text).toContain('Kilimanjaro');
  });

  it('renders a dash, never a raw id, when a name could not be resolved', async () => {
    const { overview } = await render({
      ...stubSession,
      cashierName: null,
      tillName: null,
      branchName: null,
    });

    expect(overview).toContain('Cashier—');
    expect(overview).toContain('Till—');
    expect(overview).toContain('Branch—');
    // Never fall back to printing the internal id as a label.
    expect(overview).not.toContain('99');
    expect(overview).not.toContain('Asha Mrema');
  });

  it('shows late synced sales and the variance once their cash is explained (ADR-0076)', async () => {
    const { overview } = await render({
      ...reconciledSession,
      varianceAmount: '11800.00',
      lateSyncedSales: { count: 1, grossTotalAmount: 11800, cashAmount: 11800, adjustedVarianceAmount: 0 },
    });

    expect(overview).toContain('Late synced sales');
    expect(overview).toContain('11,800.00');
    expect(overview).toContain('Variance after late sales');
    expect(overview).toContain('posted into it');
  });

  it('shows no late-sales line when the shift has none', async () => {
    const { overview } = await render(reconciledSession);

    expect(overview).not.toContain('Late synced sales');
  });
});

// ── ADR-0084: counts at close, reason for the difference, no manual refund ────

describe('PosSessionDetailComponent — money controls (ADR-0084)', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function render(session: PosSessionDto) {
    const svc = makeBed(session);
    const fixture = TestBed.createComponent(PosSessionDetailComponent);
    fixture.componentRef.setInput('uid', 'SESS1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();
    return { svc, fixture, comp: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
  }

  const closed: PosSessionDto = {
    ...stubSession, status: 'CLOSED', closedAt: '2025-01-01T18:00:00',
    countedCashAmount: '740.00', expectedCashAmount: '2750.00', varianceAmount: '-2010.00',
    needsVarianceReason: true,
  };

  it('offers no refund as a payout and sends PAID_OUT', async () => {
    const { svc, fixture, comp, el } = await render(stubSession);
    comp.togglePayoutForm();
    fixture.detectChanges();
    expect(el.querySelector('#payoutForm select')).toBeNull();
    expect(el.textContent).toContain('use a sales return');
    comp.payoutAmount.set('50');
    comp.payoutReason.set('Ice');
    comp.recordPayout();
    expect(svc.recordPayout).toHaveBeenCalledWith('SESS1', { payoutType: 'PAID_OUT', amount: '50', reason: 'Ice' });
  });

  it('closes with a count per payment type, leaving out what was not counted', async () => {
    const { svc, comp } = await render(stubSession);
    comp.countedCash.set('740');
    comp.setOtherCount('CARD', 300);
    comp.closeSession();
    expect(svc.closeSession).toHaveBeenCalledWith('SESS1', {
      countedCashAmount: '740',
      notes: undefined,
      counts: [{ tenderType: 'CASH', amount: '740' }, { tenderType: 'CARD', amount: '300' }],
    });
  });

  it('works the cash out from notes and coins when the company asks for them', async () => {
    const { svc, fixture, comp, el } = await render({ ...stubSession, countByDenomination: true });
    comp.toggleCloseForm();
    fixture.detectChanges();
    expect(el.querySelector('#countedCashField')).toBeNull();
    expect(el.querySelector('#countNotesSwitch')).toBeNull();

    comp.closeSession();
    expect(svc.closeSession).not.toHaveBeenCalled();
    expect(comp.closeError()).toContain('Count the notes and coins');

    comp.setDenominationQty(10000, 2);
    comp.setDenominationQty(500, 3);
    comp.closeSession();
    expect(svc.closeSession.mock.calls[0]).toEqual(['SESS1', {
      countedCashAmount: '21500',
      notes: undefined,
      counts: [{
        tenderType: 'CASH', amount: '21500',
        denominations: [{ value: 10000, quantity: 2 }, { value: 500, quantity: 3 }],
      }],
    }] as never);
  });

  it('asks for a reason above the limit; notes will do as one', async () => {
    const { svc, fixture, comp, el } = await render(closed);
    expect(el.textContent).toContain('Closed, not yet confirmed');
    comp.toggleReconcileForm();
    fixture.detectChanges();
    expect(el.querySelector('#varianceReasonField')?.getAttribute('aria-required')).toBe('true');

    comp.reconcile();
    expect(svc.reconcileSession).not.toHaveBeenCalled();
    expect(comp.reconcileError()).toContain('reason');

    comp.varianceReason.set('Wrong change given');
    comp.reconcile();
    expect(svc.reconcileSession).toHaveBeenCalledWith('SESS1', { notes: undefined, varianceReason: 'Wrong change given' });
  });

  it('shows counted against system, and hides the system side from a blind counter', async () => {
    const seen = await render({
      ...closed, reconciledByName: 'Neema Juma',
      counts: [
        { tenderType: 'CASH', amount: 740, systemAmount: 750, denominations: [{ value: 500, quantity: 1 }] },
        { tenderType: 'MOBILE_MONEY', amount: 200, systemAmount: 200 },
      ],
    });
    expect(seen.el.textContent).toContain('Mobile money');
    expect(seen.el.textContent).toContain('-10.00');
    expect(seen.el.textContent).toContain('Neema Juma');
    TestBed.resetTestingModule();

    const blind = await render({ ...closed, counts: [{ tenderType: 'CASH', amount: 740 }] });
    expect(blind.el.textContent).toContain('Counted at close');
    expect(blind.el.textContent).not.toContain('Difference');
  });

  it('has no axe violations with the count and reconcile forms open', async () => {
    vi.useRealTimers();
    makeBed({ ...stubSession, countByDenomination: true, safeAccountName: 'Main safe' });
    const fixture = TestBed.createComponent(PosSessionDetailComponent);
    fixture.componentRef.setInput('uid', 'SESS1');
    await fixture.whenStable();
    fixture.componentInstance.toggleCloseForm();
    fixture.componentInstance.toggleReconcileForm();
    fixture.componentInstance.togglePayoutForm();
    await assertA11y(fixture);
  }, 15_000);
});

// ── Count warnings (ADR-0092) ─────────────────────────────────────────────────

describe('PosSessionDetailComponent — count warnings', () => {
  const warning = { code: 'OTHER_MONEY_IN_CASH', message: 'The cash is over by exactly the card sales.' };
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => { vi.useRealTimers(); TestBed.resetTestingModule(); });

  async function open(svc: Record<string, unknown>, session: PosSessionDto = stubSession) {
    const stub = makeBed(session, svc);
    const fixture = TestBed.createComponent(PosSessionDetailComponent);
    fixture.componentRef.setInput('uid', 'SESS1');
    await vi.runAllTimersAsync();
    fixture.detectChanges();
    return { stub, fixture, comp: fixture.componentInstance, el: fixture.nativeElement as HTMLElement };
  }

  it('warns first, closes when pressed again, and checks a changed count again', async () => {
    const { stub, fixture, comp, el } = await open({ checkCount: vi.fn(() => of([warning])) });
    comp.toggleCloseForm();
    comp.countedCash.set('300');
    comp.closeSession();
    fixture.detectChanges();
    expect(stub.closeSession).not.toHaveBeenCalled();
    expect(el.textContent).toContain(warning.message);
    expect(el.textContent).toContain('Close anyway');

    comp.countedCash.set('250');
    comp.closeSession();
    expect(stub.checkCount).toHaveBeenCalledTimes(2);
    expect(stub.closeSession).not.toHaveBeenCalled();
    comp.closeSession();
    expect(stub.closeSession).toHaveBeenCalledOnce();
  });

  it('closes when the check itself fails', async () => {
    const { stub, comp } = await open({ checkCount: vi.fn(() => throwError(() => new HttpErrorResponse({ status: 500 }))) });
    comp.countedCash.set('300');
    comp.closeSession();
    expect(stub.closeSession).toHaveBeenCalledOnce();
  });

  it('shows the warning to the person who reconciles', async () => {
    vi.useRealTimers();
    makeBed({ ...stubSession, status: 'CLOSED', countedCashAmount: '300', countWarnings: [warning] });
    const fixture = TestBed.createComponent(PosSessionDetailComponent);
    fixture.componentRef.setInput('uid', 'SESS1');
    await fixture.whenStable();
    fixture.componentInstance.toggleReconcileForm();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Check this count before you reconcile');
    expect(fixture.nativeElement.textContent).toContain(warning.message);
    await assertA11y(fixture);
  });
});
