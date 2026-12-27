import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable, forkJoin } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { addDays, businessInstant, businessTime, formatDate, todayLocal } from '../../../shared/date.util';
import {
  ManagerApproval,
  ManagerApprovalDialogComponent,
} from '../../../shared/manager-approval/manager-approval-dialog.component';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { formatMoney } from '../../../shared/money.util';
import { serverMessage } from '../../../shared/server-message';
import { RestaurantWaiterDto, tenderLabel } from './models/restaurant-report.model';
import { DEPOSIT_LABELS, RESERVATION_STATUS_LABELS, ReservationDto } from './models/restaurant-service.model';
import { RestaurantTableDto } from './models/restaurant.model';
import {
  PageState,
  RestaurantBranchComponent,
  RestaurantStateComponent,
  failedState,
  injectBranchChoice,
} from './restaurant-page';
import { RestaurantReportService } from './restaurant-report.service';
import { RestaurantService } from './restaurant.service';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';

const VOID_PERMISSION = 'RESTAURANT.ORDER.VOID';

interface TableDay {
  name: string;
  bookings: ReservationDto[];
}

/**
 * Table bookings, one day at a time (ADR-0085 C-1): who comes when, and at which table. Deposits
 * are shown here but taken, used and given back at the till; the deposit of a guest who did not come
 * can be kept here. Gated: RESTAURANT.ORDER.MANAGE. Someone without RESTAURANT.ORDER.VOID needs a
 * manager to approve keeping a deposit.
 */
@Component({
  selector: 'app-restaurant-bookings',
  imports: [
    RequiredFieldsDirective,
    FormsModule,
    ManagerApprovalDialogComponent,
    ModalComponent,
    RestaurantBranchComponent,
    RestaurantStateComponent,
  ],
  templateUrl: './restaurant-bookings.component.html',
})
export class RestaurantBookingsComponent {
  private readonly restaurant = inject(RestaurantService);
  private readonly reports = inject(RestaurantReportService);
  private readonly alerts = inject(AlertService);
  private readonly confirmDialog = inject(ConfirmService);
  private readonly session = inject(SessionStore);

  readonly branch = injectBranchChoice();
  readonly day = signal(todayLocal());
  readonly state = signal<PageState>('loading');
  readonly bookings = signal<ReservationDto[]>([]);
  readonly tables = signal<RestaurantTableDto[]>([]);
  readonly waiters = signal<RestaurantWaiterDto[]>([]);

  readonly byTime = computed(() =>
    // Guests still to come first: by evening most of the day's list is done.
    [...this.bookings()].sort(
      (a, b) =>
        Number(b.status === 'BOOKED') - Number(a.status === 'BOOKED') ||
        a.reservedFrom.localeCompare(b.reservedFrom),
    ),
  );
  /** Every table in use with its bookings of the day; bookings without a table come last. */
  readonly byTable = computed<TableDay[]>(() => {
    const live = this.byTime().filter((b) => b.status === 'BOOKED' || b.status === 'SEATED');
    const rows = this.tables().map((t) => ({
      name: t.name,
      bookings: live.filter((b) => b.tables.some((x) => x.uid === t.uid)),
    })).filter((t) => t.bookings.length > 0);
    const loose = live.filter((b) => b.tables.length === 0);
    return loose.length > 0 ? [...rows, { name: 'No table yet', bookings: loose }] : rows;
  });
  /** Tables with nobody booked on the day. A big restaurant has too many to list. */
  readonly freeTables = computed(
    () => this.tables().length - this.byTable().filter((t) => t.name !== 'No table yet').length,
  );
  readonly guests = computed(() =>
    this.bookings()
      .filter((b) => b.status === 'BOOKED')
      .reduce((n, b) => n + b.partySize, 0),
  );

  // ── Add or edit ─────────────────────────────────────────────────────────────
  readonly formOpen = signal(false);
  readonly editing = signal<ReservationDto | null>(null);
  readonly guestName = signal('');
  readonly guestPhone = signal('');
  readonly partySize = signal<number | null>(2);
  readonly date = signal('');
  readonly fromTime = signal('');
  readonly untilTime = signal('');
  readonly tableUids = signal<readonly string[]>([]);
  readonly note = signal('');

