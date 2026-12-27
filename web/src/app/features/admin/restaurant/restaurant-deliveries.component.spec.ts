import { TestBed } from '@angular/core/testing';
import { assertA11y } from '../../../../testing/a11y.helper';
import { DeliveryStatus, RestaurantOrderDto } from './models/restaurant.model';
import { RestaurantDeliveriesComponent } from './restaurant-deliveries.component';
import { answer, screenBed, textOf } from './service-screens.testing';

function order(uid: string, status: DeliveryStatus, over: Partial<RestaurantOrderDto> = {}): RestaurantOrderDto {
  return {
    id: '1', uid, branchId: '2', orderNumber: `ORD-${uid}`, orderType: 'DELIVERY', status: 'BILLED',
    tableUid: null, tableName: null, guestCount: null, customerId: null, openedBy: '5', openedByName: 'Asha',
    customerName: 'Neema', openedAt: '2026-12-26T10:00:00Z', billedAt: null, billedTotalAmount: null,
    billPrintCount: 0, paidAt: null, salesInvoiceUid: null, cancelledAt: null, cancelReason: null, notes: null,
    pendingLineCount: 0, lines: [],
    delivery: {
      phone: '0700000000', address: 'Plot 4', feeAmount: 3000, riderUid: null, riderName: null, status,
      sentOutAt: null, deliveredAt: null, returnedAt: null, returnReason: null,
    },
    ...over,
  };
}
const RIDER = { uid: 'R1', name: 'Juma', phone: null, status: 'ACTIVE' };

function open() {
  const http = screenBed(['RESTAURANT.ORDER.MANAGE']);
  const fixture = TestBed.createComponent(RestaurantDeliveriesComponent);
  fixture.detectChanges();
  const reload = () => {
    answer(http, '/restaurant/riders/owing', [{ riderUid: 'R1', riderName: 'Juma', orders: 2, amount: 45000 }]);
    answer(http, '/restaurant/riders', [RIDER]);
    return answer(http, '/restaurant/deliveries', [
      order('A', 'PREPARING'),
      order('B', 'OUT'),
      order('C', 'OUT', { status: 'CANCELLED' }),
      order('D', 'DELIVERED'),
    ]);
  };
  const first = reload();
  fixture.detectChanges();
  return { http, fixture, c: fixture.componentInstance, reload, first };
}

describe('RestaurantDeliveriesComponent (ADR-0085 C-4)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('asks for unpaid deliveries first and shows what riders owe', async () => {
    const { fixture, first } = open();
    expect(first.params.keys()).toEqual(['branchUid']);
    const text = textOf(fixture);
    expect(text).toContain('45,000');
    expect(text).toContain('Plot 4');
    expect(text).toContain('Order cancelled');
    const buttons = [...(fixture.nativeElement as HTMLElement).querySelectorAll('td button')].map((b) => b.getAttribute('aria-label'));
    expect(buttons).toEqual(['Send out ORD-A', 'ORD-B was delivered', 'ORD-B came back', 'ORD-D came back']);
    await assertA11y(fixture);
  }, 20_000);

  it('sends out with a rider, marks delivered, and asks why one came back', async () => {
    const { http, fixture, c, reload } = open();
    c.start(order('A', 'PREPARING'), 'out');
    fixture.detectChanges();
    await assertA11y(fixture);
    c.confirm();
    expect(c.error()).toBe('Choose the rider.');
    c.chosenRider.set('R1');
    c.confirm();
    expect(answer(http, '/restaurant/orders/uid/A/delivery/out', {}, 'POST').body).toEqual({ riderUid: 'R1' });
    reload();

    c.delivered(order('B', 'OUT'));
    answer(http, '/restaurant/orders/uid/B/delivery/delivered', {}, 'POST');
    reload();

    c.start(order('B', 'OUT'), 'returned');
    c.confirm();
    expect(c.error()).toContain('came back');
    c.reason.set('Nobody home');
    c.confirm();
    expect(answer(http, '/restaurant/orders/uid/B/delivery/returned', {}, 'POST').body).toEqual({ reason: 'Nobody home' });
  }, 20_000);
});
