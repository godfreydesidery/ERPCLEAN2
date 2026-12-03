import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe, NgClass } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Subject, debounceTime, distinctUntilChanged, of, switchMap } from 'rxjs';
import { AlertService } from '../../../../core/feedback/alert.service';
import { ConfirmService } from '../../../../core/feedback/confirm.service';
import { SessionStore } from '../../../../core/auth/session.store';
import { StockCountDto, StockCountLineDto } from './stock-count.model';
import { StockCountService } from './stock-count.service';
import { StockUnitOption, StockUnitOptionsService, packBreakdown, toBaseQty, unitFactor } from '../stock-units';
import { todayLocal } from '../../../../shared/date.util';
import { AppDatePipe } from '../../../../shared/app-date.pipe';
import { ProductService } from '../../products/product.service';
import { ProductModel } from '../../models/product.model';
import { ExportFormat } from '../../reporting/models/reporting.model';
import { downloadBlob } from '../../reporting/reporting.utils';

import { EnumLabelPipe } from '../../../../shared/enum-label.pipe';
/** Counts up to this many distinct products load their pack sizes up front; larger ones on focus. */
const EAGER_UNIT_PRODUCTS = 50;

/** A search this long with no line on the count offers to find the item and add it. */
const MIN_FIND_LENGTH = 2;

/** True when the line matches the search: code, description or any barcode (case-insensitive). */
export function lineMatches(line: StockCountLineDto, query: string): boolean {
  const q = query.trim().toLowerCase();
  if (!q) return true;
  return (
    (line.productCode ?? '').toLowerCase().includes(q) ||
    (line.productName ?? '').toLowerCase().includes(q) ||
    (line.barcodes ?? []).some((b) => b.toLowerCase().includes(q))
  );
}

/** True when the query IS the line's code or one of its barcodes — what a scanner sends. */
export function lineIsExactly(line: StockCountLineDto, query: string): boolean {
  const q = query.trim().toLowerCase();
  if (!q) return false;
  return (
    (line.productCode ?? '').toLowerCase() === q ||
    (line.barcodes ?? []).some((b) => b.toLowerCase() === q)
  );
}

/**
 * Stock Count detail page. Route: /admin/stock-counts/uid/:uid.
 *
 * States and actions per status:
 *  COUNTING  → editable countedQty per line (Enter action), Cancel
 *  COUNTING  → Post action (posting date) after at least one qty entered
 *  POSTED    → read-only; shows variance per line + GL entry uid
 *  CANCELLED → read-only
 *
 * Finding a line: one search box matches code, description or any barcode. A scanner (or Enter)
 * on an exact code/barcode jumps to that line's counted-qty field. While counting, an item that
 * is on the shelf but not on the count can be found and added (it is recorded, never refused).
 *
 * Blind count: a caller who may not post gets no system qty, variance or cost from the server
 * (valuesHidden), so those columns are not shown.
 */
@Component({
  selector: 'app-stock-count-detail',
  imports: [EnumLabelPipe, AppDatePipe, FormsModule, RouterLink, DecimalPipe, NgClass],
  templateUrl: './stock-count-detail.component.html',
  styleUrl: './stock-count-detail.component.scss',
})
export class StockCountDetailComponent {
  private readonly countService = inject(StockCountService);
  private readonly alerts = inject(AlertService);
  private readonly confirmDialog = inject(ConfirmService);
  private readonly unitOptions = inject(StockUnitOptionsService);
  private readonly products = inject(ProductService);
  protected readonly session = inject(SessionStore);

  readonly uid = input.required<string>();

  // ── Entity ────────────────────────────────────────────────────────────────────
  readonly count = signal<StockCountDto | null>(null);
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('loading');

  // ── Enter-count form state ────────────────────────────────────────────────────
  /** Map lineId → user-typed counted qty (string from number input) */
  readonly editedQtys = signal<Record<string, string>>({});
  /** Map lineId → reason code */
  readonly editedReasons = signal<Record<string, string>>({});
  /** STK-08: map lineId → unit the counted qty is typed in ('' = base unit). */
  readonly editedUnits = signal<Record<string, string>>({});
  /** productUid → its units (base first, then pack sizes), once loaded. */
  readonly unitsByProduct = signal<Record<string, StockUnitOption[]>>({});
  readonly entering = signal(false);
  readonly enterError = signal<string | null>(null);

