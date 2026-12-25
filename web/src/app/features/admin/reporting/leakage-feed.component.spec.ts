/**
 * LeakageFeedComponent (G-29) — behaviour specs.
 *
 *  1. Opens on the month to date and runs; never calls the API without POS.CASHUP.VIEW.
 *  2. Totals per type and the events reach the DOM; a price change reads "was → now".
 *  3. A type chip re-runs the feed for that type on the server; pressing it again clears it.
 *  4. Export sends the same filter; hidden without REPORT.EXPORT.
 */
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { LeakageFeedComponent } from './leakage-feed.component';
import { LeakageFeedService } from './leakage-feed.service';
import { LeakageFeedDto } from './models/leakage-feed.model';
import { ReportFilterOptionsService, firstOfMonthIso, todayIso } from './report-filter-options.service';

const FIXTURE: LeakageFeedDto = {
  company: {
    name: 'Test Bar', legalName: null, addressLine1: null, addressLine2: null,
    city: null, region: null, country: null, contactPhone: null, contactEmail: null,
    taxId: null, vrn: null,
  },
  fromDate: '2026-12-01',
  toDate: '2026-12-22',
  scope: 'All branches',
  type: null,
  totals: [
    { type: 'VOID_SALE', count: 1, amount: 11800 },
    { type: 'PRICE_CHANGE', count: 1, amount: null },
    { type: 'STOCK_WRITE_OFF', count: 1, amount: 4500 },
  ],
  events: [
    { at: '2026-12-21T10:00:00Z', type: 'STOCK_WRITE_OFF', personName: 'Juma', branchName: 'Main',
      reference: 'B1 Beer', amount: 4500, previousAmount: null, quantity: 3,
      reason: 'DAMAGE: Dropped crate', actorName: null, authorisedBy: null },
    { at: '2026-12-21T09:00:00Z', type: 'PRICE_CHANGE', personName: 'Asha',
      branchName: 'All branches', reference: 'B1 Beer - Retail', amount: 800,
      previousAmount: 1000, quantity: null, reason: null, actorName: null, authorisedBy: null },
    { at: '2026-12-20T09:00:00Z', type: 'VOID_SALE', personName: 'Asha', branchName: 'Main',
      reference: 'INV-9', amount: 11800, previousAmount: null, quantity: null,
      reason: 'Wrong item', actorName: 'Baraka', authorisedBy: null },
  ],
  eventLimit: 2000,
  eventsTruncated: false,
  generatedAt: '2026-12-22T08:00:00Z',
};

function makeBed(permissions: string[]) {
  const feed = vi.fn(() => of(FIXTURE));
  const exportSpy = vi.fn(() => of(new Blob(['x'])));
  TestBed.configureTestingModule({
    imports: [LeakageFeedComponent],
    providers: [
      provideRouter([]),
      { provide: LeakageFeedService, useValue: { feed, export: exportSpy } },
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
  const fixture = TestBed.createComponent(LeakageFeedComponent);
  fixture.detectChanges();
  return { fixture, feed, exportSpy, comp: fixture.componentInstance };
}

describe('LeakageFeedComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('never calls the API without POS.CASHUP.VIEW', () => {
    const { feed, fixture } = makeBed(['POS.SESSION.VIEW']);
    expect(feed).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain("You don't have permission");
  });

  it('opens on the month to date and renders totals and events newest first', () => {
    const { feed, fixture } = makeBed(['POS.CASHUP.VIEW']);
    expect(feed).toHaveBeenCalledWith({
      fromDate: firstOfMonthIso(), toDate: todayIso(), branchUid: null, type: null,
    });
    fixture.detectChanges();
    const text: string = fixture.nativeElement.textContent;
    expect(text).toContain('Voided sale: 1');
    expect(text).toContain('Stock written off: 1');
    expect(text).toContain('DAMAGE: Dropped crate');
    expect(text).toContain('1,000.00 →');
    expect(text).toContain('800.00');
    expect(text).toContain('Baraka');
    expect(text).not.toContain('Excel');
  });

  it('a type chip runs the feed for that type, and pressing it again clears it', () => {
    const { feed, comp } = makeBed(['POS.CASHUP.VIEW']);
    comp.showType('PRICE_CHANGE');
    expect(feed).toHaveBeenLastCalledWith(
      expect.objectContaining({ type: 'PRICE_CHANGE' }));
    comp.showType('PRICE_CHANGE');
    expect(feed).toHaveBeenLastCalledWith(expect.objectContaining({ type: null }));
  });

  it('exports with the same filter when REPORT.EXPORT is held', () => {
    const { fixture, exportSpy, comp } = makeBed(['POS.CASHUP.VIEW', 'REPORT.EXPORT']);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Excel');
    comp.typeFilter.set('COST_CHANGE');
    comp.export('XLSX');
    expect(exportSpy).toHaveBeenCalledWith(
      { fromDate: firstOfMonthIso(), toDate: todayIso(), branchUid: null, type: 'COST_CHANGE' },
      'XLSX',
    );
  });
});
