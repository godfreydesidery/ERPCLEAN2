import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';
import {
  PRICED_CYCLES,
  PRICE_ITEMS,
  PriceChange,
  PriceItemCode,
  PricedCycle,
  SubscriptionPrice,
} from './subscription.model';
import { SubscriptionService } from './subscription.service';

interface Cell {
  amount: number | null;
  currency: string;
}

/**
 * Platform console: the subscription price list (ADR-0075), item x billing cycle. Reading needs
 * ORG.CREATE (route guard); saving needs ORG.SUSPEND. Only changed cells are sent; a blank amount
 * removes that price. Prices exclude VAT.
 */
@Component({
  selector: 'app-subscription-prices',
  imports: [FormsModule, RouterLink],
  templateUrl: './subscription-prices.component.html',
  styleUrl: './tenant-list.component.scss',
})
export class SubscriptionPricesComponent implements OnInit {
  private readonly service = inject(SubscriptionService);
  private readonly session = inject(SessionStore);

  readonly items = PRICE_ITEMS;
  readonly cycles = PRICED_CYCLES;
  readonly canEdit = computed(() => this.session.hasPermission('ORG.SUSPEND'));

  readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  /** As last loaded from the server; changes are the cells that differ from this. */
  private readonly original = signal<Record<string, Cell>>({});
  readonly cells = signal<Record<string, Cell>>({});
  readonly submitted = signal(false);
  readonly saving = signal(false);
  readonly saveError = signal<string | null>(null);
  readonly saveOk = signal(false);

  readonly changes = computed<PriceChange[]>(() => this.diff());
  readonly errors = computed(() => {
    const errs: string[] = [];
    for (const c of this.changes()) {
      if (c.amount === null) continue;
      const name = `${this.itemLabel(c.itemCode)} ${this.cycleLabel(c.billingCycle)}`;
      if (!(c.amount > 0)) errs.push(`${name}: the amount must be more than 0.`);
      if (!/^[A-Z]{3}$/.test(c.currencyCode)) errs.push(`${name}: enter a 3-letter currency.`);
    }
    return errs;
  });

  ngOnInit(): void {
    this.load();
  }

  static key(item: PriceItemCode, cycle: PricedCycle): string {
    return `${item}|${cycle}`;
  }

  cell(item: PriceItemCode, cycle: PricedCycle): Cell {
    return this.cells()[SubscriptionPricesComponent.key(item, cycle)] ?? { amount: null, currency: 'TZS' };
  }

  setAmount(item: PriceItemCode, cycle: PricedCycle, value: unknown): void {
    const n = value === null || value === undefined || value === '' ? null : Number(value);
    this.patch(item, cycle, { amount: n === null || Number.isNaN(n) ? null : n });
  }

  setCurrency(item: PriceItemCode, cycle: PricedCycle, value: string | null): void {
    this.patch(item, cycle, { currency: (value ?? '').toUpperCase() });
  }

  itemLabel(code: PriceItemCode): string {
    return this.items.find((i) => i.code === code)?.label ?? code;
  }

  cycleLabel(code: PricedCycle): string {
    return this.cycles.find((c) => c.code === code)?.label ?? code;
  }

  load(): void {
    this.state.set('loading');
    this.service.prices().subscribe({
      next: (prices) => {
        this.applyPrices(prices);
        this.state.set('ready');
      },
      error: () => this.state.set('error'),
    });
  }

  save(): void {
    this.submitted.set(true);
    this.saveError.set(null);
    this.saveOk.set(false);
    if (this.saving() || this.changes().length === 0 || this.errors().length > 0) return;
    this.saving.set(true);
    this.service.savePrices(this.changes()).subscribe({
      next: (prices) => {
        this.saving.set(false);
        this.submitted.set(false);
        this.applyPrices(prices);
        this.saveOk.set(true);
      },
      error: (err) => {
        this.saving.set(false);
        const errors = (err as { error?: { errors?: string[] } })?.error?.errors;
        this.saveError.set(errors?.length ? errors.join(' ') : 'Could not save the prices.');
      },
    });
  }

  private patch(item: PriceItemCode, cycle: PricedCycle, change: Partial<Cell>): void {
    const key = SubscriptionPricesComponent.key(item, cycle);
    this.saveOk.set(false);
    this.cells.update((all) => ({ ...all, [key]: { ...this.cell(item, cycle), ...change } }));
  }

  private applyPrices(prices: SubscriptionPrice[]): void {
    const map: Record<string, Cell> = {};
    for (const p of prices) {
      map[SubscriptionPricesComponent.key(p.itemCode, p.billingCycle)] = {
        amount: p.amount,
        currency: p.currencyCode,
      };
    }
    this.original.set(map);
    this.cells.set({ ...map });
  }

  /** Cells whose amount or currency differ from the loaded list; blanking an existing price removes it. */
  private diff(): PriceChange[] {
    const out: PriceChange[] = [];
    const orig = this.original();
    const now = this.cells();
    for (const item of this.items) {
      for (const cycle of this.cycles) {
        const key = SubscriptionPricesComponent.key(item.code, cycle.code);
        const before = orig[key];
        const after = now[key];
        if (!after) continue;
        const currency = after.currency.trim().toUpperCase();
        if (after.amount === null) {
          if (before) out.push({ itemCode: item.code, billingCycle: cycle.code, currencyCode: before.currency, amount: null });
        } else if (!before || before.amount !== after.amount || before.currency !== currency) {
          out.push({ itemCode: item.code, billingCycle: cycle.code, currencyCode: currency, amount: after.amount });
        }
      }
    }
    return out;
  }
}
