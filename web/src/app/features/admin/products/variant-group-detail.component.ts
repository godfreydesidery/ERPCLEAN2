import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { PriceListDto, ProductModel, UnitOfMeasureDto } from '../models/product.model';
import {
  GridRow,
  ProductAttribute,
  ProductVariantService,
  Variant,
  VariantGroup,
  reasonFrom,
} from './product-variant.service';
import { PRODUCT_PICKER_SEARCH_SIZE, ProductService } from './product.service';

/** One new variant in the "Add variants" form. */
interface Draft {
  key: string;
  valueUids: string[];
  /** Null = the automatic name. */
  name: string | null;
  autoName: string;
  price: string;
  barcode: string;
}

interface Edit {
  price: string;
  barcode: string;
  generate: boolean;
}

const MAX_NEW = 200;
const MAX_SAVE = 1000;

const keyOf = (valueUids: string[]) => [...valueUids].sort().join('-');

/** One variant group: its products with prices and barcodes, and adding more (#489). */
@Component({
  selector: 'app-variant-group-detail',
  imports: [FormsModule, RouterLink, ModalComponent],
  templateUrl: './variant-group-detail.component.html',
})
export class VariantGroupDetailComponent {
  private readonly service = inject(ProductVariantService);
  private readonly products = inject(ProductService);
  private readonly alerts = inject(AlertService);
  private readonly confirmDialog = inject(ConfirmService);
  private readonly session = inject(SessionStore);

  /** From the route. */
  readonly uid = input.required<string>();

  readonly canManage = computed(() => this.session.hasPermission('PRODUCT.MANAGE'));
  readonly state = signal<'loading' | 'idle' | 'error'>('loading');
  readonly group = signal<VariantGroup | null>(null);
  readonly variants = computed(() => this.group()?.variants ?? []);
  readonly archived = computed(() => this.group()?.status !== 'ACTIVE');
  readonly busy = signal(false);
  readonly problem = signal('');

  // ── Prices and barcodes ──
  readonly priceLists = signal<PriceListDto[]>([]);
  readonly priceListUid = signal('');
  /** What was typed, by product uid. */
  readonly edits = signal<Record<string, Edit>>({});
  readonly bulkPrice = signal('');
  readonly changed = computed(() => this.gridRows().length);

  // ── Dialogs ──
  readonly dialog = signal<'' | 'add' | 'link' | 'rename'>('');
  readonly newName = signal('');
  /** The group's attributes with the values that can still be picked. */
  readonly attributes = signal<ProductAttribute[]>([]);
  readonly ticked = signal<string[]>([]);
  readonly typed = signal<Record<string, Partial<Draft>>>({});
  readonly newPrice = signal('');
  readonly units = signal<UnitOfMeasureDto[]>([]);
  readonly unitUid = signal('');
  readonly productSearch = signal('');
  readonly found = signal<ProductModel[]>([]);
  readonly picked = signal<{ uid: string; name: string } | null>(null);
  readonly linkValues = signal<Record<string, string | undefined>>({});

  /** Every combination of the ticked values that is not in the group yet. */
  readonly drafts = computed<Draft[]>(() => {
    const group = this.group();
    if (!group) return [];
    let combos: { uid: string; value: string }[][] = [[]];
    for (const a of this.attributes()) {
      const values = a.values.filter((v) => this.ticked().includes(v.uid));
      combos = combos.flatMap((c) => values.map((v) => [...c, v]));
    }
    const taken = new Set(this.variants().map((v) => keyOf(v.attributes.map((a) => a.valueUid))));
    return combos
      .filter((c) => c.length > 0 && !taken.has(keyOf(c.map((v) => v.uid))))
      .map((c) => {
        const valueUids = c.map((v) => v.uid);
        const key = keyOf(valueUids);
        const typed = this.typed()[key];
        return {
          key,
          valueUids,
          autoName: [group.name, ...c.map((v) => v.value)].join(' '),
          name: typed?.name ?? null,
          price: typed?.price ?? '',
          barcode: typed?.barcode ?? '',
        };
      });
  });

  constructor() {
    effect(() => {
      const uid = this.uid();
      untracked(() => this.load(uid));
    });
  }

  private load(uid: string): void {
    this.state.set('loading');
    this.service.getGroup(uid).subscribe({
      next: (g) => {
        this.group.set(g);
        this.state.set('idle');
        // Without the right to see price lists the page still works, only without prices.
        this.products.listPriceLists(g.companyId).subscribe({
          next: (lists) => {
            const active = lists.filter((l) => l.status === 'ACTIVE');
            this.priceLists.set(active);
            this.priceListUid.set((active.find((l) => l.isDefault) ?? active[0])?.uid ?? '');
          },
          error: () => this.priceLists.set([]),
        });
      },
      error: () => this.state.set('error'),
    });
  }

