import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { PageMeta } from '../../../../core/api/api-response.model';
import { AlertService } from '../../../../core/feedback/alert.service';
import { formatDate } from '../../../../shared/date.util';
import { ModalComponent } from '../../../../shared/modal/modal.component';
import { formatMoney } from '../../../../shared/money.util';
import { PaginatorComponent } from '../../../../shared/paginator/paginator.component';
import { serverMessage } from '../../../../shared/server-message';
import { PageState, RestaurantStateComponent, failedState } from '../../restaurant/restaurant-page';
import { BatchContextService } from '../../stock/batches/batch-context.service';
import { RewardsService, VoucherRow, VoucherStatus } from './rewards.service';

/** Gift vouchers: what was sold, what is left, and cancelling one. Gated: SALES.VOUCHER.MANAGE. */
@Component({
  selector: 'app-voucher-list',
  imports: [FormsModule, ModalComponent, PaginatorComponent, RestaurantStateComponent],
  template: `
    <section class="admin-page">
      <header class="erp-page-head">
        <div class="erp-page-head__titles">
          <h1>Gift Vouchers</h1>
          <p class="subtitle">Only the last 4 characters of a voucher code are kept.</p>
        </div>
      </header>

      <form class="erp-toolbar" (ngSubmit)="load(0)" aria-label="Find vouchers">
        <div>
          <label class="form-label small text-muted mb-1" for="voucherSearch">Last 4 characters or customer</label>
          <input id="voucherSearch" name="voucherSearch" type="search" class="form-control" autocomplete="off"
                 [ngModel]="q()" (ngModelChange)="q.set($event)" />
        </div>
        <div>
          <label class="form-label small text-muted mb-1" for="voucherStatus">Status</label>
          <select id="voucherStatus" name="voucherStatus" class="form-select"
                  [ngModel]="status()" (ngModelChange)="status.set($event)">
            <option value="">Any</option>
            <option value="ACTIVE">Can be used</option>
            <option value="USED">Used up</option>
            <option value="EXPIRED">Expired</option>
            <option value="CANCELLED">Cancelled</option>
          </select>
        </div>
        <button type="submit" class="btn btn-outline-secondary">Show</button>
      </form>

      @if (handBack(); as msg) {
        <p class="alert alert-warning" role="alert">{{ msg }}</p>
      }

      <app-restaurant-state [state]="state()" what="vouchers" />
      @if (state() === 'idle') {
        @if (rows().length === 0) {
          <div class="erp-empty"><i class="bi bi-gift" aria-hidden="true"></i> No vouchers found.</div>
        } @else {
          <div class="erp-table-wrap">
            <table class="erp-table">
              <caption class="visually-hidden">Gift vouchers</caption>
              <thead>
                <tr>
                  <th scope="col">Voucher</th>
                  <th scope="col">Customer</th>
                  <th scope="col" class="num">Sold for</th>
                  <th scope="col" class="num">Left</th>
                  <th scope="col">Valid until</th>
                  <th scope="col">Status</th>
                  <th scope="col"><span class="visually-hidden">Actions</span></th>
                </tr>
              </thead>
              <tbody>
                @for (v of rows(); track v.uid) {
                  <tr>
                    <td>
                      ****{{ v.last4 }}
                      <div class="small text-muted">{{ v.kind === 'REFUND' ? 'Refund' : 'Gift' }}, {{ date(v.createdAt) }}</div>
                    </td>
                    <td>{{ v.customerName || '—' }}</td>
                    <td class="num">{{ v.currency }} {{ money(v.initialAmount) }}</td>
                    <td class="num">{{ v.currency }} {{ money(v.balance) }}</td>
                    <td>{{ date(v.expiresOn) }}</td>
                    <td>
                      <span class="status-tag" [class.status-tag--ok]="v.status === 'ACTIVE'"
                            [class.status-tag--neutral]="v.status !== 'ACTIVE'">
                        <span class="status-tag__dot"></span>{{ statusLabel(v.status) }}
                      </span>
                    </td>
                    <td>
                      @if (v.status === 'ACTIVE') {
                        <button type="button" class="btn btn-sm btn-outline-danger" (click)="askCancel(v)"
                                [attr.aria-label]="'Cancel voucher ending ' + v.last4" aria-haspopup="dialog">Cancel</button>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <app-paginator [meta]="meta()" label="Vouchers" (pageChange)="load($event)" />
        }
      }

      @if (cancelling(); as v) {
        <app-modal [title]="'Cancel voucher ****' + v.last4" [busy]="busy()" (closed)="cancelling.set(null)">
          <form (ngSubmit)="cancel()" aria-label="Cancel voucher">
            <p>It can no longer be used. {{ v.currency }} {{ money(v.balance) }} is left on it. This cannot be undone.</p>
            <label class="form-label" for="cancelReason">Why <span class="text-danger" aria-hidden="true">*</span></label>
            <input id="cancelReason" name="cancelReason" class="form-control" maxlength="200" autocomplete="off"
                   [ngModel]="reason()" (ngModelChange)="reason.set($event)" />
            @if (error(); as msg) { <p class="text-danger small mt-2 mb-0" role="alert">{{ msg }}</p> }
            <div class="app-modal__actions">
              <button type="button" class="btn btn-outline-secondary" (click)="cancelling.set(null)" [disabled]="busy()">
                Keep it
              </button>
              <button type="submit" class="btn btn-danger" [disabled]="busy()">Cancel voucher</button>
            </div>
          </form>
        </app-modal>
      }
    </section>
  `,
})
export class VoucherListComponent {
  private readonly rewards = inject(RewardsService);
  private readonly alerts = inject(AlertService);

