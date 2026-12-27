import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SessionStore } from '../../../core/auth/session.store';
import { BranchService } from '../branch/branch.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { PosTillHealthDto } from './models/pos.model';
import { PosTillHealthComponent, QUIET_AFTER_MS } from './pos-till-health.component';

const now = Date.now();
const iso = (msAgo: number) => new Date(now - msAgo).toISOString();

function till(over: Partial<PosTillHealthDto>): PosTillHealthDto {
  return {
    tillUid: 'T1', code: 'T1', name: 'Till 1', status: 'ACTIVE', mobile: false, offlineAllowed: true,
    shiftOpen: false, openSessionUid: null, openCashierName: null, openSince: null,
    lastSaleAt: null, lastShiftOpenedAt: null, lastShiftClosedAt: null, lastSyncAt: null,
    lastOfflineAt: null, openReviewCount: 0, heldCount: 0, lastContactAt: null,
    ...over,
  };
}

const BRANCHES = [
  { uid: 'B1', id: '20', name: 'Main', code: 'M', status: 'ACTIVE' },
  { uid: 'B2', id: '21', name: 'Arusha', code: 'A', status: 'ACTIVE' },
];

function setup(canReview = true) {
  TestBed.configureTestingModule({
    imports: [PosTillHealthComponent],
    providers: [
      provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1' })) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([{ uid: 'CO1', id: '10', name: 'Co' }])) } },
      { provide: BranchService, useValue: { list: vi.fn(() => of(BRANCHES)) } },
      { provide: SessionStore, useValue: {
        hasPermission: vi.fn((p: string) => p === 'POS.TILL.VIEW' || (canReview && p === 'POS.OFFLINE.REVIEW')),
        isAuthenticated: signal(true), user: signal(null), permissions: signal([]), activeBranchUid: signal(null),
      } },
    ],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(PosTillHealthComponent);
  fixture.detectChanges();
  return { http, fixture, el: fixture.nativeElement as HTMLElement };
}

function flushBranch(http: HttpTestingController, branchId: string, rows: PosTillHealthDto[]) {
  http.expectOne((r) => r.url.endsWith('/pos/till-health')
      && r.params.get('companyId') === '10' && r.params.get('branchId') === branchId).flush(rows);
}

describe('PosTillHealthComponent (G-54)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('reads every branch and lists their tills with shift, contact and waiting work', () => {
    const { http, fixture, el } = setup();
    flushBranch(http, '20', [till({
      shiftOpen: true, openCashierName: 'Asha', openSince: iso(3_600_000),
      lastSaleAt: iso(5 * 60_000), lastContactAt: iso(5 * 60_000), lastSyncAt: iso(26 * 3_600_000),
      openReviewCount: 3, heldCount: 1,
    })]);
    flushBranch(http, '21', [till({ tillUid: 'T9', name: 'Arusha Till', mobile: true })]);
    fixture.detectChanges();

    const text = el.textContent ?? '';
    expect(text).toContain('2 tills · 1 on shift · 3 offline sales waiting for review');
    expect(text).toContain('Asha');
    expect(text).toContain('5 min ago');
    expect(text).toContain('26 h ago');
    expect(text).toContain('1 held');
    expect(text).toContain('Arusha');
    expect(text).toContain('Phone');
    expect(text).toContain('Never');
    expect(el.querySelector('a[href="/admin/pos/offline-review"]')?.textContent?.trim()).toBe('3');
    http.verify();
  });

  it('adds up review counts that arrive as text (W5)', () => {
    const { http, fixture, el } = setup();
    flushBranch(http, '20', [till({ openReviewCount: '0' }), till({ tillUid: 'T2', openReviewCount: '2' })]);
    flushBranch(http, '21', [till({ tillUid: 'T9', openReviewCount: '1' })]);
    fixture.detectChanges();
    expect(el.textContent).toContain('· 3 offline sales waiting for review');
  });

  it('flags an open shift that has gone quiet', () => {
    const { http, fixture, el } = setup();
    flushBranch(http, '20', [till({
      shiftOpen: true, openSince: iso(QUIET_AFTER_MS * 3), lastContactAt: iso(QUIET_AFTER_MS + 60_000),
    })]);
    flushBranch(http, '21', []);
    fixture.detectChanges();

    expect(el.textContent).toContain('On shift but quiet');
    http.verify();
  });

  it('one branch reads one branch, and the count is plain text without POS.OFFLINE.REVIEW', () => {
    const { http, fixture, el } = setup(false);
    flushBranch(http, '20', []);
    flushBranch(http, '21', []);
    fixture.componentInstance.onBranchChange('21');
    flushBranch(http, '21', [till({ openReviewCount: 2 })]);
    fixture.detectChanges();

    expect(el.querySelector('a[href="/admin/pos/offline-review"]')).toBeNull();
    expect(el.querySelectorAll('th').length).toBe(6); // no Branch column for one branch
    http.verify();
  });

  it('says so when the caller may not view tills', () => {
    const { http, fixture, el } = setup();
    http.expectOne((r) => r.params.get('branchId') === '20')
        .flush({ errors: ['Forbidden'] }, { status: 403, statusText: 'Forbidden' });
    http.match((r) => r.params.get('branchId') === '21');
    fixture.detectChanges();

    expect(el.textContent).toContain("You don't have permission to view POS tills.");
  });

  it('has no serious accessibility violations', async () => {
    const { http, fixture } = setup();
    flushBranch(http, '20', [till({ shiftOpen: true, openSince: iso(QUIET_AFTER_MS * 2), openReviewCount: 1, heldCount: 1 })]);
    flushBranch(http, '21', []);
    fixture.detectChanges();
    await assertA11y(fixture);
  });
});
