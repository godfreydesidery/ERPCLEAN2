/** Shared fixtures for the Session Report specs. */
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { BranchService } from '../branch/branch.service';
import { PosService } from '../pos/pos.service';
import { ReportFilterOptionsService } from '../reporting/report-filter-options.service';
import { SessionReport, SessionSearchRow } from './models/session-report.model';
import { SessionReportService } from './session-report.service';

export const ROW: SessionSearchRow = {
  uid: 'S1', sessionNumber: 'POS-0042', status: 'RECONCILED', branchName: 'Cafe',
  tillName: 'Counter 1', cashierName: 'Farida', openedAt: '2026-12-02T05:00:00Z',
  closedAt: '2026-12-02T19:00:00Z', salesAmount: 118000, salesCount: 2,
};

export function report(overrides: Partial<SessionReport> = {}): SessionReport {
  return {
    sessionUid: 'S1', sessionNumber: 'POS-0042', status: 'RECONCILED', branchName: 'Cafe',
    tillName: 'Counter 1', cashierName: 'Farida', openedAt: '2026-12-02T05:00:00Z',
    closedAt: '2026-12-02T19:00:00Z', reconciledAt: '2026-12-02T19:05:00Z', provisional: false,
    zRead: {
      openingFloatAmount: 50000, totalSalesAmount: 118000, cashTenderAmount: 100000,
      totalPayoutsNetAmount: 2000, expectedCashAmount: 148000, countedCashAmount: 148000,
      varianceAmount: 0, invoiceCount: 2,
      tenderSubtotals: [
        { tenderType: 'CASH', amount: 100000 },
        { tenderType: 'MOBILE_MONEY', amount: 18000 },
      ],
      payoutSubtotals: [
        { payoutType: 'REFUND', amount: 0, count: 0 },
        { payoutType: 'PAID_OUT', amount: 2000, count: 1 },
      ],
      breakdown: {
        grossSalesAmount: 120000, discountAmount: 2000, netSalesAmount: 118000, vatAmount: 18000,
        transactionCount: 2,
        categories: [{ name: 'Drinks', amount: 118000, count: 2 }],
        departments: [{ name: 'Bar', amount: 118000, count: 2 }],
        teamMembers: [{ name: 'Jenifer', amount: 118000, count: 2 }],
        voidCount: 1, voidAmount: 11800, returnCount: 2, returnAmount: 1180,
      },
    },
    items: [
      { productCode: 'CAP', productName: 'Cappuccino', unitName: 'Cup', quantity: 2, amount: 16000 },
      { productCode: 'BRG', productName: 'Burger', unitName: 'Pcs', quantity: 4, amount: 102000 },
    ],
    waiters: [
      { name: 'Jenifer', amount: 118000, bills: 2, averageBill: 59000, guests: 3,
        complimentary: 5000, voidedItems: 1 },
    ],
    openBills: {
      asAt: '2026-12-02T19:00:00Z', count: 1, billedAmount: 51000,
      bills: [{ orderNumber: 'ORD-0009', table: 'T4', waiter: 'Jenifer',
        openedAt: '2026-12-02T15:00:00Z', state: 'BILLED', billedAmount: 51000 }],
    },
    ...overrides,
  };
}

export function sessionReportBed(
  permissions: string[],
  svc: Partial<Record<keyof SessionReportService, unknown>>,
  branches = [{ uid: 'B1', label: 'Cafe' }, { uid: 'B2', label: 'Airport' }],
) {
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: SessionReportService, useValue: svc },
      {
        provide: ReportFilterOptionsService,
        useValue: {
          company: vi.fn(() => of({ id: '10', uid: 'C1' })),
          branchOptions: vi.fn(() => of(branches)),
        },
      },
      { provide: BranchService, useValue: { list: vi.fn(() => of([{ uid: 'B1', id: '1' }, { uid: 'B2', id: '2' }])) } },
      { provide: PosService, useValue: { listTills: vi.fn(() => of([{ uid: 'T1', name: 'Counter 1' }])) } },
      { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
      {
        provide: SessionStore,
        useValue: {
          hasPermission: vi.fn((c: string) => permissions.includes(c)),
          user: signal(null),
          permissions: signal(permissions),
        },
      },
    ],
  });
}

export function stubSessionReportService(r: SessionReport = report()) {
  return {
    search: vi.fn(() => of({ rows: [ROW], meta: { page: 0, size: 20, totalElements: 1, totalPages: 1, hasNext: false } })),
    report: vi.fn(() => of(r)),
    export: vi.fn(() => of(new Blob(['x']))),
  };
}
