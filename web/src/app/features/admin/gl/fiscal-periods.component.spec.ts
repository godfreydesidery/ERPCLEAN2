/**
 * FiscalPeriodsComponent spec — period close controls (G-32, owner ruling 2026-12-23).
 *  Close:
 *   1. "Close" opens the dialog, runs the checklist and shows its warnings; nothing is closed yet.
 *   2. With warnings the close is blocked until "Close anyway" is ticked AND a reason is typed;
 *      then the override and the reason are sent.
 *   3. A clean checklist closes with no override.
 *   4. A checklist that cannot be loaded still lets the user try; the server's refusal is shown.
 *  Reopen:
 *   5. Needs a second person's username + password; they are sent with the reopen.
 *   6. A refusal is shown in the dialog and the password is cleared.
 *   7. Root may reopen without a second person.
 *  8. Both dialogs pass axe.
 */
import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { FiscalPeriodsComponent } from './fiscal-periods.component';
import { GlService } from './gl.service';
import type { FiscalPeriodDto, PeriodCloseCheckDto } from './models/gl.model';
import { assertA11y } from '../../../../testing/a11y.helper';

const PERIOD = {
  id: '40', uid: 'P11', companyId: '10', fiscalYearId: '7', periodNo: 11,
  startDate: '2026-11-01', endDate: '2026-11-30', status: 'OPEN', closedAt: null,
} as unknown as FiscalPeriodDto;

const CLOSED = { ...PERIOD, status: 'CLOSED' } as unknown as FiscalPeriodDto;

const CHECK: PeriodCloseCheckDto = {
  periodUid: 'P11', startDate: '2026-11-01', endDate: '2026-11-30', warnings: 2,
  items: [
    { code: 'POSTING_EXCEPTIONS', severity: 'WARNING', message: '4 automatic posting(s) failed.', count: 4 },
    { code: 'POS_SESSIONS_UNRECONCILED', severity: 'WARNING', message: '3 till session(s) are not reconciled yet.', count: 3 },
    { code: 'VAT_RETURN', severity: 'OK', message: 'The VAT return for this period is filed.', count: 0 },
  ],
};

const CLEAN: PeriodCloseCheckDto = {
  ...CHECK, warnings: 0,
  items: [{ code: 'VAT_RETURN', severity: 'OK', message: 'The VAT return for this period is filed.', count: 0 }],
};

function conflict(message: string): HttpErrorResponse {
  return new HttpErrorResponse({ status: 409, error: { errors: [message] } });
}

function makeBed(opts: {
  check?: () => unknown;
  close?: () => unknown;
  reopen?: () => unknown;
  root?: boolean;
} = {}) {
  const checkSpy = vi.fn(opts.check ?? (() => of(CHECK)));
  const closeSpy = vi.fn(opts.close ?? (() => of(CLOSED)));
  const reopenSpy = vi.fn(opts.reopen ?? (() => of(PERIOD)));
  TestBed.configureTestingModule({
    imports: [FiscalPeriodsComponent],
    providers: [
      provideHttpClient(), provideHttpClientTesting(),
      {
        provide: GlService,
        useValue: {
          listPeriods: vi.fn(() => of([PERIOD, { ...CLOSED, uid: 'P10', periodNo: 10 }])),
          listFiscalYears: vi.fn(() => of([])),
          getCloseCheck: checkSpy,
          closePeriod: closeSpy,
          reopenPeriod: reopenSpy,
        },
      },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1', id: '1', name: 'Acme' })) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([{ uid: 'CO1', id: '10', name: 'Main Co' }])) } },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: vi.fn(() => true),
          isAuthenticated: signal(true),
          user: signal(opts.root ? { isRoot: true } : { isRoot: false }),
          permissions: signal([]),
          activeBranchUid: signal(null),
        },
      },
    ],
  });
  const fixture = TestBed.createComponent(FiscalPeriodsComponent);
  fixture.detectChanges();
  return { fixture, c: fixture.componentInstance, checkSpy, closeSpy, reopenSpy };
}

const text = (el: HTMLElement) => el.textContent ?? '';

