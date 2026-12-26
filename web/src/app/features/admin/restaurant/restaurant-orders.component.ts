import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { formatMoney } from '../../../shared/money.util';
import { serverMessage } from '../../../shared/server-message';
import {
  ManagerApproval,
  ManagerApprovalDialogComponent,
} from '../../../shared/manager-approval/manager-approval-dialog.component';
import { UserBranch } from '../models/user-branch.model';
import { DELIVERY_STATUS_LABELS } from './models/restaurant-service.model';
import {
  RestaurantOrderDto,
  RestaurantOrderLineDto,
  VoidOutcome,
  orderPlace,
} from './models/restaurant.model';
import { RestaurantService } from './restaurant.service';

const VOID_PERMISSION = 'RESTAURANT.ORDER.VOID';

type OrderAction =
  | { kind: 'cancel' }
  | { kind: 'void'; line: RestaurantOrderLineDto }
  | { kind: 'charge' };

/**
 * Live restaurant orders for one branch (ADR-0065): what is open on the floor right now, what has
 * gone to the kitchen and bar, and which bills are out. A manager can cancel an order here, e.g. one
 * a till left behind, void a sent item, or take the service charge off (ADR-0085); orders are
 * otherwise worked on the till. Gated: RESTAURANT.ORDER.MANAGE. Someone without
 * RESTAURANT.ORDER.VOID needs a manager to approve a void.
 */