  // ── Seat and cancel ─────────────────────────────────────────────────────────
  readonly seating = signal<ReservationDto | null>(null);
  readonly seatTable = signal('');
  readonly seatWaiter = signal('');
  readonly cancelling = signal<ReservationDto | null>(null);
  readonly cancelReason = signal('');

  // ── Keep the deposit ────────────────────────────────────────────────────────
  readonly keeping = signal<ReservationDto | null>(null);
  readonly keepReason = signal('');
  /** A manager is being asked; the reason form waits behind it. */
  readonly approving = signal(false);

  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  protected readonly voidPermission = VOID_PERMISSION;
  protected readonly money = formatMoney;
  protected readonly time = businessTime;
  protected readonly dayLabel = formatDate;
  protected readonly tenderLabel = tenderLabel;
  protected readonly statusLabels = RESERVATION_STATUS_LABELS;
  protected readonly depositLabels = DEPOSIT_LABELS;

  constructor() {
    this.branch.start(() => {
      this.load();
      this.loadPeople();
    });
  }

  load(): void {
    const branchUid = this.branch.branchUid() || undefined;
    const day = this.day();
    if (!day) return;
    this.state.set('loading');
    forkJoin({
      bookings: this.restaurant.listReservations({ branchUid, from: day, to: day }),
      tables: this.restaurant.listTables(branchUid),
    }).subscribe({
      next: ({ bookings, tables }) => {
        this.bookings.set(bookings);
        this.tables.set(tables.filter((t) => t.status === 'ACTIVE'));
        this.state.set('idle');
      },
      error: (err: unknown) => this.state.set(failedState(err)),
    });
  }

  /** The waiter is optional when seating, so a failure only empties the list. */
  private loadPeople(): void {
    this.reports.waiters().subscribe({
      next: (list) => this.waiters.set(list),
      error: () => this.waiters.set([]),
    });
  }

  goTo(day: string): void {
    this.day.set(day);
    this.load();
  }

  move(days: number): void {
    this.goTo(addDays(this.day() || todayLocal(), days));
  }

  today(): void {
    this.goTo(todayLocal());
  }

  tableNames(b: ReservationDto): string {
    return b.tables.map((t) => t.name).join(', ') || 'No table yet';
  }

  // ── Add or edit ─────────────────────────────────────────────────────────────

  add(): void {
    this.editing.set(null);
    this.guestName.set('');
    this.guestPhone.set('');
    this.partySize.set(2);
    this.date.set(this.day() || todayLocal());
    this.fromTime.set('19:00');
    this.untilTime.set('21:00');
    this.tableUids.set([]);
    this.note.set('');
    this.openForm();
  }

  edit(b: ReservationDto): void {
    this.editing.set(b);
    this.guestName.set(b.guestName);
    this.guestPhone.set(b.guestPhone ?? '');
    this.partySize.set(b.partySize);
    this.date.set(todayLocal(new Date(b.reservedFrom)));
    this.fromTime.set(businessTime(b.reservedFrom));
    this.untilTime.set(businessTime(b.reservedUntil));
    this.tableUids.set(b.tables.map((t) => t.uid));
    this.note.set(b.note ?? '');
    this.openForm();
  }

  private openForm(): void {
    this.error.set(null);
    this.formOpen.set(true);
  }

  toggleTable(uid: string, on: boolean): void {
    this.tableUids.update((list) => (on ? [...list, uid] : list.filter((u) => u !== uid)));
  }