  // ── Post form ─────────────────────────────────────────────────────────────────
  readonly showPostForm = signal(false);
  readonly postingDate = signal(todayLocal());
  readonly posting = signal(false);
  readonly postError = signal<string | null>(null);

  // ── Find a line / add a found item ────────────────────────────────────────────
  readonly lineQuery = signal('');
  /** Items matching the search that are not on the count (offered for adding). */
  readonly findResults = signal<ProductModel[]>([]);
  readonly finding = signal(false);
  readonly addingUid = signal<string | null>(null);
  readonly addError = signal<string | null>(null);
  private readonly find$ = new Subject<string>();

  // ── Export ────────────────────────────────────────────────────────────────────
  readonly exporting = signal(false);

  // ── Cancel ────────────────────────────────────────────────────────────────────
  readonly cancelling = signal(false);
  readonly cancelError = signal<string | null>(null);

  // ── Permissions ───────────────────────────────────────────────────────────────
  readonly canCreate = computed(() => this.session.hasPermission('STOCK.COUNT.CREATE'));
  readonly canPost   = computed(() => this.session.hasPermission('STOCK.COUNT.POST'));
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));

  // ── Derived ───────────────────────────────────────────────────────────────────
  readonly isCounting  = computed(() => this.count()?.status === 'COUNTING');
  readonly isPosted    = computed(() => this.count()?.status === 'POSTED');
  readonly isCancelled = computed(() => this.count()?.status === 'CANCELLED');
  /** Blind count: the server sent no system qty, variance or cost. */
  readonly valuesHidden = computed(() => this.count()?.valuesHidden === true);

  readonly filteredLines = computed(() => {
    const lines = this.count()?.lines ?? [];
    const q = this.lineQuery();
    return q.trim() ? lines.filter((l) => lineMatches(l, q)) : lines;
  });

  /** Offer to add a found item: counting, allowed, a real search, and no line matched it. */
  readonly offerFind = computed(
    () =>
      this.isCounting() &&
      this.canCreate() &&
      this.lineQuery().trim().length >= MIN_FIND_LENGTH &&
      this.filteredLines().length === 0,
  );

  constructor() {
    this.find$
      .pipe(
        debounceTime(300),
        distinctUntilChanged(),
        switchMap((q) => {
          const companyId = this.count()?.companyId;
          if (!companyId || q.trim().length < MIN_FIND_LENGTH) {
            this.finding.set(false);
            return of(null);
          }
          this.finding.set(true);
          return this.products.list(companyId, q.trim(), 0, 10);
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: (page) => {
          this.finding.set(false);
          this.findResults.set(
            (page?.rows ?? []).filter((p) => p.status !== 'ARCHIVED' && p.stockable !== false),
          );
        },
        error: () => {
          this.finding.set(false);
          this.findResults.set([]);
        },
      });
    queueMicrotask(() => this.init());
  }

  // ── Find a line ───────────────────────────────────────────────────────────────

  onLineQuery(q: string): void {
    this.lineQuery.set(q ?? '');
    this.addError.set(null);
    // Only look further afield when nothing on the count matches.
    if (this.offerFind()) {
      this.find$.next(this.lineQuery());
    } else {
      this.findResults.set([]);
      this.find$.next('');
    }
  }

  /**
   * Enter in the search box — what a barcode scanner sends after the code. An exact code or
   * barcode (or a single remaining match) jumps to that line's counted-qty field.
   */
  onLineQueryEnter(event: Event): void {
    event.preventDefault();
    const q = this.lineQuery();
    const matches = this.filteredLines();
    const exact = matches.find((l) => lineIsExactly(l, q));
    const target = exact ?? (matches.length === 1 ? matches[0] : undefined);
    if (target) this.focusQty(target.id);
  }

  clearLineQuery(): void {
    this.onLineQuery('');
  }

  /** True when the product is already a line on this count. */
  isOnCount(p: ProductModel): boolean {
    return (this.count()?.lines ?? []).some((l) => l.productUid === p.uid || l.productCode === p.code);
  }

  /** Add an item found on the shelf but not on the count, then jump to it. */
  addFoundItem(p: ProductModel): void {
    if (this.addingUid()) return;
    this.addError.set(null);
    this.addingUid.set(p.uid);
    this.countService.addLine(this.uid(), { productUid: p.uid }).subscribe({
      next: (updated) => {
        this.count.set(updated);
        this.mergeNewLines(updated);
        this.addingUid.set(null);
        this.findResults.set([]);
        const added = updated.lines.find((l) => l.productUid === p.uid || l.productCode === p.code);
        // Show just the new line, ready to count.
        this.lineQuery.set(p.code);
        this.alerts.success('Item added to the count', `${p.code} — ${p.name}`);
        if (added) {
          this.loadUnits(added.productUid);
          this.focusQty(added.id);
        }
      },
      error: (err) => {
        this.addError.set(this.messageFrom(err, 'Could not add the item to this count.'));
        this.addingUid.set(null);
      },
    });
  }

  /** Element id of a line's counted-qty input. */
  qtyInputId(lineId: string): string {
    return `count-qty-${lineId}`;
  }

  private focusQty(lineId: string): void {
    // After the table re-renders with the line visible.
    setTimeout(() => {
      const el = document.getElementById(this.qtyInputId(lineId)) as HTMLInputElement | null;
      el?.focus();
      el?.select();
    });
  }

  // ── Export ────────────────────────────────────────────────────────────────────

  exportCount(format: ExportFormat): void {
    const c = this.count();
    if (!c || this.exporting()) return;
    this.exporting.set(true);
    this.countService.export(this.uid(), format).subscribe({
      next: (blob) => {
        downloadBlob(blob, `stock-count-${c.countNumber}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: () => {
        this.alerts.error('Could not export the stock count.');
        this.exporting.set(false);
      },
    });
  }

  private init(): void {
    this.state.set('loading');
    this.countService.getByUid(this.uid()).subscribe({
      next: (c) => {
        this.count.set(c);
        this.state.set('idle');
        this.initEditedQtys(c);
        const products = [...new Set(c.lines.map((l) => l.productUid).filter((u): u is string => !!u))];
        if (products.length <= EAGER_UNIT_PRODUCTS) products.forEach((u) => this.loadUnits(u));
      },
      error: (err) => {
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error');
      },
    });
  }

  private initEditedQtys(c: StockCountDto): void {
    const qtys: Record<string, string> = {};
    const reasons: Record<string, string> = {};
    for (const line of c.lines) {
      qtys[line.id] = line.countedQty ?? '';
      reasons[line.id] = line.reasonCode ?? '';
    }
    this.editedQtys.set(qtys);
    this.editedReasons.set(reasons);
    // Saved quantities come back in base units, so every line starts again in the base unit.
    this.editedUnits.set({});
  }

  /** After adding a line: start the new line(s) empty, keep every quantity typed but not saved. */
  private mergeNewLines(c: StockCountDto): void {
    const qtys = { ...this.editedQtys() };
    const reasons = { ...this.editedReasons() };
    for (const line of c.lines) {
      if (!(line.id in qtys)) qtys[line.id] = line.countedQty ?? '';
      if (!(line.id in reasons)) reasons[line.id] = line.reasonCode ?? '';
    }
    this.editedQtys.set(qtys);
    this.editedReasons.set(reasons);
  }

  /** Loads a product's pack sizes once (cached app-wide); called eagerly or on focus. */
  loadUnits(productUid: string | null | undefined): void {
    if (!productUid || this.unitsByProduct()[productUid]) return;
    this.unitOptions.load(productUid).subscribe({
      next: (units) => this.unitsByProduct.update((m) => ({ ...m, [productUid]: units })),
      error: () => undefined,
    });
  }

  unitsFor(line: StockCountLineDto): StockUnitOption[] {
    return (line.productUid && this.unitsByProduct()[line.productUid]) || [];
  }

  onUnitChange(lineId: string, unitUid: string): void {
    this.editedUnits.update((m) => ({ ...m, [lineId]: unitUid }));
  }

  /** "= 48 Pieces" under a quantity typed in a pack size. */
  basePreview(line: StockCountLineDto): string {
    const units = this.unitsFor(line);
    const factor = unitFactor(units, this.editedUnits()[line.id] ?? '');
    const raw = this.editedQtys()[line.id];
    const n = Number(raw);
    if (factor === 1 || raw === '' || raw === undefined || !Number.isFinite(n)) return '';
    return `= ${toBaseQty(n, factor)} ${units[0]?.name ?? line.unitName ?? ''}`.trim();
  }

  /** "4 CTN + 7 PCS" for a base quantity on this line, when the product has a pack size. */
  packs(line: StockCountLineDto, baseQty: string | null): string {
    return packBreakdown(baseQty, this.unitsFor(line));
  }

  onQtyChange(lineId: string, val: unknown): void {
    this.editedQtys.update((m) => ({ ...m, [lineId]: val === null || val === undefined ? '' : String(val) }));
  }

  onReasonChange(lineId: string, val: string): void {
    this.editedReasons.update((m) => ({ ...m, [lineId]: val }));
  }

  // ── Enter counted quantities ──────────────────────────────────────────────────

  enterCount(): void {
    this.enterError.set(null);
    const qtys = this.editedQtys();
    const reasons = this.editedReasons();
    const units = this.editedUnits();
    const lines = (this.count()?.lines ?? [])
      .filter((l) => {
        const v = qtys[l.id];
        return v !== '' && v !== null && v !== undefined && !isNaN(Number(v));
      })
      .map((l) => ({
        lineId: l.id,
        countedQty: String(qtys[l.id]).trim(),
        reasonCode: reasons[l.id]?.trim() || undefined,
        // Omitted for the base unit; the server converts a pack size to base.
        ...(units[l.id] ? { unitUid: units[l.id] } : {}),
      }));

    if (lines.length === 0) {
      this.enterError.set('Enter at least one counted quantity.');
      return;
    }

    this.entering.set(true);
    this.countService.enterCount(this.uid(), { lines }).subscribe({
      next: (updated) => {
        this.count.set(updated);
        this.initEditedQtys(updated);
        this.entering.set(false);
        this.alerts.success('Counted quantities saved');
      },
      error: (err) => {
        this.enterError.set(this.messageFrom(err, 'Could not save counted quantities.'));
        this.entering.set(false);
      },
    });
  }

  // ── Post ──────────────────────────────────────────────────────────────────────

  togglePostForm(): void {
    this.showPostForm.update((v) => !v);
    this.postError.set(null);
  }

  submitPost(): void {
    this.postError.set(null);
    if (!this.postingDate()) { this.postError.set('Posting date is required.'); return; }

    this.posting.set(true);
    this.countService.post(this.uid(), this.postingDate()).subscribe({
      next: (updated) => {
        this.count.set(updated);
        this.initEditedQtys(updated);
        this.posting.set(false);
        this.showPostForm.set(false);
        this.alerts.success('Stock count posted', 'Variance journal created.');
      },
      error: (err) => {
        this.postError.set(this.messageFrom(err, 'Could not post stock count.'));
        this.posting.set(false);
      },
    });
  }

  // ── Cancel ────────────────────────────────────────────────────────────────────

  async cancelCount(): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: 'Cancel this stock count?',
      message: 'The count is cancelled and no stock adjustments will be posted from it.',
      confirmLabel: 'Cancel count',
      tone: 'danger',
    });
    if (!ok) return;
    this.cancelError.set(null);
    this.cancelling.set(true);
    this.countService.cancel(this.uid()).subscribe({
      next: () => {
        // Reload to get CANCELLED status
        this.countService.getByUid(this.uid()).subscribe({
          next: (updated) => {
            this.count.set(updated);
            this.cancelling.set(false);
            this.alerts.success('Stock count cancelled');
          },
          error: () => { this.cancelling.set(false); },
        });
      },
      error: (err) => {
        this.cancelError.set(this.messageFrom(err, 'Could not cancel stock count.'));
        this.cancelling.set(false);
      },
    });
  }

  // ── Display helpers ───────────────────────────────────────────────────────────

  varianceClass(varianceQty: string | null): string {
    if (!varianceQty) return '';
    const n = Number(varianceQty);
    if (n > 0) return 'text-success';
    if (n < 0) return 'text-danger';
    return 'text-muted';
  }

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
