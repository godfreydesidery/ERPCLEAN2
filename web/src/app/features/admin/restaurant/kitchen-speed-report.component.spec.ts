/**
 * KitchenSpeedReportComponent (RST-G27) — behaviour specs.
 *
 *  1. Opens on the month to date and runs; never calls the API without SALES.INVOICE.VIEW.
 *  2. Station and day rows reach the DOM with the untimed count; a dash when nothing was timed.
 *  3. Export needs REPORT.EXPORT and sends the same filter.
 */
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { ReportFilterOptionsService, firstOfMonthIso, todayIso } from '../reporting/report-filter-options.service';
import { KitchenSpeedReportComponent } from './kitchen-speed-report.component';
import { KitchenSpeedService } from './kitchen-speed.service';
import { KitchenSpeedDto } from './models/kitchen-speed.model';

const FIXTURE: KitchenSpeedDto = {
  company: {
    name: 'Test Cafe', legalName: null, addressLine1: null, addressLine2: null, city: null,
    region: null, country: null, contactPhone: null, contactEmail: null, taxId: null, vrn: null,
  },
  fromDate: '2026-12-01',
  toDate: '2026-12-22',
  branchName: null,
  stations: [
    { label: 'Bar', linesSent: 1, linesReady: 1, avgMinutes: 4, medianMinutes: 4, maxMinutes: 4 },
    { label: 'Kitchen', linesSent: 4, linesReady: 3, avgMinutes: 30, medianMinutes: 20, maxMinutes: 60 },
    { label: 'Grill', linesSent: 2, linesReady: 0, avgMinutes: null, medianMinutes: null, maxMinutes: null },
  ],
  days: [
    { label: '2026-12-20', linesSent: 7, linesReady: 4, avgMinutes: 23.5, medianMinutes: 15, maxMinutes: 60 },
  ],
  total: { label: 'TOTAL', linesSent: 7, linesReady: 4, avgMinutes: 23.5, medianMinutes: 15, maxMinutes: 60 },
  generatedAt: '2026-12-22T08:00:00Z',
};

function makeBed(permissions: string[]) {
  const report = vi.fn(() => of(FIXTURE));
  const exportSpy = vi.fn(() => of(new Blob(['x'])));
  TestBed.configureTestingModule({
    imports: [KitchenSpeedReportComponent],
    providers: [
      { provide: KitchenSpeedService, useValue: { report, export: exportSpy } },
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
  const fixture = TestBed.createComponent(KitchenSpeedReportComponent);
  fixture.detectChanges();
  return { fixture, report, exportSpy, comp: fixture.componentInstance };
}

describe('KitchenSpeedReportComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('never calls the API without SALES.INVOICE.VIEW', () => {
    const { report, fixture } = makeBed(['RESTAURANT.ORDER.MANAGE']);
    expect(report).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain("You don't have permission");
  });

  it('opens on the month to date and renders stations and days', () => {
    const { report, fixture } = makeBed(['SALES.INVOICE.VIEW']);
    expect(report).toHaveBeenCalledWith({
      fromDate: firstOfMonthIso(), toDate: todayIso(), branchUid: null,
    });
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    const kitchen = Array.from(el.querySelectorAll('tbody tr')).find((tr) =>
      tr.textContent?.includes('Kitchen'),
    ) as HTMLElement;
    expect(kitchen.textContent).toContain('30');
    expect(kitchen.textContent).toContain('60');
    const grill = Array.from(el.querySelectorAll('tbody tr')).find((tr) =>
      tr.textContent?.includes('Grill'),
    ) as HTMLElement;
    expect(grill.textContent).toContain('—');
    expect(el.textContent).toContain('2026-12-20');
    expect(el.textContent).toContain('23.5');
    expect(el.textContent).not.toContain('Export Excel');
  });

  it('exports with the same filter when REPORT.EXPORT is held', () => {
    const { fixture, exportSpy, comp } = makeBed(['SALES.INVOICE.VIEW', 'REPORT.EXPORT']);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Export Excel');
    comp.export('PDF');
    expect(exportSpy).toHaveBeenCalledWith(
      { fromDate: firstOfMonthIso(), toDate: todayIso(), branchUid: null },
      'PDF',
    );
  });
});