  readonly q = signal('');
  readonly status = signal<VoucherStatus | ''>('');
  readonly state = signal<PageState>('loading');
  readonly rows = signal<VoucherRow[]>([]);
  readonly meta = signal<PageMeta | null>(null);
  readonly cancelling = signal<VoucherRow | null>(null);
  readonly reason = signal('');
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  /** Stays on screen until the next cancel: money the cashier must give back. */
  readonly handBack = signal<string | null>(null);
  private companyId = '';

  protected readonly money = formatMoney;
  protected readonly date = formatDate;

  constructor() {
    inject(BatchContextService)
      .company()
      .subscribe({
        next: (company) => {
          if (!company) {
            this.state.set('error');
            return;
          }
          this.companyId = company.id;
          this.load(0);
        },
        error: (err: unknown) => this.state.set(failedState(err)),
      });
  }

  load(page: number): void {
    if (!this.companyId) return;
    this.state.set('loading');
    this.rewards
      .vouchers({ companyId: this.companyId, status: this.status(), q: this.q().trim(), page })
      .subscribe({
        next: ({ rows, meta }) => {
          this.rows.set(rows);
          this.meta.set(meta);
          this.state.set('idle');
        },
        error: (err: unknown) => this.state.set(failedState(err)),
      });
  }

  statusLabel(status: VoucherStatus): string {
    return { ACTIVE: 'Can be used', USED: 'Used up', EXPIRED: 'Expired', CANCELLED: 'Cancelled' }[status];
  }

  askCancel(v: VoucherRow): void {
    this.reason.set('');
    this.error.set(null);
    this.handBack.set(null);
    this.cancelling.set(v);
  }

  cancel(): void {
    const v = this.cancelling();
    if (!v || this.busy()) return;
    if (!this.reason().trim()) {
      this.error.set('Say why you are cancelling it.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.rewards.cancelVoucher(v.uid, this.reason().trim()).subscribe({
      next: (row) => {
        this.busy.set(false);
        this.cancelling.set(null);
        const back = Number(row?.cashRefundAmount ?? 0);
        if (back > 0) this.handBack.set(`Give the buyer back ${v.currency} ${formatMoney(back)}.`);
        this.alerts.success('Voucher cancelled');
        this.load(this.meta()?.page ?? 0);
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.error.set(serverMessage(err, 'Could not cancel the voucher.'));
      },
    });
  }
}
