import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { serverMessage } from '../../../shared/server-message';
import { UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { fmtQuantity } from '../reporting/report-filter-options.service';
import { SoldOutDto } from './models/restaurant-service.model';
import {
  PageState,
  RestaurantBranchComponent,
  RestaurantStateComponent,
  failedState,
  injectBranchChoice,
  injectItemSearch,
} from './restaurant-page';
import { RestaurantService } from './restaurant.service';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';

/**
 * Sold out today (ADR-0085 A-1): items the kitchen has run out of, or has only a few left of. It
 * ends by itself the next day. Reading is open to order takers and tills; changing needs
 * RESTAURANT.KITCHEN.MANAGE or RESTAURANT.SETUP.MANAGE.
 */
@Component({
  selector: 'app-sold-out',
  imports: [RequiredFieldsDirective, FormsModule, AppDatePipe, UidPickerComponent, RestaurantBranchComponent, RestaurantStateComponent],
  templateUrl: './sold-out.component.html',
})
export class SoldOutComponent {
  private readonly restaurant = inject(RestaurantService);
  private readonly alerts = inject(AlertService);
  private readonly session = inject(SessionStore);

  readonly rows = signal<SoldOutDto[]>([]);
  readonly state = signal<PageState>('loading');
  readonly canChange = computed(
    () =>
      this.session.hasPermission('RESTAURANT.KITCHEN.MANAGE') ||
      this.session.hasPermission('RESTAURANT.SETUP.MANAGE'),
  );

  readonly productUid = signal('');
  readonly kind = signal<'OUT' | 'LEFT'>('OUT');
  readonly left = signal<number | null>(null);
  readonly error = signal<string | null>(null);
  /** The item being changed, or 'new'. */
  readonly busy = signal<string | null>(null);

  readonly searchItems = injectItemSearch((p) => p.sellable);
  readonly branch = injectBranchChoice();
  protected readonly qty = fmtQuantity;

  constructor() {
    this.branch.start(() => this.load());
  }

  load(): void {
    this.state.set('loading');
    this.restaurant.listSoldOut(this.branch.branchUid() || undefined).subscribe({
      next: (rows) => {
        this.rows.set(rows);
        this.state.set('idle');
      },
      error: (err: unknown) => this.state.set(failedState(err)),
    });
  }

  save(): void {
    if (this.busy()) return;
    const limitQty = this.kind() === 'OUT' ? 0 : Number(this.left() ?? 0);
    if (!this.productUid()) {
      this.error.set('Choose the item.');
      return;
    }
    if (this.kind() === 'LEFT' && !(limitQty > 0)) {
      this.error.set('Enter how many are left.');
      return;
    }
    this.busy.set('new');
    this.error.set(null);
    this.restaurant
      .markSoldOut({ branchUid: this.branch.branchUid() || null, productUid: this.productUid(), limitQty })
      .subscribe({
        next: () => {
          this.busy.set(null);
          this.productUid.set('');
          this.left.set(null);
          this.alerts.success(limitQty === 0 ? 'Marked sold out' : 'Number left saved');
          this.load();
        },
        error: (err: unknown) => {
          this.busy.set(null);
          this.error.set(serverMessage(err, 'Could not save. Please try again.'));
        },
      });
  }

  makeAvailable(row: SoldOutDto): void {
    if (this.busy()) return;
    this.busy.set(row.productUid);
    this.restaurant.makeAvailable(row.productUid, this.branch.branchUid() || undefined).subscribe({
      next: () => {
        this.busy.set(null);
        this.alerts.success('Available again', row.productName);
        this.load();
      },
      error: (err: unknown) => {
        this.busy.set(null);
        this.alerts.error('Could not make it available', serverMessage(err, 'Please try again.'));
      },
    });
  }
}
