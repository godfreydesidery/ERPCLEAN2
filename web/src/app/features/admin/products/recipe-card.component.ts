import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Subscription } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { serverMessage } from '../../../shared/server-message';
import { RecipeCardDto } from '../models/product.model';
import {
  fmtMoneyOrDash,
  fmtPercentOrDash,
  fmtQuantity,
} from '../reporting/report-filter-options.service';
import { ProductService } from './product.service';

/**
 * What a dish costs to make and what it earns (ADR-0085 B-3), at the branch being worked in. Show it
 * only to users who may see cost (INVENTORY.VALUATION.VIEW). It loads again whenever `recipe` does.
 */
@Component({
  selector: 'app-recipe-card',
  template: `
    <h3 class="h6 mt-3">Recipe card</h3>
    @if (error(); as msg) {
      <p class="text-danger small" role="alert">{{ msg }}</p>
    } @else if (card(); as c) {
      <div class="d-flex flex-wrap gap-3 mb-3">
        @for (k of figures(); track k.label) {
          <div class="erp-kpi">
            <span class="erp-kpi__label">{{ k.label }}</span>
            <span class="erp-kpi__value">{{ k.value }}</span>
          </div>
        }
      </div>
      @if (c.missingCost.length > 0) {
        <p class="alert alert-warning small" role="status">
          No cost yet for {{ c.missingCost.join(', ') }}. The real cost is higher than shown.
        </p>
      }
      <div class="erp-table-wrap mb-3">
        <table class="erp-table">
          <caption class="visually-hidden">Cost of each ingredient</caption>
          <thead>
            <tr>
              <th scope="col">Ingredient</th>
              <th scope="col" class="num">In the dish</th>
              <th scope="col" class="num">Usable part</th>
              <th scope="col" class="num">Taken from stock</th>
              <th scope="col" class="num">Unit cost</th>
              <th scope="col" class="num">Cost</th>
            </tr>
          </thead>
          <tbody>
            @for (l of c.components; track l.productUid) {
              <tr>
                <td>{{ l.productName }}</td>
                <td class="num">{{ qty(l.quantity) }} {{ l.unitName }}</td>
                <td class="num">{{ qty(l.yieldPercent) }}%</td>
                <td class="num">{{ qty(l.usedQuantity) }} {{ l.unitName }}</td>
                <td class="num">{{ money(l.unitCost) }}</td>
                <td class="num">{{ money(l.cost) }}</td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    } @else {
      <output class="text-muted small d-block mb-3">Working out the cost…</output>
    }
  `,
})
export class RecipeCardComponent {
  private readonly products = inject(ProductService);
  private readonly session = inject(SessionStore);

  readonly productUid = input.required<string>();
  /** The recipe as saved; a new value means it changed. */
  readonly recipe = input.required<unknown>();

  readonly card = signal<RecipeCardDto | null>(null);
  readonly error = signal<string | null>(null);

  readonly figures = computed(() => {
    const c = this.card();
    if (!c) return [];
    const currency = c.currency ? ` (${c.currency})` : '';
    return [
      { label: `Selling price${currency}`, value: fmtMoneyOrDash(c.sellingPrice) },
      { label: 'Price without VAT', value: fmtMoneyOrDash(c.netPrice) },
      { label: 'Cost', value: fmtMoneyOrDash(c.cost) },
      { label: 'Left after cost', value: fmtMoneyOrDash(c.marginAmount) },
      { label: 'Food cost', value: fmtPercentOrDash(c.foodCostPercent) },
    ];
  });

  protected readonly money = fmtMoneyOrDash;
  protected readonly qty = fmtQuantity;

  constructor() {
    effect((onCleanup) => {
      this.recipe();
      const uid = this.productUid();
      const load = untracked(() => this.load(uid));
      onCleanup(() => load.unsubscribe());
    });
  }

  private load(uid: string): Subscription {
    this.error.set(null);
    return this.products.recipeCard(uid, this.session.activeBranchUid()).subscribe({
      next: (c) => this.card.set(c),
      error: (err: unknown) => this.error.set(serverMessage(err, 'Could not work out the cost of this recipe.')),
    });
  }
}
