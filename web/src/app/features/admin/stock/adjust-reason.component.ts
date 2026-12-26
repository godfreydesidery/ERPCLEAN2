import { Component, computed, inject, input, output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';
import { LookupNoticeComponent } from '../../../shared/lookup-access';
import { AdjustmentReason } from '../models/stock.model';

export const ADJUSTMENT_REASON_LABELS: Readonly<Record<AdjustmentReason, string>> = {
  COUNT_CORRECTION: 'Count correction',
  RECEIPT_CORRECTION: 'Goods receipt correction',
  OPENING_STOCK: 'Opening stock',
  DAMAGE: 'Damaged goods',
  EXPIRY: 'Expired goods',
  SHRINKAGE: 'Missing goods',
  WASTE: 'Waste',
  STAFF_MEAL: 'Staff meal',
  OTHER: 'Other',
};

/**
 * The reason of a stock adjustment, limited to what the server allows for this user and direction,
 * with the way to Write-offs for goods that are damaged, expired or missing (ADR-0084 C-1).
 */
@Component({
  selector: 'app-adjust-reason',
  imports: [FormsModule, LookupNoticeComponent, RouterLink],
  template: `
    <label class="form-label small text-muted mb-1" [for]="fieldId()">
      Reason <span class="text-danger" aria-hidden="true">*</span>
    </label>
    <select class="form-select form-select-sm" [id]="fieldId()" [name]="fieldId()"
            [attr.aria-describedby]="fieldId() + '-hint'"
            [ngModel]="value()" (ngModelChange)="valueChange.emit($event)" [disabled]="disabled()">
      <option value="">Choose a reason</option>
      @for (r of choices(); track r) {
        <option [value]="r">{{ label(r) }}</option>
      }
    </select>
    <app-lookup-notice [state]="loadState()" what="reason" />
    <p class="form-text small mb-0" [id]="fieldId() + '-hint'">
      Damaged, expired or missing goods?
      @if (writeOffRoute(); as route) {
        <a [routerLink]="route">Use a write-off</a>.
      } @else {
        Ask someone who can make a write-off.
      }
    </p>
  `,
})
export class AdjustReasonComponent {
  private readonly session = inject(SessionStore);

  readonly fieldId = input.required<string>();
  readonly choices = input.required<readonly AdjustmentReason[]>();
  readonly value = input.required<AdjustmentReason | ''>();
  readonly loadState = input<string | null>(null);
  readonly disabled = input(false);
  readonly valueChange = output<AdjustmentReason>();

  readonly writeOffRoute = computed(() =>
    this.session.hasPermission('STOCK.WRITEOFF.CREATE') ? '/admin/stock/write-offs/create' : null,
  );

  label(reason: AdjustmentReason): string {
    return ADJUSTMENT_REASON_LABELS[reason] ?? 'Other';
  }
}