  // ── Prices and barcodes ──────────────────────────────────────────────────

  currentPrice(v: Variant): string {
    const amount = v.prices.find((p) => p.priceListUid === this.priceListUid())?.price.amount;
    // The server sends four decimals (265000.0000); show what a person would type.
    return amount == null || amount === '' ? '' : String(Number(amount));
  }

  /** What this variant's price is in: its own currency, then the list's. Blank = the company's. */
  currencyOf(v?: Variant): string {
    const saved = v?.prices.find((p) => p.priceListUid === this.priceListUid())?.price.currency;
    return saved ?? this.priceLists().find((l) => l.uid === this.priceListUid())?.currency ?? '';
  }

  priceOf(v: Variant): string {
    return this.edits()[v.productUid]?.price ?? this.currentPrice(v);
  }

  pickPriceList(uid: string): void {
    this.priceListUid.set(uid);
    // A price typed for one list must not be saved on another.
    for (const v of this.variants()) {
      if (this.edits()[v.productUid]) this.edit(v, { price: this.currentPrice(v) });
    }
  }

  edit(v: Variant, change: Partial<Edit>): void {
    this.edits.update((all) => ({
      ...all,
      [v.productUid]: {
        ...(all[v.productUid] ?? { price: this.currentPrice(v), barcode: '', generate: false }),
        ...change,
      },
    }));
  }

  applyPriceToAll(): void {
    const price = String(this.bulkPrice() ?? '').trim();
    if (!(Number(price) > 0)) {
      this.problem.set('Enter a price above zero.');
      return;
    }
    const saved = this.variants().filter((v) => this.currentPrice(v)).map((v) => this.currencyOf(v));
    if (new Set(saved).size > 1) {
      this.problem.set('These variants are priced in different currencies. Change them one by one.');
      return;
    }
    this.problem.set('');
    for (const v of this.variants()) this.edit(v, { price });
  }

  /** Only what differs from what is saved. */
  private gridRows(): GridRow[] {
    const rows: GridRow[] = [];
    for (const v of this.variants()) {
      const e = this.edits()[v.productUid];
      if (!e) continue;
      const row: GridRow = { productUid: v.productUid };
      const price = String(e.price ?? '').trim();
      if (price && Number(price) !== Number(this.currentPrice(v) || NaN)) row.price = price;
      if (!v.barcode && e.barcode.trim()) row.barcode = e.barcode.trim();
      else if (!v.barcode && e.generate) row.generateBarcode = true;
      if (row.price || row.barcode || row.generateBarcode) rows.push(row);
    }
    return rows;
  }

  saveGrid(): void {
    const rows = this.gridRows();
    if (rows.some((r) => r.price !== undefined && !(Number(r.price) > 0))) {
      this.problem.set('Every price must be above zero.');
      return;
    }
    if (rows.length > MAX_SAVE) {
      this.problem.set(`Save at most ${MAX_SAVE} changed variants at a time.`);
      return;
    }
    this.run(this.service.saveGrid(this.uid(), this.priceListUid() || undefined, rows), () => {
      this.edits.set({});
      this.bulkPrice.set('');
      this.alerts.success('Saved', `${rows.length} variant(s) updated.`);
    });
  }

  // ── Adding variants ──────────────────────────────────────────────────────

  openAdd(): void {
    this.typed.set({});
    this.ticked.set([]);
    this.newPrice.set('');
    this.openPicker('add');
    this.products.listUnits(this.group()!.companyId).subscribe({
      next: ({ rows }) => this.units.set(rows.filter((u) => u.status === 'ACTIVE')),
      error: () => this.units.set([]),
    });
    // Most often the new one is like the ones already there.
    const first = this.variants()[0];
    if (first) this.picked.set({ uid: first.productUid, name: first.name });
  }

  openLink(): void {
    this.linkValues.set({});
    this.openPicker('link');
  }

  private openPicker(dialog: 'add' | 'link'): void {
    this.problem.set('');
    this.productSearch.set('');
    this.found.set([]);
    this.picked.set(null);
    this.dialog.set(dialog);
    const group = this.group()!;
    this.service.listAttributes(group.companyId).subscribe({
      next: (all) =>
        this.attributes.set(
          group.attributes
            .map((a) => all.find((x) => x.uid === a.uid))
            .filter((a): a is ProductAttribute => !!a)
            .map((a) => ({ ...a, values: a.values.filter((v) => v.status === 'ACTIVE') })),
        ),
      error: (err: unknown) => this.problem.set(reasonFrom(err, 'Could not load the values.')),
    });
  }