describe('FiscalPeriodsComponent — close is blocked by warnings unless "Close anyway" + reason', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('opens the dialog with the checklist and its warnings, without closing', () => {
    const { fixture, c, checkSpy, closeSpy } = makeBed();
    c.closePeriod(PERIOD);
    fixture.detectChanges();
    expect(checkSpy).toHaveBeenCalledWith('P11');
    expect(closeSpy).not.toHaveBeenCalled();
    const dialog = (fixture.nativeElement as HTMLElement).querySelector('[role="dialog"]') as HTMLElement;
    expect(dialog).toBeTruthy();
    expect(text(dialog)).toContain('2 warnings');
    expect(text(dialog)).toContain('3 till session(s) are not reconciled yet.');
    expect(dialog.querySelector('#closeAnyway')).toBeTruthy();
    expect(c.canSubmitClose()).toBe(false);
  });

  it('refuses to send the close until "Close anyway" is ticked and a reason is typed', () => {
    const { c, closeSpy } = makeBed();
    c.closePeriod(PERIOD);

    c.confirmClose();
    expect(closeSpy).not.toHaveBeenCalled();
    expect(c.closeError()).toContain('Close anyway');

    c.closeAnyway.set(true);
    expect(c.canSubmitClose()).toBe(false);
    c.confirmClose();
    expect(closeSpy).not.toHaveBeenCalled();
    expect(c.closeError()).toContain('reason');

    c.closeReason.set('  Auditor signed off  ');
    expect(c.canSubmitClose()).toBe(true);
    c.confirmClose();
    expect(closeSpy).toHaveBeenCalledWith('P11', { closeAnyway: true, reason: 'Auditor signed off' });
    expect(c.closeCheckTarget()).toBeNull();
  });

  it('closes a clean period with no override', () => {
    const { c, closeSpy } = makeBed({ check: () => of(CLEAN) });
    c.closePeriod(PERIOD);
    expect(c.closeNeedsOverride()).toBe(false);
    c.confirmClose();
    expect(closeSpy).toHaveBeenCalledWith('P11', {});
  });

  it('when the checklist cannot be loaded, lets the user try and shows the server refusal', () => {
    const { fixture, c, closeSpy } = makeBed({
      check: () => throwError(() => new Error('boom')),
      close: () => throwError(() => conflict('This period cannot be closed yet: 2 failed.')),
    });
    c.closePeriod(PERIOD);
    fixture.detectChanges();
    expect(c.closeCheckState()).toBe('error');
    expect(c.canSubmitClose()).toBe(true);
    c.confirmClose();
    expect(closeSpy).toHaveBeenCalledWith('P11', {});
    fixture.detectChanges();
    expect(c.closeCheckTarget()).not.toBeNull();
    expect(text(fixture.nativeElement)).toContain('This period cannot be closed yet: 2 failed.');
  });

  it('close dialog passes axe with the override open', async () => {
    const { fixture, c } = makeBed();
    c.closePeriod(PERIOD);
    c.closeAnyway.set(true);
    await assertA11y(fixture);
  });
});

describe('FiscalPeriodsComponent — reopen needs a second person', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('asks for the second person and sends their details with the reopen', () => {
    const { fixture, c, reopenSpy } = makeBed();
    c.reopenPeriod(CLOSED);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('label[for="reopenApproverUsername"]')).toBeTruthy();
    expect(el.querySelector('#reopenApproverPassword')?.getAttribute('type')).toBe('password');

    c.confirmReopen();
    expect(reopenSpy).not.toHaveBeenCalled();
    expect(c.reopenError()).toContain('second person');

    c.approverUsername.set(' fd ');
    c.approverPassword.set('S3cret!');
    c.confirmReopen();
    expect(reopenSpy).toHaveBeenCalledWith('P11', { approverUsername: 'fd', approverPassword: 'S3cret!' });
    expect(c.reopenTarget()).toBeNull();
    expect(c.approverPassword()).toBe('');
  });

  it('shows the refusal in the dialog and clears the password', () => {
    const msg = 'The person who closed this period cannot be the second person for reopening it.';
    const { fixture, c } = makeBed({ reopen: () => throwError(() => conflict(msg)) });
    c.reopenPeriod(CLOSED);
    c.approverUsername.set('closer');
    c.approverPassword.set('pw');
    c.confirmReopen();
    fixture.detectChanges();
    expect(c.reopenTarget()).not.toBeNull();
    expect(c.approverPassword()).toBe('');
    expect(text(fixture.nativeElement)).toContain(msg);
  });

  it('lets root reopen without a second person', () => {
    const { c, reopenSpy } = makeBed({ root: true });
    c.reopenPeriod(CLOSED);
    c.confirmReopen();
    expect(reopenSpy).toHaveBeenCalledWith('P11', {});
  });

  it('reopen dialog passes axe', async () => {
    const { fixture, c } = makeBed();
    c.reopenPeriod(CLOSED);
    await assertA11y(fixture);
  });
});
