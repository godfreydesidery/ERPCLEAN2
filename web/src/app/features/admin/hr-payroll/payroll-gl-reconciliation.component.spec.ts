import { describe, it, expect, afterEach, vi } from 'vitest';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { HrPayrollService } from './hr-payroll.service';
import { PayrollGlReconciliationComponent } from './payroll-gl-reconciliation.component';
import type { PayrollGlReconciliationDto } from './models/payroll-gl-reconciliation.model';
import { assertA11y } from '../../../../testing/a11y.helper';

const PAYROLL_RECON: PayrollGlReconciliationDto = {
  companyId: '10',
  fromDate: '2026-11-01',
  toDate: '2026-11-30',
  currency: 'TZS',
  runs: [
    {
      runUid: 'RUN1', runNumber: 'PR-00001', periodYear: 2026, periodMonth: 11,
      payDate: '2026-11-30', status: 'POSTED', employeeCount: 2,
      grossTotal: 1000000, payeTotal: 100000, nssfEmployeeTotal: 100000, nssfEmployerTotal: 100000,
      wcfTotal: 5000, sdlTotal: 35000, heslbTotal: 0, deductionTotal: 0, netTotal: 800000,
      glEntryUid: 'JE1', journalCount: 1,
      lines: [
        { components: 'GROSS_PAY', label: 'Gross pay (salary expense)', side: 'DEBIT',
          accountId: '61', accountCode: '6100', accountName: 'Salaries',
          payrollAmount: 1000000, glAmount: 1000000, difference: 0 },
        { components: 'PAYE', label: 'PAYE payable', side: 'CREDIT',
          accountId: '25', accountCode: '2500', accountName: 'PAYE payable',
          payrollAmount: 100000, glAmount: 90000, difference: 10000 },
        { components: 'SDL', label: 'SDL payable', side: 'CREDIT',
          accountId: null, accountCode: null, accountName: null,
          payrollAmount: 35000, glAmount: 0, difference: 35000 },
      ],
      totalDifference: 45000, reconciled: false,
      note: 'Some payroll amounts have no GL account set up, so they could not be posted.',
    },
  ],
  runsWithDifferences: 1,
  pendingRunCount: 1,
  liabilities: [
    { components: 'PAYE', label: 'PAYE payable', accountId: '25', accountCode: '2500',
      accountName: 'PAYE payable', openingBalance: 50000, payrollPostings: 90000,
      otherMovements: -50000, closingBalance: 90000 },
  ],
  generatedAt: '2026-12-01T08:00:00Z',
};

function makeBed(get: ReturnType<typeof vi.fn>, perms: string[] = ['HR.PAYROLL.VIEW', 'GL.VIEW']) {
  TestBed.configureTestingModule({
    imports: [PayrollGlReconciliationComponent],
    providers: [
      provideRouter([]),
      { provide: HrPayrollService, useValue: { getPayrollGlReconciliation: get } },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: vi.fn((c: string) => perms.includes(c)),
          isAuthenticated: signal(true),
          user: signal(null),
          permissions: signal([]),
          activeBranchUid: signal(null),
        },
      },
    ],
  });
}

describe('PayrollGlReconciliationComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('runs for the chosen pay-date range and shows each run with its differences', () => {
    const get = vi.fn(() => of(PAYROLL_RECON));
    makeBed(get);
    const fixture = TestBed.createComponent(PayrollGlReconciliationComponent);
    fixture.componentInstance.fromDate.set('2026-11-01');
    fixture.componentInstance.toDate.set('2026-11-30');
    fixture.componentInstance.run();
    fixture.detectChanges();

    expect(get).toHaveBeenCalledWith('2026-11-01', '2026-11-30');
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('1 run(s) do not agree');
    expect(text).toContain('PR-00001');
    expect(text).toContain('Out by 45,000.00');
    expect(text).toContain('Not set up');
    expect(text).toContain('no GL account set up');
    expect(text).toContain('1 run(s) not posted yet are not listed');
    expect(text).toContain('Payroll liability accounts');
  });

  it('reads "Reconciled" when every run agrees', () => {
    makeBed(vi.fn(() => of({ ...PAYROLL_RECON, runs: [], runsWithDifferences: 0, pendingRunCount: 0 })));
    const fixture = TestBed.createComponent(PayrollGlReconciliationComponent);
    fixture.componentInstance.run();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Reconciled');
  });

  it('shows the server message on a 400', () => {
    makeBed(vi.fn(() => throwError(() => new HttpErrorResponse({
      status: 400, error: { errors: ['The end date cannot be before the start date.'] },
    }))));
    const fixture = TestBed.createComponent(PayrollGlReconciliationComponent);
    fixture.componentInstance.run();
    fixture.detectChanges();
    expect(fixture.componentInstance.state()).toBe('invalid');
    expect(fixture.nativeElement.textContent).toContain('The end date cannot be before the start date.');
  });

  it('needs GL.VIEW as well as HR.PAYROLL.VIEW', () => {
    const get = vi.fn(() => of(PAYROLL_RECON));
    makeBed(get, ['HR.PAYROLL.VIEW']);
    const fixture = TestBed.createComponent(PayrollGlReconciliationComponent);
    fixture.detectChanges();
    expect(fixture.componentInstance.canView()).toBe(false);
    expect(fixture.nativeElement.textContent).toContain("don't have permission");
  });

  it('has no axe violations empty and populated', async () => {
    makeBed(vi.fn(() => of(PAYROLL_RECON)));
    const fixture = TestBed.createComponent(PayrollGlReconciliationComponent);
    fixture.detectChanges();
    await assertA11y(fixture);
    fixture.componentInstance.run();
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