  toggleValue(uid: string): void {
    this.ticked.update((t) => (t.includes(uid) ? t.filter((x) => x !== uid) : [...t, uid]));
  }

  type(d: Draft, change: Partial<Draft>): void {
    this.typed.update((all) => ({ ...all, [d.key]: { ...all[d.key], ...change } }));
  }

  priceNewOnes(): void {
    for (const d of this.drafts()) this.type(d, { price: String(this.newPrice() ?? '') });
  }

  findProducts(): void {
    const q = this.productSearch().trim();
    if (!q) return;
    this.products.list(this.group()!.companyId, q, 0, PRODUCT_PICKER_SEARCH_SIZE).subscribe({
      next: ({ rows }) => {
        this.found.set(rows);
        this.problem.set(rows.length ? '' : 'No product matches.');
      },
      error: (err: unknown) => this.problem.set(reasonFrom(err, 'Could not search.')),
    });
  }

  pickProduct(p: ProductModel): void {
    this.picked.set({ uid: p.uid, name: p.name });
    this.found.set([]);
  }

  generate(): void {
    const drafts = this.drafts();
    const source = this.picked();
    if (drafts.length === 0 || drafts.length > MAX_NEW) {
      this.problem.set(drafts.length ? `Create at most ${MAX_NEW} at a time.` : 'Tick at least one new value of each attribute.');
      return;
    }
    if (!source && !this.unitUid()) {
      this.problem.set('Choose a product to copy from, or a unit.');
      return;
    }
    const price = (d: Draft) => String(d.price ?? '').trim();
    if (drafts.some((d) => price(d) && !(Number(price(d)) > 0))) {
      this.problem.set('Every price must be above zero.');
      return;
    }
    this.run(
      this.service.generate(this.uid(), {
        ...(source ? { copyFromProductUid: source.uid } : { settings: { baseUnitUid: this.unitUid() } }),
        priceListUid: this.priceListUid() || undefined,
        variants: drafts.map((d) => ({
          valueUids: d.valueUids,
          name: d.name?.trim() || undefined,
          price: price(d) || undefined,
          barcode: d.barcode.trim() || undefined,
        })),
      }),
      () => {
        this.dialog.set('');
        this.alerts.success('Variants created', `${drafts.length} product(s) added.`);
      },
    );
  }

  link(): void {
    const product = this.picked();
    const values = this.attributes().map((a) => this.linkValues()[a.uid]).filter((v): v is string => !!v);
    if (!product || values.length !== this.attributes().length) {
      this.problem.set('Choose the product and one value for each attribute.');
      return;
    }
    this.run(this.service.link(this.uid(), product.uid, values), () => {
      this.dialog.set('');
      this.alerts.success('Product added to the group', product.name);
    });
  }

  setLinkValue(attributeUid: string, valueUid: string): void {
    this.linkValues.update((v) => ({ ...v, [attributeUid]: valueUid }));
  }

  async unlink(v: Variant): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: `Take ${v.name} out of this group?`,
      message: 'The product stays on sale with its price, stock and history. Only the grouping ends.',
      confirmLabel: 'Take out',
      tone: 'danger',
    });
    if (ok) this.run(this.service.unlink(this.uid(), v.productUid));
  }

  // ── The group itself ─────────────────────────────────────────────────────

  openRename(): void {
    this.problem.set('');
    this.newName.set(this.group()?.name ?? '');
    this.dialog.set('rename');
  }

  rename(): void {
    const name = this.newName().trim();
    if (!name) {
      this.problem.set('Enter a name.');
      return;
    }
    this.run(this.service.updateGroup(this.uid(), name, this.group()!.status), () => this.dialog.set(''));
  }

  async setArchived(archive: boolean): Promise<void> {
    const g = this.group()!;
    if (archive) {
      const ok = await this.confirmDialog.confirm({
        title: `Archive ${g.name}?`,
        message: 'Its products stay on sale, but the till shows them one by one again. You can restore it later.',
        confirmLabel: 'Archive',
        tone: 'danger',
      });
      if (!ok) return;
    }
    this.run(this.service.updateGroup(g.uid, g.name, archive ? 'ARCHIVED' : 'ACTIVE'));
  }

  private run(call: Observable<VariantGroup>, done?: () => void): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.problem.set('');
    call.subscribe({
      next: (g) => {
        this.busy.set(false);
        this.group.set(g);
        done?.();
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.problem.set(reasonFrom(err, 'Could not save. Please try again.'));
      },
    });
  }
}
