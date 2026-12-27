import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable, forkJoin } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { formatMoney } from '../../../shared/money.util';
import { serverMessage } from '../../../shared/server-message';
import {
  DELIVERY_STATUS_LABELS,
  RiderDto,
  RiderOwingDto,
} from './models/restaurant-service.model';
import { DeliveryStatus, RestaurantOrderDto } from './models/restaurant.model';
import {
  PageState,
  RestaurantBranchComponent,
  RestaurantStateComponent,
  failedState,
  injectBranchChoice,
} from './restaurant-page';
import { RestaurantService } from './restaurant.service';
import { EmptyListComponent } from '../../../shared/empty-list/empty-list.component';

/**
 * Deliveries and the money riders still have to bring in (ADR-0085 C-4). A rider settles at the
 * till, where the money is. Gated: RESTAURANT.ORDER.MANAGE.
 */
@Component({
  selector: 'app-restaurant-deliveries',
  imports: [EmptyListComponent, FormsModule, AppDatePipe, ModalComponent, RestaurantBranchComponent, RestaurantStateComponent],
  templateUrl: './restaurant-deliveries.component.html',
})
export class RestaurantDeliveriesComponent {
  private readonly restaurant = inject(RestaurantService);
  private readonly alerts = inject(AlertService);

  readonly branch = injectBranchChoice();
  /** Blank dates = every unpaid delivery, whatever its day, and today's. */
  readonly from = signal('');
  readonly to = signal('');
  readonly status = signal<DeliveryStatus | ''>('');
  readonly riderUid = signal('');

  readonly state = signal<PageState>('loading');
  readonly rows = signal<RestaurantOrderDto[]>([]);
  readonly owing = signal<RiderOwingDto[]>([]);
  readonly riders = signal<RiderDto[]>([]);
  readonly activeRiders = computed(() => this.riders().filter((r) => r.status === 'ACTIVE'));

  /** The delivery being sent out or marked as come back. */
  readonly target = signal<{ row: RestaurantOrderDto; kind: 'out' | 'returned' } | null>(null);
  readonly chosenRider = signal('');
  readonly reason = signal('');
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  protected readonly money = formatMoney;
  protected readonly labels = DELIVERY_STATUS_LABELS;
  protected readonly statuses = Object.keys(DELIVERY_STATUS_LABELS) as DeliveryStatus[];

  constructor() {
    this.branch.start(() => {
      this.riderUid.set('');
      this.load();
    });
  }

  load(): void {
    const branchUid = this.branch.branchUid() || undefined;
    this.state.set('loading');
    forkJoin({
      rows: this.restaurant.listDeliveries({
        branchUid,
        status: this.status(),
        riderUid: this.riderUid(),
        from: this.from(),
        to: this.to(),
      }),
      owing: this.restaurant.ridersOwing(branchUid),
      riders: this.restaurant.listRiders(branchUid),
    }).subscribe({
      next: ({ rows, owing, riders }) => {
        this.rows.set(rows);
        this.owing.set(owing);
        this.riders.set(riders);
        this.state.set('idle');
      },
      error: (err: unknown) => this.state.set(failedState(err)),
    });
  }

  clearFilters(): void {
    this.status.set('');
    this.riderUid.set('');
    this.from.set('');
    this.to.set('');
    this.load();
  }

  start(row: RestaurantOrderDto, kind: 'out' | 'returned'): void {
    this.chosenRider.set(row.delivery?.riderUid ?? '');
    this.reason.set('');
    this.error.set(null);
    this.target.set({ row, kind });
  }

  confirm(): void {
    const t = this.target();
    if (!t || this.busy()) return;
    if (t.kind === 'out') {
      if (!this.chosenRider()) {
        this.error.set('Choose the rider.');
        return;
      }
      this.run(this.restaurant.deliveryOut(t.row.uid, this.chosenRider()), 'Sent out', t.row);
      return;
    }
    const reason = this.reason().trim();
    if (!reason) {
      this.error.set('Say why it came back.');
      return;
    }
    this.run(this.restaurant.deliveryReturned(t.row.uid, reason), 'Marked as come back', t.row);
  }

  delivered(row: RestaurantOrderDto): void {
    if (this.busy()) return;
    this.run(this.restaurant.deliveryDelivered(row.uid), 'Delivered', row);
  }

  private run(call: Observable<unknown>, done: string, row: RestaurantOrderDto): void {
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: () => {
        this.busy.set(false);
        this.target.set(null);
        this.alerts.success(done, row.orderNumber);
        this.load();
      },
      error: (err: unknown) => {
        this.busy.set(false);
        const message = serverMessage(err, 'Could not save. Please try again.');
        if (this.target()) this.error.set(message);
        else this.alerts.error('Not saved', message);
      },
    });
  }
}
