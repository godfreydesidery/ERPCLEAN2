/**
 * FinalPayPanelComponent (G-39) — suggestions load with the HR answers, confirmation sends only
 * the ticked lines with their pay component and amount, and the screen follows the endpoint codes.
 */
import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { describe, it, expect, vi } from 'vitest';
import { AlertService } from '../../../../core/feedback/alert.service';
import { SessionStore } from '../../../../core/auth/session.store';
import { HrPayrollService } from '../hr-payroll.service';
import { FinalPayPanelComponent } from './final-pay-panel.component';
import type { FinalPayDto, FinalPayLineDto, PayComponentDto } from '../models/hr-payroll.model';

function line(kind: FinalPayLineDto['kind'], label: string, amount: number, applicable = true): FinalPayLineDto {
  return {
    kind, label, applicable, days: 28, dailyRate: 32876.71, amount,
    basis: `${label} basis`, confirmedAmount: null, confirmedPayComponent: null,
  };
}

function makeFinalPay(overrides: Partial<FinalPayDto> = {}): FinalPayDto {
  return {
    employeeUid: 'emp-1', employeeNumber: 'EMP-22', employeeName: 'Asha Juma',
    hireDate: '2020-03-01', terminationDate: '2024-06-12', terminationReason: 'Redundancy',
    monthlyBasic: 1000000, currency: 'TZS', completedYears: 4,
    noticeServed: false, resigned: false, misconduct: false,
    finalPeriod: '2024-06', finalRunNumber: null, finalRunStatus: null, canConfirm: true,
    outstandingLoanTotal: 500000,
    lines: [
      line('NOTICE_PAY', 'Notice pay', 920548),
      line('LEAVE_ENCASHMENT', 'Leave encashment', 226364),
      line('SEVERANCE', 'Severance pay', 920548),
    ],
    notes: ['Loans: 500,000.00 is still owed.'],
    ...overrides,
  };
}

const components: PayComponentDto[] = [
  { id: '8', uid: 'pc-sev', companyId: '10', code: 'SEV', name: 'Severance pay', kind: 'EARNING',
    basis: 'FIXED', glAccountId: '99', taxable: false, pensionable: false, active: true },
  { id: '9', uid: 'pc-ded', companyId: '10', code: 'SACCO', name: 'Sacco', kind: 'DEDUCTION',
    basis: 'FIXED', glAccountId: '99', taxable: false, pensionable: false, active: true },
];

function makeBed(perms: string[] = ['HR.PAYROLL.VIEW', 'HR.PAYROLL.RUN', 'HR.PAYCOMPONENT.MANAGE'],
                 svc: Partial<Record<string, ReturnType<typeof vi.fn>>> = {}) {
  const hr = {
    getFinalPay: vi.fn(() => of(makeFinalPay())),
    confirmFinalPay: vi.fn(() => of(makeFinalPay())),
    listPayComponents: vi.fn(() => of(components)),
    ...svc,
  };
  TestBed.configureTestingModule({
    imports: [FinalPayPanelComponent],
    providers: [
      { provide: HrPayrollService, useValue: hr },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      { provide: SessionStore, useValue: { hasPermission: vi.fn((p: string) => perms.includes(p)) } },
    ],
  });
  const fixture = TestBed.createComponent(FinalPayPanelComponent);
  fixture.componentRef.setInput('employeeUid', 'emp-1');
  fixture.componentRef.setInput('companyId', '10');
  fixture.detectChanges();
  return { fixture, comp: fixture.componentInstance, hr };
}

describe('FinalPayPanelComponent (G-39)', () => {
  it('loads the suggestions and offers only fixed earning components', () => {
    const { fixture, comp, hr } = makeBed();
    expect(hr.getFinalPay).toHaveBeenCalledWith('emp-1', { noticeServed: false, resigned: false, misconduct: false });
    expect(comp.drafts().map((d) => d.line.kind)).toEqual(['NOTICE_PAY', 'LEAVE_ENCASHMENT', 'SEVERANCE']);
    expect(comp.earningComponents().map((c) => c.uid)).toEqual(['pc-sev']);
    fixture.detectChanges();
    const html = (fixture.nativeElement as HTMLElement).innerHTML;
    expect(html).toContain('Severance pay basis');
    expect(html).toContain('Confirm final pay');
  });

  it('reloads with the HR answers when a box is ticked', () => {
    const { comp, hr } = makeBed();
    comp.setFlag('resigned', true);
    expect(hr.getFinalPay).toHaveBeenLastCalledWith('emp-1', { noticeServed: false, resigned: true, misconduct: false });
  });

  it('confirms only the ticked lines, with component and edited amount', () => {
    const { comp, hr } = makeBed();
    comp.updateDraft('SEVERANCE', { include: true, payComponentUid: 'pc-sev', amount: '900000' });
    comp.confirm();
    expect(hr.confirmFinalPay).toHaveBeenCalledWith('emp-1', {
      noticeServed: false, resigned: false, misconduct: false,
      lines: [{ kind: 'SEVERANCE', payComponentUid: 'pc-sev', amount: '900000' }],
    });
  });

  it('refuses to confirm a ticked line without a pay component', () => {
    const { comp, hr } = makeBed();
    comp.updateDraft('NOTICE_PAY', { include: true });
    comp.confirm();
    expect(hr.confirmFinalPay).not.toHaveBeenCalled();
    expect(comp.saveError()).toContain('notice pay');
  });

  it('shows the server message when the final payroll is already posted', () => {
    const { comp } = makeBed(undefined, {
      confirmFinalPay: vi.fn(() => throwError(() => new HttpErrorResponse({ status: 409, error: {
        errors: ['The payroll for June 2024 is already posted, so final-pay lines can no longer be added to it.'] } }))),
    });
    comp.updateDraft('SEVERANCE', { include: true, payComponentUid: 'pc-sev' });
    comp.confirm();
    expect(comp.saveError()).toContain('already posted');
  });

  it('view-only users see the suggestions but no confirm controls', () => {
    const { fixture, hr } = makeBed(['HR.PAYROLL.VIEW']);
    expect(hr.listPayComponents).not.toHaveBeenCalled();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).innerHTML).not.toContain('Confirm final pay');
  });

  it('renders nothing without the payroll-view code', () => {
    const { fixture, hr } = makeBed([]);
    expect(hr.getFinalPay).not.toHaveBeenCalled();
    expect((fixture.nativeElement as HTMLElement).textContent?.trim()).toBe('');
  });
});
