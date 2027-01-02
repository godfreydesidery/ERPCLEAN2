import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { environment } from '../../../../environments/environment';
import { SILENT_ERROR } from '../../../core/api/http-context.tokens';

interface CostBasis {
  vatRegistered: boolean;
  standardRate: number;
  /** Without VAT, for the unit asked for; null when there is no price. */
  sellingPriceNet: number | null;
  currency: string | null;
}

/** A selling price still being typed on the same screen. */
export interface TypedPrice {
  amount: string;
  currency: string;
  includesVat: boolean;
}

/**
 * Under every box where a cost is typed (issue #598): whether to type it with or without VAT, and a
 * warning when the selling price without VAT is below it. It advises only; nothing is refused.
 */
@Component({
  selector: 'app-cost-hint',
  template: `
    @if (basis(); as b) {
      <div class="form-text small">
        {{ b.vatRegistered ? 'Type the cost without VAT.' : 'Type the full price you paid.' }}
      </div>
    }
    <div class="small text-danger" role="status">
      @if (belowCost(); as price) {
        <i class="bi bi-exclamation-triangle me-1" aria-hidden="true"></i>The selling price
        {{ basis()?.vatRegistered ? 'without VAT' : '' }} is {{ price }}, below this cost.
        @if (basis()?.vatRegistered) { Check that the cost has no VAT in it. }
      }
    </div>
  `,
})
export class CostHintComponent {
  private readonly http = inject(HttpClient);

  readonly cost = input<string | number | null | undefined>('');
  readonly currency = input<string | null | undefined>(null);
  /** Empty while the product is new: only the VAT advice shows then. */
  readonly productUid = input<string | null | undefined>('');
  readonly unitUid = input<string | null | undefined>('');
  /** Selling prices on this screen; when given they are checked instead of the saved one. */
  readonly typedPrices = input<readonly TypedPrice[] | null>(null);
  readonly vatStatus = input<string>('STANDARD');

  readonly basis = signal<CostBasis | null>(null);

  constructor() {
    effect((onCleanup) => {
      let params = new HttpParams();
      const product = this.typedPrices() === null ? this.productUid() : '';
      const unit = this.unitUid();
      if (product) params = params.set('productUid', product);
      if (product && unit) params = params.set('unitUid', unit);
      const sub = this.http
        .get<CostBasis | null>(`${environment.apiBaseUrl}/cost-basis`, {
          params,
          context: new HttpContext().set(SILENT_ERROR, true),
        })
        .subscribe({ next: (b) => this.basis.set(b), error: () => this.basis.set(null) });
      onCleanup(() => sub.unsubscribe());
    });
  }

  /** The selling price without VAT, worded, when it is below the typed cost; else null. */
  readonly belowCost = computed(() => {
    const b = this.basis();
    const cost = toNumber(this.cost());
    if (!b || !(cost > 0)) return null;
    const currency = this.currency();
    const typed = this.typedPrices();
    const prices: { net: number; currency: string | null }[] =
      typed === null
        ? b.sellingPriceNet === null
          ? []
          : [{ net: +b.sellingPriceNet, currency: b.currency }]
        : typed.map((p) => ({
            net:
              toNumber(p.amount) /
              (p.includesVat && b.vatRegistered && this.vatStatus() === 'STANDARD'
                ? 1 + +b.standardRate
                : 1),
            currency: p.currency,
          }));
    const low = prices
      .filter((p) => p.net > 0 && p.net < cost && (!currency || !p.currency || p.currency === currency))
      .sort((x, y) => x.net - y.net)[0];
    return low
      ? `${low.currency ?? ''} ${low.net.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`.trim()
      : null;
  });
}

function toNumber(v: string | number | null | undefined): number {
  return Number(String(v ?? '').replace(/,/g, '').trim() || NaN);
}