@Component({
  selector: 'app-restaurant-orders',
  imports: [FormsModule, AppDatePipe, ManagerApprovalDialogComponent],
  templateUrl: './restaurant-orders.component.html',
  styleUrl: './restaurant-orders.component.scss',
})
export class RestaurantOrdersComponent {
  private readonly restaurant = inject(RestaurantService);
  private readonly auth = inject(AuthService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  readonly branches = signal<UserBranch[]>([]);
  readonly branchUid = signal('');
  readonly orders = signal<RestaurantOrderDto[]>([]);
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('loading');
  readonly expandedUid = signal<string | null>(null);

  /** The order and what is being done to it; the form under its row. */
  readonly target = signal<{ order: RestaurantOrderDto; action: OrderAction } | null>(null);
  readonly reason = signal('');
  readonly outcome = signal<VoidOutcome | ''>('');
  readonly actionError = signal<string | null>(null);
  readonly busy = signal(false);
  /** A manager is being asked to approve; the action runs with their uid. */
  readonly approving = signal<((authorisedByUid: string | null) => void) | null>(null);
  readonly voidPermission = VOID_PERMISSION;
  readonly deliveryLabels = DELIVERY_STATUS_LABELS;

  readonly isEmpty = computed(() => this.state() === 'idle' && this.orders().length === 0);
  readonly formatMoney = formatMoney;

  constructor() {
    this.auth.myBranches().subscribe({
      next: (list) => {
        this.branches.set(list);
        const active = this.session.activeBranchUid();
        const pick = list.find((b) => b.branchUid === active) ?? list.find((b) => b.isDefault) ?? list[0];
        this.branchUid.set(pick?.branchUid ?? '');
        this.load();
      },
      error: () => this.load(),
    });
  }

  onBranchChange(uid: string): void {
    this.branchUid.set(uid);
    this.load();
  }

  load(): void {
    this.state.set('loading');
    this.restaurant.listOrders(this.branchUid() || undefined).subscribe({
      next: (rows) => {
        this.orders.set(rows);
        this.state.set('idle');
      },
      error: (err: unknown) =>
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
    });
  }

  toggle(uid: string): void {
    this.expandedUid.update((cur) => (cur === uid ? null : uid));
  }

  where(o: RestaurantOrderDto): string {
    return orderPlace(o);
  }

  itemCount(o: RestaurantOrderDto): number {
    return o.lines.filter((l) => l.status !== 'VOIDED').length;
  }

  statusLabel(o: RestaurantOrderDto): string {
    if (o.status === 'BILLED') return o.billPrintCount > 1 ? `Bill printed (${o.billPrintCount}×)` : 'Bill printed';
    return o.pendingLineCount > 0 ? `Open · ${o.pendingLineCount} not sent` : 'Open';
  }

  hasSentItems(o: RestaurantOrderDto): boolean {
    return o.lines.some((l) => l.status === 'SENT');
  }

  /** An add-on is voided with the item it was chosen on. */
  canVoid(l: RestaurantOrderLineDto): boolean {
    return l.status === 'SENT' && !l.parentLineUid;
  }

  start(order: RestaurantOrderDto, action: OrderAction): void {
    this.target.set({ order, action });
    this.reason.set('');
    this.outcome.set('');
    this.actionError.set(null);
  }

  actionTitle(t: { order: RestaurantOrderDto; action: OrderAction }): string {
    switch (t.action.kind) {
      case 'cancel':
        return `Cancel order ${t.order.orderNumber}`;
      case 'void':
        return `Void ${t.action.line.quantity} × ${t.action.line.productName}`;
      default:
        return `Remove the service charge from ${t.order.orderNumber}`;
    }
  }

  /** Food that was sent may have been cooked, so the kitchen's ingredients are gone. */
  asksOutcome(t: { order: RestaurantOrderDto; action: OrderAction }): boolean {
    return t.action.kind === 'void' || (t.action.kind === 'cancel' && this.hasSentItems(t.order));
  }

  confirm(): void {
    const t = this.target();
    if (!t || this.busy()) return;
    const reason = this.reason().trim();
    const outcome = this.outcome();
    const needsAuthority = t.action.kind === 'charge' || this.asksOutcome(t);
    const problem =
      needsAuthority && !reason
        ? 'Give a reason.'
        : this.asksOutcome(t) && !outcome
          ? 'Say if the food was cooked.'
          : null;
    this.actionError.set(problem);
    if (problem) return;

    const { order, action } = t;
    const send = (authorisedByUid: string | null): Observable<unknown> => {
      const approval = authorisedByUid ? { authorisedByUid } : {};
      const made = outcome ? { outcome } : {};
      switch (action.kind) {
        case 'cancel':
          return this.restaurant.cancelOrder(order.uid, { reason: reason || null, ...made, ...approval });
        case 'void':
          return this.restaurant.voidLine(order.uid, action.line.uid, { reason, ...made, ...approval });
        default:
          return this.restaurant.removeServiceCharge(order.uid, { reason, ...approval });
      }
    };
    const done = { cancel: 'Order cancelled', void: 'Item voided', charge: 'Service charge removed' }[action.kind];
    this.withAuthority(needsAuthority, (by) => this.run(send(by), done, order.orderNumber));
  }

  restoreCharge(o: RestaurantOrderDto): void {
    if (this.busy()) return;
    this.target.set(null);
    this.withAuthority(true, (by) =>
      this.run(
        this.restaurant.restoreServiceCharge(o.uid, by ? { authorisedByUid: by } : {}),
        'Service charge put back',
        o.orderNumber,
      ),
    );
  }

  onApproved(approval: ManagerApproval): void {
    const action = this.approving();
    this.approving.set(null);
    action?.(approval.authoriserUid);
  }

  /** Runs the action, after a manager approves when the user may not void. */
  private withAuthority(needed: boolean, action: (authorisedByUid: string | null) => void): void {
    if (needed && !this.session.hasPermission(VOID_PERMISSION)) {
      this.approving.set(() => action);
      return;
    }
    action(null);
  }

  private run(call: Observable<unknown>, done: string, orderNumber: string): void {
    this.busy.set(true);
    this.actionError.set(null);
    call.subscribe({
      next: () => {
        this.busy.set(false);
        this.target.set(null);
        this.alerts.success(done, orderNumber);
        this.load();
      },
      error: (err: unknown) => {
        this.busy.set(false);
        const message = serverMessage(err, 'Could not save the change. Please try again.');
        if (this.target()) this.actionError.set(message);
        else this.alerts.error('Not changed', message);
      },
    });
  }
}
