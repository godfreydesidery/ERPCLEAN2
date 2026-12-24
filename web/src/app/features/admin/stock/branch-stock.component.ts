import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { Subscription } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { fmtQuantity } from '../reporting/report-filter-options.service';
import { BranchStockDto } from './branch-stock.model';
import { StockService } from './stock.service';

/**
 * "Can another branch fill this?" (G-51 / PSL-03) — a compact on-hand-by-branch strip shown under
 * the product picker of a quotation, sales order or invoice line.
 *
 * Renders nothing without STOCK.VIEW (the code the endpoint checks) or until a product is chosen.
 * The server decides which branches are listed — a branch-limited user only sees branches they are
 * assigned to — so this widens nobody's view. A failed lookup is shown as a quiet line, never a
 * modal: it is a hint beside the form, not part of it.
 */
@Component({
  selector: 'app-branch-stock',
  template: `
    @if (canView() && productUid()) {
      <div class="branch-stock small mt-1" aria-live="polite">
        @switch (state()) {
          @case ('loading') {
            <span class="text-muted">
              <span class="spinner-border spinner-border-sm me-1" aria-hidden="true"></span>Checking stock…
            </span>
          }
          @case ('error') {
            <span class="text-muted">Stock by branch is not available right now.</span>
          }
          @default {
            @if (data(); as d) {
              @if (!d.stockable) {
                <span class="text-muted">Not a stock item.</span>
              } @else if (d.rows.length === 0) {
                <span class="text-muted">No branch stock to show.</span>
              } @else {
                <span class="text-muted me-1">Available by branch{{ d.unitName ? ' (' + d.unitName + ')' : '' }}:</span>
                <ul class="list-inline d-inline mb-0" [attr.aria-label]="'Available stock of ' + d.productName + ' by branch'">
                  @for (r of d.rows; track r.branchUid) {
                    <li class="list-inline-item me-2" [class.fw-semibold]="r.current">
                      {{ r.branchName }}{{ r.current ? ' (this branch)' : '' }}:
                      <span [class.text-danger]="r.available <= 0">{{ fmtQty(r.available) }}</span>
                      @if (r.inTransit > 0) {
                        <span class="text-muted"> +{{ fmtQty(r.inTransit) }} on the way</span>
                      }
                    </li>
                  }
                </ul>
              }
            }
          }
        }
      </div>
    }
  `,
})
export class BranchStockComponent {
  private readonly stock = inject(StockService);
  private readonly session = inject(SessionStore);

  /** The chosen product's uid; empty or null shows nothing. */
  readonly productUid = input<string | null | undefined>(null);

  protected readonly fmtQty = fmtQuantity;
  readonly canView = computed(() => this.session.hasPermission('STOCK.VIEW'));
  readonly data = signal<BranchStockDto | null>(null);
  readonly state = signal<'idle' | 'loading' | 'error'>('idle');

  private sub: Subscription | null = null;

  constructor() {
    effect((onCleanup) => {
      const uid = this.productUid();
      this.data.set(null);
      this.sub?.unsubscribe();
      if (!uid || !this.canView()) {
        this.state.set('idle');
        return;
      }
      this.state.set('loading');
      this.sub = this.stock.branchAvailability(uid).subscribe({
        next: (d) => {
          this.data.set(d);
          this.state.set('idle');
        },
        error: () => this.state.set('error'),
      });
      onCleanup(() => this.sub?.unsubscribe());
    });
  }
}
