import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { PageMeta } from '../../../core/api/api-response.model';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';
import { serverMessage } from '../../../shared/server-message';
import {
  firstOfMonthIso,
  fmtMoneyOrDash,
  fmtQuantity,
  todayIso,
} from '../reporting/report-filter-options.service';
import { KitchenBatchService } from './kitchen-batch.service';
import { MakeBatchComponent } from './make-batch.component';
import { KitchenBatchDto } from './models/kitchen-batch.model';
import {
  PageState,
  RestaurantBranchComponent,
  RestaurantStateComponent,
  failedState,
  injectBranchChoice,
} from './restaurant-page';

/**
 * Food made ahead in batches (ADR-0085 B-4). Route: /admin/restaurant/batches. Gated:
 * STOCK.WRITEOFF.CREATE; undoing a batch needs STOCK.WRITEOFF.APPROVE.
 */
@Component({
  selector: 'app-kitchen-batches',
  imports: [
    FormsModule,
    AppDatePipe,
    MakeBatchComponent,
    ModalComponent,
    PaginatorComponent,
    RestaurantBranchComponent,
    RestaurantStateComponent,
  ],
  templateUrl: './kitchen-batches.component.html',
})
export class KitchenBatchesComponent {
  private readonly service = inject(KitchenBatchService);
  private readonly alerts = inject(AlertService);
  private readonly session = inject(SessionStore);

  readonly branch = injectBranchChoice();
  readonly from = signal(firstOfMonthIso());
  readonly to = signal(todayIso());
  readonly state = signal<PageState>('loading');
  readonly rows = signal<KitchenBatchDto[]>([]);
  readonly meta = signal<PageMeta | null>(null);

  readonly canReverse = computed(() => this.session.hasPermission('STOCK.WRITEOFF.APPROVE'));
  readonly canSeeCost = computed(() => this.session.hasPermission('INVENTORY.VALUATION.VIEW'));

  readonly making = signal(false);
  readonly detail = signal<KitchenBatchDto | null>(null);
  readonly reversing = signal(false);
  readonly reason = signal('');
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  protected readonly money = fmtMoneyOrDash;
  protected readonly qty = fmtQuantity;

  constructor() {
    this.branch.start(() => this.load());
  }

  load(page = 0): void {
    if (!this.from() || !this.to()) return;
    this.state.set('loading');
    this.service
      .list({ branchUid: this.branch.branchUid(), from: this.from(), to: this.to() }, page)
      .subscribe({
        next: ({ rows, meta }) => {
          this.rows.set(rows);
          this.meta.set(meta);
          this.state.set('idle');
        },
        error: (err: unknown) => this.state.set(failedState(err)),
      });
  }

  onMade(batch: KitchenBatchDto): void {
    this.making.set(false);
    this.alerts.success('Batch saved', batch.number);
    this.load();
  }

  open(row: KitchenBatchDto): void {
    this.service.get(row.uid).subscribe({
      next: (batch) => {
        this.reversing.set(false);
        this.reason.set('');
        this.error.set(null);
        this.detail.set(batch);
      },
      error: (err: unknown) =>
        this.alerts.error('Could not open the batch', serverMessage(err, 'Please try again.')),
    });
  }

  reverse(): void {
    const batch = this.detail();
    if (!batch || this.busy()) return;
    const reason = this.reason().trim();
    if (!reason) {
      this.error.set('Say why the batch is undone.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.service.reverse(batch.uid, reason).subscribe({
      next: () => {
        this.busy.set(false);
        this.detail.set(null);
        this.alerts.success('Batch undone', batch.number);
        this.load(this.meta()?.page ?? 0);
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.error.set(serverMessage(err, 'Could not undo the batch.'));
      },
    });
  }
}