  save(): void {
    if (this.busy()) return;
    const guestName = this.guestName().trim();
    const partySize = Number(this.partySize() ?? 0);
    const problem = !guestName
      ? 'Enter the guest’s name.'
      : !Number.isInteger(partySize) || partySize < 1
        ? 'Enter how many people are coming.'
        : !this.date() || !this.fromTime() || !this.untilTime()
          ? 'Enter the date and the times.'
          : this.fromTime() === this.untilTime()
            ? 'The end time must be after the start time.'
            : null;
    this.error.set(problem);
    if (problem) return;
    // A booking that ends "before" it starts runs past midnight.
    const untilDate = this.untilTime() < this.fromTime() ? addDays(this.date(), 1) : this.date();
    const request = {
      branchUid: this.branch.branchUid() || null,
      guestName,
      guestPhone: this.guestPhone().trim() || null,
      partySize,
      reservedFrom: businessInstant(this.date(), this.fromTime()),
      reservedUntil: businessInstant(untilDate, this.untilTime()),
      tableUids: [...this.tableUids()],
      note: this.note().trim() || null,
    };
    const editing = this.editing();
    this.run(
      editing
        ? this.restaurant.updateReservation(editing.uid, request)
        : this.restaurant.createReservation(request),
      editing ? 'Booking changed' : 'Booking added',
      guestName,
      () => {
        this.formOpen.set(false);
        this.day.set(this.date());
      },
    );
  }

  // ── Seat, cancel, did not come, keep the deposit ────────────────────────────

  startSeat(b: ReservationDto): void {
    this.error.set(null);
    this.seatTable.set(b.tables[0]?.uid ?? '');
    this.seatWaiter.set('');
    this.seating.set(b);
  }

  seat(): void {
    const b = this.seating();
    if (!b || this.busy()) return;
    if (!this.seatTable()) {
      this.error.set('Choose the table.');
      return;
    }
    const request = { tableUid: this.seatTable(), waiterUid: this.seatWaiter() || null };
    this.run(this.restaurant.seatReservation(b.uid, request), 'Guests seated, order opened', b.guestName, () =>
      this.seating.set(null),
    );
  }

  startCancel(b: ReservationDto): void {
    this.error.set(null);
    this.cancelReason.set('');
    this.cancelling.set(b);
  }

  cancel(): void {
    const b = this.cancelling();
    if (!b || this.busy()) return;
    const reason = this.cancelReason().trim();
    if (!reason) {
      this.error.set('Give a reason.');
      return;
    }
    this.run(this.restaurant.cancelReservation(b.uid, reason), 'Booking cancelled', b.guestName, () =>
      this.cancelling.set(null),
    );
  }

  async noShow(b: ReservationDto): Promise<void> {
    if (this.busy()) return;
    const ok = await this.confirmDialog.confirm({
      title: `${b.guestName} did not come?`,
      message: 'The table becomes free for other guests.',
      confirmLabel: 'Did not come',
      tone: 'danger',
    });
    if (!ok) return;
    this.error.set(null);
    this.run(this.restaurant.noShowReservation(b.uid), 'Booking closed', b.guestName, () => undefined);
  }

  startKeep(b: ReservationDto): void {
    this.error.set(null);
    this.keepReason.set('');
    this.approving.set(false);
    this.keeping.set(b);
  }

  keepDeposit(): void {
    if (this.busy()) return;
    const missing = !this.keepReason().trim();
    this.error.set(missing ? 'Give a reason.' : null);
    if (missing) return;
    if (this.session.hasPermission(VOID_PERMISSION)) this.sendKeep();
    else this.approving.set(true);
  }

  onApproved(approval: ManagerApproval): void {
    this.approving.set(false);
    this.sendKeep(approval.authoriserUid);
  }

  private sendKeep(authorisedByUid?: string): void {
    const b = this.keeping();
    if (!b) return;
    const request = { reason: this.keepReason().trim(), ...(authorisedByUid ? { authorisedByUid } : {}) };
    this.run(this.restaurant.keepDeposit(b.uid, request), 'Deposit kept', b.guestName, () => this.keeping.set(null));
  }

  private run(call: Observable<unknown>, done: string, detail: string, then: () => void): void {
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: () => {
        this.busy.set(false);
        then();
        this.alerts.success(done, detail);
        this.load();
      },
      error: (err: unknown) => {
        this.busy.set(false);
        const message = serverMessage(err, 'Could not save. Please try again.');
        if (this.formOpen() || this.seating() || this.cancelling() || this.keeping()) this.error.set(message);
        else this.alerts.error('Not saved', message);
      },
    });
  }
}
