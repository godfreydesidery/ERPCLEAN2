import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthUser } from '../../core/auth/auth.model';
import { SessionStore } from '../../core/auth/session.store';
import { SubscriptionSummary } from '../../features/admin/platform/subscription.model';
import { ShellComponent } from './shell.component';

/** ADR-0085 menu entries: by permission, and gone when the plan has no restaurant module. */

const USER: AuthUser = {
  uid: '01HZZZZZZZZZZZZZZZZZZZZZZZ', username: 'cook', displayName: 'Asha', isRoot: false,
  activeCompanyUid: '01HAAAAAAAAAAAAAAAAAAAAAAA', activeBranchUid: '01HBBBBBBBBBBBBBBBBBBBBBBB', hasBranch: true,
};
const LOCKED = {
  lockedModules: [{ code: 'RESTAURANT', name: 'Restaurant', availableOn: 'Restaurant add-on', prefixes: ['RESTAURANT.'], codes: [], exceptions: [] }],
} as unknown as SubscriptionSummary;

function restaurantRoutes(permissions: string[], subscription: SubscriptionSummary | null = null): string[] {
  const session = TestBed.inject(SessionStore);
  session.setSession('access-token', 'refresh-token', USER);
  session.setPermissions(permissions);
  session.setSubscription(subscription);
  const fixture = TestBed.createComponent(ShellComponent);
  fixture.detectChanges();
  return fixture.componentInstance
    .nav()
    .flatMap((g) => g.items.map((i) => i.route))
    .filter((r) => /\/(sold-out|bookings|deliveries|batches|waste|service-reports)$/.test(r))
    .map((r) => r.replace('/admin/restaurant/', ''));
}

describe('ShellComponent restaurant menu (ADR-0085)', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ShellComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    TestBed.inject(SessionStore).clear();
  });
  afterEach(() => TestBed.inject(SessionStore).clear());

  it('gives the kitchen sold out, batches and waste', () => {
    expect(restaurantRoutes(['RESTAURANT.KITCHEN.MANAGE', 'STOCK.WRITEOFF.CREATE'])).toEqual(['sold-out', 'batches', 'waste']);
  });

  it('gives an order taker sold out, bookings and deliveries', () => {
    expect(restaurantRoutes(['RESTAURANT.ORDER.MANAGE'])).toEqual(['sold-out', 'bookings', 'deliveries']);
  });

  it('hides them all when the plan has no restaurant', () => {
    const codes = ['STOCK.WRITEOFF.CREATE', 'SALES.INVOICE.VIEW'];
    expect(restaurantRoutes(codes)).toEqual(['batches', 'waste', 'service-reports']);
    TestBed.inject(SessionStore).clear();
    expect(restaurantRoutes(codes, LOCKED)).toEqual([]);
  });
});
