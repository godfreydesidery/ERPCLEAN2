/**
 * Test-only fixtures for the fulfilment list specs (imported by *.spec.ts only, never by app code).
 */
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { EnvironmentProviders, Provider, signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { SessionStore } from '../../../../core/auth/session.store';
import { ReportCompanyHeaderDto } from '../../models/report-company-header.model';
import { FulfilmentPickersService } from './fulfilment-pickers.service';
import { BackorderReportDto, DeliveredNotInvoicedDto } from './fulfilment-report.model';
import { FulfilmentReportService } from './fulfilment-report.service';

export const COMPANY: ReportCompanyHeaderDto = {
  name: 'Test Trading Ltd', legalName: null,
  addressLine1: 'Plot 1', addressLine2: null, city: 'Arusha', region: null, country: 'Tanzania',
  contactPhone: null, contactEmail: null, taxId: 'TIN-1', vrn: null,
};

export type FulfilmentServiceMock = {
  [K in keyof FulfilmentReportService]: ReturnType<typeof vi.fn>;
};

/** Every API method stubbed; each spec overrides the one it exercises. */
export function fulfilmentServiceMock(
  overrides: Partial<FulfilmentServiceMock> = {},
): FulfilmentServiceMock {
  return {
    deliveredNotInvoiced: vi.fn(),
    exportDeliveredNotInvoiced: vi.fn(() => of(new Blob())),
    backorders: vi.fn(),
    exportBackorders: vi.fn(() => of(new Blob())),
    ...overrides,
  } as FulfilmentServiceMock;
}

export function fulfilmentPickersMock() {
  return {
    branchOptions: vi.fn(() => of([{ uid: 'BR-A', label: 'Branch A', hint: 'A' }])),
    searchCustomers: vi.fn(() => of([])),
  };
}

export function providersFor(
  service: FulfilmentServiceMock,
  permissions: readonly string[],
): (Provider | EnvironmentProviders)[] {
  return [
    provideHttpClient(),
    provideHttpClientTesting(),
    provideRouter([]),
    { provide: FulfilmentReportService, useValue: service },
    { provide: FulfilmentPickersService, useValue: fulfilmentPickersMock() },
    {
      provide: SessionStore,
      useValue: {
        hasPermission: vi.fn((code: string) => permissions.includes(code)),
        isAuthenticated: signal(true),
        user: signal(null),
        permissions: signal([...permissions]),
        activeBranchUid: signal(null),
      },
    },
  ];
}

export function deliveredNotInvoicedDto(
  overrides: Partial<DeliveredNotInvoicedDto> = {},
): DeliveredNotInvoicedDto {
  return {
    company: COMPANY,
    fromDate: null,
    toDate: null,
    branchName: null,
    customerName: null,
    rows: [
      {
        deliveryNumber: 'DN-0001', deliveryUid: 'DN-UID-1', deliveryDate: '2026-12-18',
        orderNumber: 'SO-0001', orderUid: 'SO-UID-1',
        customerCode: 'C1', customerName: 'Duka la Mama',
        branchName: 'Branch A', productCode: 'W1', productName: 'Widget', unitLabel: 'pcs',
        deliveredQty: 6, invoicedQty: 2, returnedQty: 0, uninvoicedQty: 4, ageDays: 4,
      },
    ],
    deliveries: 1,
    generatedAt: '2026-12-22T08:00:00Z',
    ...overrides,
  };
}

export function backorderDto(overrides: Partial<BackorderReportDto> = {}): BackorderReportDto {
  return {
    company: COMPANY,
    branchName: null,
    customerName: null,
    rows: [
      {
        orderNumber: 'SO-0001', orderUid: 'SO-UID-1', orderDate: '2026-12-12',
        requestedDate: '2026-12-15', status: 'PARTIALLY_FULFILLED',
        customerCode: 'C1', customerName: 'Duka la Mama', branchName: 'Branch A',
        productCode: 'W1', productName: 'Widget', unitLabel: 'pcs',
        orderedQty: 10, deliveredQty: 6, outstandingQty: 4, onHandQty: 2, ageDays: 10,
      },
      {
        orderNumber: 'SO-0002', orderUid: 'SO-UID-2', orderDate: '2026-12-20',
        requestedDate: null, status: 'CONFIRMED',
        customerCode: 'C2', customerName: 'Hoteli Bora', branchName: 'Branch A',
        productCode: 'G1', productName: 'Gadget', unitLabel: 'pcs',
        orderedQty: 3, deliveredQty: 0, outstandingQty: 3, onHandQty: null, ageDays: 2,
      },
    ],
    orders: 2,
    generatedAt: '2026-12-22T08:00:00Z',
    ...overrides,
  };
}
