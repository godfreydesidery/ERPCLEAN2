/**
 * Shared fixtures and test bed for the G-60 planning screen specs (branch comparison, cash
 * forecast, management pack). Not a spec itself.
 */
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { AuthService } from '../../../core/auth/auth.service';
import { SessionStore } from '../../../core/auth/session.store';
import { BranchService } from '../branch/branch.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { BranchComparisonDto, CashForecastDto } from './models/planning.model';
import { StatementHeaderDto } from './models/reporting.model';
import { PlanningReportsService } from './planning-reports.service';

export const STUB_COMPANY = { uid: 'CO1', id: '10', name: 'Main Co' };

export const MY_BRANCHES = [
  {
    id: '11', uid: 'UB1', userUid: 'U1', branchUid: 'BR-ARU', branchCode: 'ARU',
    branchName: 'Arusha', companyUid: 'CO1', isDefault: true, assignedAt: '2026-01-01T00:00:00Z',
  },
];

export function header(overrides: Partial<StatementHeaderDto> = {}): StatementHeaderDto {
  return {
    companyId: '10', companyName: 'Main Co', currency: 'TZS',
    periodLabel: '2026-11-01 – 2026-11-30', comparativeLabel: '',
    fromDate: '2026-11-01', toDate: '2026-11-30', asAtDate: null,
    generatedAt: '2026-12-23T08:00:00Z', branchUid: null, branchLabel: 'All branches',
    ...overrides,
  };
}

export function comparison(): BranchComparisonDto {
  return {
    header: header(),
    columns: [
      {
        branchUid: 'BR-ARU', branchCode: 'ARU', branchName: 'Arusha', unallocated: false,
        revenue: 1000, costOfSales: 400, grossProfit: 600, grossMarginPct: 60,
        operatingExpenses: 100, netProfit: 500, revenueSharePct: 100,
      },
      {
        branchUid: null, branchCode: null, branchName: 'Company-level (no branch)', unallocated: true,
        revenue: 0, costOfSales: 0, grossProfit: 0, grossMarginPct: null,
        operatingExpenses: 150, netProfit: -150, revenueSharePct: 0,
      },
    ],
    total: {
      branchUid: null, branchCode: null, branchName: 'Total', unallocated: false,
      revenue: 1000, costOfSales: 400, grossProfit: 600, grossMarginPct: 60,
      operatingExpenses: 250, netProfit: 350, revenueSharePct: 100,
    },
    notes: ['Nothing is shared out between branches.'],
  };
}

export function forecast(overrides: Partial<CashForecastDto> = {}): CashForecastDto {
  return {
    header: header({ periodLabel: '2026-12-23 – 2027-01-05' }),
    estimate: true,
    startDate: '2026-12-23',
    weeks: 2,
    openingCash: 1000,
    weekRows: [
      {
        weekNo: 1, fromDate: '2026-12-23', toDate: '2026-12-29', openingBalance: 1000,
        customerReceipts: 700, standingOrderReceipts: 0, supplierPayments: 0, payrollPayments: 1000,
        netFlow: -300, closingBalance: 700,
      },
      {
        weekNo: 2, fromDate: '2026-12-30', toDate: '2027-01-05', openingBalance: 700,
        customerReceipts: 0, standingOrderReceipts: 50, supplierPayments: 400, payrollPayments: 0,
        netFlow: -350, closingBalance: 350,
      },
    ],
    totalReceipts: 750,
    totalPayments: 1400,
    closingCash: 350,
    lowestClosing: 350,
    lowestWeekEnd: '2027-01-05',
    inputs: [
      { key: 'AR_DUE', label: 'Customer invoices falling due', amount: 700, itemCount: 2, included: true, basis: 'By due date.' },
      { key: 'AR_DISPUTED', label: 'Customer invoices in dispute', amount: 999, itemCount: 1, included: false, basis: 'Not counted on.' },
    ],
    notIncluded: ['VAT, PAYE, NSSF, SDL, WCF and other tax or statutory payments.'],
    ...overrides,
  };
}

export interface PlanningBed {
  comparisonSpy: ReturnType<typeof vi.fn>;
  forecastSpy: ReturnType<typeof vi.fn>;
  exportComparisonSpy: ReturnType<typeof vi.fn>;
  exportForecastSpy: ReturnType<typeof vi.fn>;
  exportPackSpy: ReturnType<typeof vi.fn>;
}

export function makePlanningBed(
  component: unknown,
  opts: {
    hasPermission?: (code: string) => boolean;
    comparisonSpy?: ReturnType<typeof vi.fn>;
    forecastSpy?: ReturnType<typeof vi.fn>;
    exportPackSpy?: ReturnType<typeof vi.fn>;
  } = {},
): PlanningBed {
  const bed: PlanningBed = {
    comparisonSpy: opts.comparisonSpy ?? vi.fn(() => of(comparison())),
    forecastSpy: opts.forecastSpy ?? vi.fn(() => of(forecast())),
    exportComparisonSpy: vi.fn(() => of(new Blob(['x']))),
    exportForecastSpy: vi.fn(() => of(new Blob(['x']))),
    exportPackSpy: opts.exportPackSpy ?? vi.fn(() => of(new Blob(['x']))),
  };
  TestBed.configureTestingModule({
    imports: [component as never],
    providers: [
      provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
      {
        provide: PlanningReportsService,
        useValue: {
          branchComparison: bed.comparisonSpy,
          exportBranchComparison: bed.exportComparisonSpy,
          cashForecast: bed.forecastSpy,
          exportCashForecast: bed.exportForecastSpy,
          exportManagementPack: bed.exportPackSpy,
        },
      },
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1' })) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([STUB_COMPANY])) } },
      { provide: BranchService, useValue: { list: vi.fn(() => of([])) } },
      { provide: AuthService, useValue: { myBranches: vi.fn(() => of(MY_BRANCHES)) } },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: vi.fn(opts.hasPermission ?? (() => true)),
          isAuthenticated: signal(true),
          user: signal({ isRoot: false }),
          permissions: signal([]),
          activeBranchUid: signal(null),
        },
      },
    ],
  });
  return bed;
}
