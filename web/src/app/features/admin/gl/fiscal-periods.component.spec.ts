/**
 * FiscalPeriodsComponent spec — the advisory pre-close checklist (G-32 / INT-G26 / F-05).
 *  1. "Close" runs the checklist and shows its warnings; nothing is closed yet.
 *  2. The close stays allowed with warnings: confirming closes the period.
 *  3. A checklist that cannot be loaded still lets the period be closed.
 */
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { FiscalPeriodsComponent } from './fiscal-periods.component';
import { GlService } from './gl.service';
import type { FiscalPeriodDto, PeriodCloseCheckDto } from './models/gl.model';

const PERIOD = {
  id: '40', uid: 'P11', companyId: '10', fiscalYearId: '7', periodNo: 11,
  startDate: '2026-11-01', endDate: '2026-11-30', status: 'OPEN', closedAt: null,
} as unknown as FiscalPeriodDto;

const CHECK: PeriodCloseCheckDto = {
  periodUid: 'P11', startDate: '2026-11-01', endDate: '2026-11-30', warnings: 2,
  items: [
    { code: 'POSTING_EXCEPTIONS', severity: 'WARNING', message: '4 automatic posting(s) failed.', count: 4 },
    { code: 'POS_SESSIONS_UNRECONCILED', severity: 'WARNING', message: '3 till session(s) are not reconciled yet.', count: 3 },
    { code: 'VAT_RETURN', severity: 'OK', message: 'The VAT return for this period is filed.', count: 0 },
  ],
};

function makeBed(checkResult: () => unknown = () => of(CHECK)) {
  const checkSpy = vi.fn(checkResult);
  const closeSpy = vi.fn(() => of({ ...PERIOD, status: 'CLOSED' }));
  const confirmSpy = vi.fn(() => Promise.resolve(true));
  TestBed.configureTestingModule({
    imports: [FiscalPeriodsComponent],
    providers: [
      provideHttpClient(), provideHttpClientTesting(),
      {
        provide: GlService,
        useValue: {
          listPeriods: vi.fn(() => of([PERIOD])),
          listFiscalYears: vi.fn(() => of([])),
          getCloseCheck: checkSpy,
          closePeriod: closeSpy,
        },
      },
      { provide: ConfirmService, useValue: { confirm: confirmSpy } },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1', id: '1', name: 'Acme' })) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([{ uid: 'CO1', id: '10', name: 'Main Co' }])) } },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: vi.fn(() => true),
          isAuthenticated: signal(true), user: signal(null), permissions: signal([]), activeBranchUid: signal(null),
        },
      },
    ],
  });
  return { checkSpy, closeSpy, confirmSpy };
}

describe('FiscalPeriodsComponent — pre-close checklist', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('runs the checklist on Close and shows the warnings without closing', () => {
    const { checkSpy, closeSpy } = makeBed();
    const fixture = TestBed.createComponent(FiscalPeriodsComponent);
    fixture.detectChanges();
    fixture.componentInstance.closePeriod(PERIOD);
    fixture.detectChanges();
    expect(checkSpy).toHaveBeenCalledWith('P11');
    expect(closeSpy).not.toHaveBeenCalled();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('2 warnings');
    expect(text).toContain('3 till session(s) are not reconciled yet.');
  });

  it('still allows the close with warnings, naming them in the confirmation', async () => {
    const { closeSpy, confirmSpy } = makeBed();
    const fixture = TestBed.createComponent(FiscalPeriodsComponent);
    fixture.detectChanges();
    const c = fixture.componentInstance;
    c.closePeriod(PERIOD);
    await c.confirmClose();
    expect(confirmSpy).toHaveBeenCalledWith(expect.objectContaining({
      message: expect.stringContaining('2 warnings'),
    }));
    expect(closeSpy).toHaveBeenCalledWith('P11');
    expect(c.closeCheckTarget()).toBeNull();
  });

  it('lets the period be closed when the checklist cannot be loaded', async () => {
    const { closeSpy } = makeBed(() => throwError(() => new Error('boom')));
    const fixture = TestBed.createComponent(FiscalPeriodsComponent);
    fixture.detectChanges();
    const c = fixture.componentInstance;
    c.closePeriod(PERIOD);
    fixture.detectChanges();
    expect(c.closeCheckState()).toBe('error');
    await c.confirmClose();
    expect(closeSpy).toHaveBeenCalledWith('P11');
  });
});
