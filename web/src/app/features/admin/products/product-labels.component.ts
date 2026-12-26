import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { forkJoin, from, of } from 'rxjs';
import { catchError, concatMap, map, toArray } from 'rxjs/operators';
import { blobErrorMessage } from '../../../core/api/blob-error';
import { todayLocal } from '../../../shared/date.util';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { PurchasesService } from '../purchases/purchases.service';
import { LabelKind, LabelRow, ProductLabelsService } from './product-labels.service';
import { reasonFrom } from './product-variant.service';
import { ProductService } from './product.service';

/** Limits the server also enforces. */
const MAX_COPIES = 1000;
const MAX_LABELS = 1200;
const MAX_PRODUCTS = 500;
const PAGE = 200;

/** Print shelf and barcode labels (#493). Route: /admin/products/labels, or ?grn=<uid>. */
@Component({
  selector: 'app-product-labels',
  imports: [FormsModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './product-labels.component.html',
})
export class ProductLabelsComponent implements OnInit {
  private readonly labels = inject(ProductLabelsService);
  private readonly products = inject(ProductService);
  private readonly purchases = inject(PurchasesService);
  private readonly organisations = inject(OrganisationService);
  private readonly companyService = inject(CompanyService);
  private readonly alerts = inject(AlertService);
  private readonly session = inject(SessionStore);

  /** Start from the items of this goods receipt. */
  readonly grn = input<string | undefined>(undefined);

  readonly companies = signal<{ id: string; uid: string; name: string }[]>([]);
  readonly companyId = signal('');
  readonly categories = signal<string[]>([]);
  readonly category = signal('');
  readonly search = signal('');
  readonly since = signal('');
  readonly today = todayLocal();
  /** Where the next part of a long list of changed prices starts; null = from the beginning. */
  readonly changedAfter = signal<string | null>(null);
  readonly kind = signal<LabelKind>('SHELF');
  readonly rows = signal<(LabelRow & { copies: number })[]>([]);
  readonly busy = signal(false);
  readonly message = signal('');

  readonly canManage = computed(() => this.session.hasPermission('PRODUCT.MANAGE'));
  readonly total = computed(() => this.rows().reduce((n, r) => n + r.copies, 0));
  readonly withoutBarcode = computed(() => this.rows().filter((r) => !r.barcode));
  readonly problem = computed(() => {
    if (this.total() > MAX_LABELS) return `Print at most ${MAX_LABELS} labels at a time.`;
    if (this.kind() === 'BARCODE' && this.withoutBarcode().length > 0) {
      return `${this.withoutBarcode().length} item(s) have no barcode. Give them one, or remove them.`;
    }
    return '';
  });

  ngOnInit(): void {
    this.organisations.current().subscribe({
      next: (org) =>
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            if (list.length > 0) this.setCompany(list[0].id);
            const grn = this.grn();
            if (grn) this.addFromReceipt(grn);
          },
          error: () => this.message.set('Could not load companies.'),
        }),
      error: () => this.message.set('Could not load companies.'),
    });
  }

  setCompany(id: string): void {
    this.companyId.set(id);
    this.rows.set([]);
    this.category.set('');
    this.changedAfter.set(null);
    this.products.listCategories(id).subscribe({
      next: (c) => this.categories.set(c),
      error: () => this.categories.set([]),
    });
  }

  addBySearch(): void {
    const q = this.search().trim();
    if (q) this.addFound(q, undefined);
  }

  addByCategory(): void {
    if (this.category()) this.addFound(undefined, this.category());
  }

  setSince(date: string): void {
    this.since.set(date);
    this.changedAfter.set(null);
  }

  /** Add the items whose price at this branch changed; a long list comes in parts. */
  addChanged(): void {
    if (!this.since()) return;
    const room = MAX_PRODUCTS - this.rows().length;
    if (room <= 0) {
      this.message.set('The list is full. Print these labels, then clear the list.');
      return;
    }
    const companyId = this.companyId();
    const next = this.changedAfter();
    this.busy.set(true);
    this.message.set('');
    this.labels.changedSince(companyId, this.since(), next, room).subscribe({
      next: (found) => {
        this.changedAfter.set(found.nextAfterId);
        if (found.productIds.length === 0) {
          this.busy.set(false);
          this.message.set(next ? 'There are no more changed prices.' : 'No prices changed since that date at this branch.');
          return;
        }
        if (found.nextAfterId) {
          this.message.set('There are more changed prices. Print these labels, clear the list, then choose Add next changed prices.');
        }
        this.addProducts(new Map(found.productIds.map((id) => [id, 1])));
      },
      error: (err: unknown) => this.fail(reasonFrom(err, 'Could not load the changed prices.')),
    });
  }

  private addFound(q: string | undefined, category: string | undefined): void {
    this.busy.set(true);
    this.message.set('');
    this.products.list(this.companyId(), q, 0, PAGE, false, category).subscribe({
      next: (page) => {
        if (page.rows.length === 0) {
          this.busy.set(false);
          this.message.set('No products found.');
          return;
        }
        if (page.meta.totalElements > page.rows.length) {
          this.message.set(`Only the first ${page.rows.length} of ${page.meta.totalElements} products were added.`);
        }
        this.addProducts(new Map(page.rows.map((p) => [p.id, 1])));
      },
      error: () => this.fail('Could not load products.'),
    });
  }

  private addFromReceipt(uid: string): void {
    this.busy.set(true);
    this.purchases.getReceiptByUid(uid).subscribe({
      next: (gr) => {
        if (gr.companyId !== this.companyId()) this.setCompany(gr.companyId);
        const copies = new Map<string, number>();
        for (const l of gr.lines ?? []) {
          // One label per base unit received; a part unit still needs one.
          copies.set(l.productId, (copies.get(l.productId) ?? 0) + Math.ceil(Number(l.qtyInBase)));
        }
        this.kind.set('BARCODE');
        this.addProducts(copies);
      },
      error: () => this.fail('Could not load the goods receipt.'),
    });
  }

  private addProducts(copies: Map<string, number>): void {
    const have = new Set(this.rows().map((r) => r.productId));
    const wanted = [...copies.keys()].filter((id) => !have.has(id));
    const ids = wanted.slice(0, MAX_PRODUCTS - have.size);
    if (ids.length < wanted.length) {
      this.message.set(`A sheet holds at most ${MAX_PRODUCTS} different products.`);
    }
    if (ids.length === 0) {
      this.busy.set(false);
      return;
    }
    // Ids travel in the URL, so a long list goes in several requests.
    const chunks: string[][] = [];
    for (let i = 0; i < ids.length; i += PAGE) chunks.push(ids.slice(i, i + PAGE));
    forkJoin(chunks.map((c) => this.labels.rows(this.companyId(), c))).subscribe({
      next: (parts) => {
        const rows = parts.flat();
        this.rows.update((old) => [
          ...old,
          ...rows.map((r) => ({ ...r, copies: this.clamp(copies.get(r.productId) ?? 1) })),
        ]);
        this.busy.set(false);
      },
      error: () => {
        this.changedAfter.set(null); // the part just fetched was not added, so start again
        this.fail('Could not load prices and barcodes.');
      },
    });
  }

  setCopies(uid: string, value: number | string): void {
    const copies = this.clamp(Number(value));
    this.rows.update((rows) => rows.map((r) => (r.productUid === uid ? { ...r, copies } : r)));
  }

  private clamp(n: number): number {
    return Number.isFinite(n) ? Math.min(MAX_COPIES, Math.max(1, Math.floor(n))) : 1;
  }

  remove(uid: string): void {
    this.rows.update((rows) => rows.filter((r) => r.productUid !== uid));
  }

  /** Give every listed item without a barcode an in-house one. */
  giveBarcodes(): void {
    this.busy.set(true);
    from(this.withoutBarcode())
      .pipe(
        concatMap((r) =>
          this.products.generateBarcode(r.productUid).pipe(
            map((b) => ({ uid: r.productUid, barcode: b.barcode as string | null })),
            catchError(() => of({ uid: r.productUid, barcode: null })),
          ),
        ),
        toArray(),
      )
      .subscribe((done) => {
        const byUid = new Map(done.filter((d) => d.barcode).map((d) => [d.uid, d.barcode]));
        this.rows.update((rows) =>
          rows.map((r) => ({ ...r, barcode: byUid.get(r.productUid) ?? r.barcode })),
        );
        this.busy.set(false);
        const failed = done.length - byUid.size;
        if (failed > 0) this.alerts.error(`${failed} item(s) could not be given a barcode.`);
      });
  }

  print(): void {
    if (this.rows().length === 0 || this.problem()) return;
    this.busy.set(true);
    const items = this.rows().map((r) => ({ productUid: r.productUid, copies: r.copies }));
    this.labels.pdf(this.companyId(), this.kind(), items).subscribe({
      next: (blob) => {
        this.busy.set(false);
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = 'labels.pdf';
        a.click();
        URL.revokeObjectURL(url);
      },
      error: async (err: unknown) => this.fail(await blobErrorMessage(err, 'Could not make the labels.')),
    });
  }

  private fail(text: string): void {
    this.busy.set(false);
    this.message.set(text);
  }
}
