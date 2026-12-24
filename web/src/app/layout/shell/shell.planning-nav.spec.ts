import { describe, it, expect, beforeEach, afterEach } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { ShellComponent } from './shell.component';
import { SessionStore } from '../../core/auth/session.store';
import { AuthUser } from '../../core/auth/auth.model';

/**
 * Sidebar contract for the G-60 owner planning screens: each is linked, and each is gated on
 * exactly what its route guard and endpoint require — Branch Comparison on REPORT.PL.VIEW, Cash
 * Forecast on REPORT.CASHFLOW.VIEW, the Management Pack on REPORT.PL.VIEW + REPORT.BS.VIEW +
 * REPORT.EXPORT.
 */

const NON_ROOT_USER: AuthUser = {
  uid: '01HZZZZZZZZZZZZZZZZZZZZZZZ',
  username: 'owner',
  displayName: 'Bakari',
  isRoot: false,
  activeCompanyUid: '01HAAAAAAAAAAAAAAAAAAAAAAA',
  activeBranchUid: '01HBBBBBBBBBBBBBBBBBBBBBBB',
  hasBranch: true,
};

function routesFor(permissions: readonly string[]): string[] {
  const session = TestBed.inject(SessionStore);
  session.setSession('access-token', 'refresh-token', NON_ROOT_USER);
  session.setPermissions([...permissions]);
  const fixture = TestBed.createComponent(ShellComponent);
  fixture.detectChanges();
  return fixture.componentInstance.nav().flatMap((g) => g.items.map((i) => i.route));
}

describe('ShellComponent — owner planning nav (G-60)', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ShellComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    TestBed.inject(SessionStore).clear();
  });

  afterEach(() => TestBed.inject(SessionStore).clear());

  it('links Branch Comparison for a REPORT.PL.VIEW holder only', () => {
    expect(routesFor(['REPORT.PL.VIEW'])).toContain('/admin/reporting/branch-comparison');
    TestBed.inject(SessionStore).clear();
    expect(routesFor(['REPORT.BS.VIEW'])).not.toContain('/admin/reporting/branch-comparison');
  });

  it('links Cash Forecast for a REPORT.CASHFLOW.VIEW holder only', () => {
    expect(routesFor(['REPORT.CASHFLOW.VIEW'])).toContain('/admin/reporting/cash-forecast');
    TestBed.inject(SessionStore).clear();
    expect(routesFor(['REPORT.PL.VIEW'])).not.toContain('/admin/reporting/cash-forecast');
  });

  it('links the Management Pack only with both statements AND the export right', () => {
    expect(routesFor(['REPORT.PL.VIEW', 'REPORT.BS.VIEW', 'REPORT.EXPORT']))
      .toContain('/admin/reporting/management-pack');
    TestBed.inject(SessionStore).clear();
    expect(routesFor(['REPORT.PL.VIEW', 'REPORT.BS.VIEW']))
      .not.toContain('/admin/reporting/management-pack');
  });
});
