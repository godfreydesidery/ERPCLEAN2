import { TestBed } from '@angular/core/testing';
import { assertA11y } from '../../../../testing/a11y.helper';
import { ReservationDto } from './models/restaurant-service.model';
import { RestaurantBookingsComponent } from './restaurant-bookings.component';
import { answer, confirmDialog, screenBed, textOf } from './service-screens.testing';

const TABLES = [
  { uid: 'T1', name: 'T1', status: 'ACTIVE' },
  { uid: 'T2', name: 'T2', status: 'ACTIVE' },
];
const BOOKING: ReservationDto = {
  uid: 'B1', number: 'RB-0001', guestName: 'Neema', guestPhone: '0700000000', partySize: 4,
  reservedFrom: '2026-12-26T16:00:00Z', reservedUntil: '2026-12-26T18:00:00Z',
  tables: [{ uid: 'T1', name: 'T1' }], note: 'Birthday', status: 'BOOKED', orderUid: null,
  depositHeld: 20000, currency: 'TZS',
  deposits: [{ uid: 'D1', entryType: 'TAKEN', tenderType: 'CASH', amount: 20000 }],
};

function open(bookings: ReservationDto[] = [BOOKING], extra: string[] = []) {
  const http = screenBed(['RESTAURANT.ORDER.MANAGE', ...extra]);
  const fixture = TestBed.createComponent(RestaurantBookingsComponent);
  fixture.detectChanges();
  const reload = () => {
    answer(http, '/restaurant/tables', TABLES);
    return answer(http, '/restaurant/reservations', bookings);
  };
  answer(http, '/restaurant/waiters', [{ uid: 'W1', name: 'Asha', username: 'asha' }]);
  const first = reload();
  fixture.detectChanges();
  return { http, fixture, c: fixture.componentInstance, reload, first };
}

describe('RestaurantBookingsComponent (ADR-0085 C-1)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('shows one day by time and by table, with the deposit', async () => {
    const { fixture, c, first } = open([BOOKING, { ...BOOKING, uid: 'B2', guestName: 'Juma', tables: [], deposits: [], depositHeld: 0 }]);
    expect(first.params.get('from')).toBe(c.day());
    expect(first.params.get('to')).toBe(c.day());
    const text = textOf(fixture);
    expect(text).toContain('Neema');
    expect(text).toContain('19:00');
    expect(text).toContain('20,000');
    expect(c.byTable().map((t) => [t.name, t.bookings.length])).toEqual([['T1', 1], ['No table yet', 1]]);
    expect(c.freeTables()).toBe(1);
    await assertA11y(fixture);
  }, 20_000);

  it('lists guests still to come first', () => {
    const { c } = open([
      { ...BOOKING, uid: 'B0', status: 'SEATED', reservedFrom: '2026-12-26T09:00:00Z' },
      BOOKING,
    ]);
    expect(c.byTime().map((b) => b.uid)).toEqual(['B1', 'B0']);
  });

  it('adds a booking that runs past midnight', async () => {
    const { http, fixture, c } = open([]);
    c.add();
    fixture.detectChanges();
    await assertA11y(fixture);
    c.save();
    expect(c.error()).toContain('name');
    c.guestName.set('Asha');
    c.date.set('2026-12-26');
    c.fromTime.set('22:00');
    c.untilTime.set('01:00');
    c.toggleTable('T2', true);
    c.save();
    expect(answer(http, '/restaurant/reservations', BOOKING, 'POST').body).toEqual({
      branchUid: 'BR1', guestName: 'Asha', guestPhone: null, partySize: 2,
      reservedFrom: '2026-12-26T19:00:00.000Z', reservedUntil: '2026-12-26T22:00:00.000Z',
      tableUids: ['T2'], note: null,
    });
    expect(c.formOpen()).toBe(false);
  }, 20_000);

  it('keeps the form open with the server’s message when the table is taken', () => {
    const { http, c } = open();
    c.edit(BOOKING);
    expect(c.fromTime()).toBe('19:00');
    c.save();
    http.expectOne('/api/v1/restaurant/reservations/uid/B1').flush(
      { errors: ['Table T1 is already booked at that time.'] },
      { status: 409, statusText: 'Conflict' },
    );
    expect(c.formOpen()).toBe(true);
    expect(c.error()).toBe('Table T1 is already booked at that time.');
  });

  it('seats, cancels with a reason and marks who did not come', async () => {
    const { http, fixture, c, reload } = open();
    c.startSeat(BOOKING);
    fixture.detectChanges();
    c.seat();
    expect(answer(http, '/restaurant/reservations/uid/B1/seat', {}, 'POST').body).toEqual({ tableUid: 'T1', waiterUid: null });
    reload();

    c.startCancel(BOOKING);
    c.cancel();
    expect(c.error()).toBe('Give a reason.');
    c.cancelReason.set('Changed plans');
    c.cancel();
    expect(answer(http, '/restaurant/reservations/uid/B1/cancel', {}, 'POST').body).toEqual({ reason: 'Changed plans' });
    reload();

    await c.noShow(BOOKING);
    expect(confirmDialog.confirm).toHaveBeenCalled();
    answer(http, '/restaurant/reservations/uid/B1/no-show', {}, 'POST');
  });

  const MISSED: ReservationDto = { ...BOOKING, status: 'NO_SHOW' };
  const KEEP = '/restaurant/reservations/uid/B1/deposits/keep';
  const keepButtons = (fixture: { nativeElement: unknown }) =>
    (fixture.nativeElement as HTMLElement).querySelectorAll<HTMLButtonElement>('button[aria-label^="Keep deposit"]');

  it('keeps the deposit of a guest who did not come, with a reason', async () => {
    const { http, fixture, c } = open(
      [MISSED, BOOKING, { ...MISSED, uid: 'B3', depositHeld: 0 }],
      ['RESTAURANT.ORDER.VOID'],
    );
    const buttons = keepButtons(fixture);
    expect(buttons).toHaveLength(1);
    buttons[0].click();
    fixture.detectChanges();
    await assertA11y(fixture);
    c.keepDeposit();
    expect(c.error()).toBe('Give a reason.');
    c.keepReason.set('Did not call');
    c.keepDeposit();
    expect(answer(http, KEEP, {}, 'POST').body).toStrictEqual({ reason: 'Did not call' });
    expect(c.keeping()).toBeNull();
  }, 20_000);

  it('asks a manager to approve keeping a deposit, and shows a refusal on the form', () => {
    const { http, fixture, c } = open([MISSED]);
    c.startKeep(MISSED);
    c.keepReason.set('Did not call');
    c.keepDeposit();
    http.expectNone(`/api/v1${KEEP}`);
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Manager approval needed');
    c.onApproved({ authoriserUid: 'M1', authoriserName: 'Juma' });
    const call = http.expectOne(`/api/v1${KEEP}`);
    expect(call.request.body).toEqual({ reason: 'Did not call', authorisedByUid: 'M1' });
    call.flush({ errors: ['The deposit was already given back.'] }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('The deposit was already given back.');
    expect(c.keepReason()).toBe('Did not call');
  });
});
