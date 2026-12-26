import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthUser } from '../../core/auth/auth.model';
import { SessionStore } from '../../core/auth/session.store';
import { ShellComponent } from './shell.component';

/** ADR-0087 menu entries: by permission only. */

const USER: AuthUser = {
  uid: '01HZZZZZZZZZZZZZZZZZZZZZZZ', username: 'dispenser', displayName: 'Asha', isRoot: false,
  activeCompanyUid: '01HAAAAAAAAAAAAAAAAAAAAAAA', activeBranchUid: '01HBBBBBBBBBBBBBBBBBBBBBBB', hasBranch: true,
};

function pharmacyRoutes(permissions: string[]): string[] {
  const session = TestBed.inject(SessionStore);
  session.setSession('access-token', 'refresh-token', USER);
  session.setPermissions(permissions);
  const fixture = TestBed.createComponent(ShellComponent);
  fixture.detectChanges();
  return fixture.componentInstance
    .nav()
    .flatMap((g) => g.items.map((i) => i.route))
    .filter((r) => r.startsWith('/admin/pharmacy/'))
    .map((r) => r.replace('/admin/pharmacy/', ''));
}

describe('ShellComponent pharmacy menu (ADR-0087)', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ShellComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    TestBed.inject(SessionStore).clear();
  });
  afterEach(() => TestBed.inject(SessionStore).clear());

  it('gives a dispenser prescriptions, patients and the sales to check', () => {
    expect(pharmacyRoutes(['PHARMACY.PRESCRIPTION.VIEW'])).toEqual(['prescriptions', 'patients', 'sales-to-check']);
  });

  it('adds the controlled register for who may read it', () => {
    expect(pharmacyRoutes(['PHARMACY.CONTROLLED.VIEW'])).toEqual(['controlled-register']);
  });

  it('shows a cashier no pharmacy menu', () => {
    expect(pharmacyRoutes(['POS.SALE.CREATE'])).toEqual([]);
  });
});
