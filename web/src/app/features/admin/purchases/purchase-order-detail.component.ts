import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, computed, DestroyRef, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SupplierModel } from '../models/party.model';
import { SupplierService } from '../parties/supplier.service';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { debounceTime, distinctUntilChanged, Subject, switchMap } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { blobErrorMessage } from '../../../core/api/blob-error';
import { ProductModel, UnitOfMeasureDto } from '../models/product.model';
import { LocationOnHandRowDto } from '../models/stock.model';
import {
  AddPurchaseOrderLineRequest,
  PoApprovalStatus,
  PurchaseOrderDto,
  PurchaseOrderLineDto,
  PurchaseSettingsDto,
  VoidPurchaseOrderRequest,
} from '../models/purchases.model';
import { ProductService } from '../products/product.service';
import { StockService } from '../stock/stock.service';
import { DocumentsService } from '../documents/documents.service';
import {
  PurchaseCostSource,
  PurchaseCostSuggestionDto,
  PurchasesService,
} from './purchases.service';
import { PurchaseSettingsService } from './settings/purchase-settings.service';
import { AppDatePipe } from '../../../shared/app-date.pipe';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { formatMoney } from '../../../shared/money.util';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';
import { CostHintComponent } from '../products/cost-hint.component';
type LoadState = 'loading' | 'idle' | 'error';

/**
 * Purchase Order detail + lifecycle screen. Route: /admin/purchase-orders/uid/:uid.
 * Header: status, order number, supplier, totals.
 * Lines panel (DRAFT only): add/edit/remove lines — product + unit picker, qty, unit cost.
 * Actions:
 *   DRAFT  → Submit for Approval (when approval gate enabled + total >= threshold),
 *             Place (PURCHASE.ORDER.CREATE — only when APPROVED or no approval required),
 *             Void (PURCHASE.ORDER.VOID)
 *   ORDERED / PARTIALLY_RECEIVED → Receive (link to GR create), Close, Void
 *   RECEIVED → Close, Void
 *   CLOSED / VOID → read-only
 * Received / outstanding qty shown per line from server DTO fields — no client computation.
 *
 * Approval status note: the backend PurchaseOrderDto emits `approvalStatus`, reconciled from the
 * approval engine on every fetch (loadPo/refetchPo) — so reloading an approved/rejected PO reflects
 * the persisted decision, even in a fresh session. The component also fetches PurchaseSettings to
 * decide whether to show the Submit-for-Approval button. A local signal (localApprovalStatus) is
 * set optimistically to PENDING right after a successful submit (before the refetch round-trip
 * resolves) so the banner appears instantly; effectiveApprovalStatus always prefers the DTO field
 * once it is available, so the persisted server truth wins.
 */
@Component({
  selector: 'app-purchase-order-detail',
  imports: [CostHintComponent, RequiredFieldsDirective, ModalComponent, EnumLabelPipe, AppDatePipe, FormsModule, RouterLink, DecimalPipe],
  templateUrl: './purchase-order-detail.component.html',
  styleUrl: './purchase-order-detail.component.scss',
})
export class PurchaseOrderDetailComponent {
  readonly fmtMoney = formatMoney;
  private readonly purchasesService = inject(PurchasesService);
  private readonly purchaseSettingsService = inject(PurchaseSettingsService);
  private readonly productService = inject(ProductService);
  private readonly stockService = inject(StockService);
  private readonly supplierService = inject(SupplierService);
  private readonly documentsService = inject(DocumentsService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);
  private readonly destroyRef = inject(DestroyRef);

  /** Route input via withComponentInputBinding. */
  readonly uid = input.required<string>();

  // ── PO header ──────────────────────────────────────────────────────────────
  readonly po = signal<PurchaseOrderDto | null>(null);
  readonly poState = signal<LoadState>('loading');

  // ── Purchase Settings (approval gate) ──────────────────────────────────────
  /** Null = not yet loaded or unavailable; loaded once on init. */
  readonly purchaseSettings = signal<PurchaseSettingsDto | null>(null);

  /**
   * Local approval-status mirror. Seeded from po().approvalStatus on load, and set optimistically
   * when the user submits for approval in this session (ahead of the refetch confirming it).
   */
  readonly localApprovalStatus = signal<PoApprovalStatus | null>(null);

  // ── Lines ──────────────────────────────────────────────────────────────────
  readonly lines = signal<PurchaseOrderLineDto[]>([]);
  readonly linesState = signal<LoadState>('loading');
  readonly rowBusyLineUid = signal<string | null>(null);

  // ── Add-line form ──────────────────────────────────────────────────────────
  readonly productSearchQ = signal('');
  readonly productResults = signal<ProductModel[]>([]);
  readonly selectedProduct = signal<{ uid: string; label: string } | null>(null);
  readonly lineUnits = signal<UnitOfMeasureDto[]>([]);
  readonly lineUnitsState = signal<'idle' | 'loading' | 'error'>('idle');
  readonly newLineUnitUid = signal('');
  readonly newLineQty = signal('');
  readonly newLineUnitCost = signal('');
  readonly newLineNote = signal('');
  readonly addingLine = signal(false);
  readonly lineFormError = signal<string | null>(null);

  // ── Unit-cost suggestion (SAM client feedback 2026-08) ─────────────────────
  /**
   * The suggested unit cost for the currently picked product + unit, or null when the system holds
   * no price for it. A default, never a lock: it pre-fills the cost box, which stays fully editable,
   * and nothing is suggested when nothing was found (the field is left blank, no error shown).
   */
  readonly costSuggestion = signal<PurchaseCostSuggestionDto | null>(null);
  /** True while the cost box still holds the suggested figure — cleared as soon as the buyer types. */
  private readonly costPrefilled = signal(false);
  /** Guards against a slow lookup landing after a newer product/unit pick. */
  private suggestionRequest = 0;

  // ── Stock on hand for the picked product (Kilimanjaro 2026-09-12 #2) ──────────
  /**
   * Per-location on-hand for the product currently in the add-line form. The buyer was ordering
   * blind: nothing on this screen said how much of the item the company already holds.
   *
   * <p>A hint, never a gate — it neither blocks nor changes the line. 'unavailable' is a real
   * state, not an error: the lookup is gated STOCK.VIEW, which every seeded buying role
   * (PROCUREMENT_OFFICER, PROCUREMENT_MANAGER) holds, but a hand-built role might not. Such a
   * caller gets 403 and simply sees nothing here, rather than a banner over a form that works.
   */
  readonly stockRows = signal<LocationOnHandRowDto[] | null>(null);
  readonly stockState = signal<'idle' | 'loading' | 'ready' | 'unavailable'>('idle');
  private stockRequest = 0;

  /** Σ on-hand across every location holding it, in the product's base unit. */
  readonly stockTotal = computed(() => {
    const rows = this.stockRows();
    if (!rows) return null;
    return rows.reduce((sum, r) => sum + (+r.quantity || 0), 0);
  });

  /**
   * The base unit the total is expressed in. "12" means nothing on its own — 12 bottles and
   * 12 crates are different orders.
   */
  readonly stockUnitLabel = computed(() => this.stockRows()?.[0]?.unitLabel ?? null);

  /** Locations actually holding any, so the buyer can see it is all in the wrong branch. */
  readonly stockByLocation = computed(() =>
    (this.stockRows() ?? []).filter((r) => (+r.quantity || 0) !== 0));

  private readonly productSearch$ = new Subject<string>();

  // ── Place ──────────────────────────────────────────────────────────────────
  readonly placing = signal(false);
  readonly placeError = signal<string | null>(null);

  // ── Submit for Approval ────────────────────────────────────────────────────
  readonly submitting = signal(false);
  readonly submitError = signal<string | null>(null);

  // ── Close ──────────────────────────────────────────────────────────────────
  readonly closing = signal(false);
  readonly closeError = signal<string | null>(null);

  // ── Void ──────────────────────────────────────────────────────────────────
  readonly showVoidForm = signal(false);
  readonly voidReason = signal('');
  readonly voiding = signal(false);
  readonly voidError = signal<string | null>(null);

  // ── Change supplier (DRAFT only) ───────────────────────────────────────────
  readonly showChangeSupplier = signal(false);
  readonly supplierSearchQ = signal('');
  readonly supplierResults = signal<SupplierModel[]>([]);
  readonly pickedSupplier = signal<{ uid: string; label: string } | null>(null);
  readonly confirmSupplier = signal(false);
  readonly changingSupplier = signal(false);
  readonly supplierError = signal<string | null>(null);
  private readonly supplierSearch$ = new Subject<string>();

  // ── Print PDF ────────────────────────────────────────────────────────────
  readonly printing = signal(false);
  readonly printError = signal<string | null>(null);

  // ── Permissions ────────────────────────────────────────────────────────────
  readonly canCreate = computed(() => this.session.hasPermission('PURCHASE.ORDER.CREATE'));
  readonly canVoid = computed(() => this.session.hasPermission('PURCHASE.ORDER.VOID'));
  readonly canReceive = computed(() => this.session.hasPermission('PURCHASE.RECEIVE'));
  readonly canPrint = computed(() => this.session.hasPermission('DOCUMENT.RENDER'));

  // ── Derived state ──────────────────────────────────────────────────────────
  readonly isDraft = computed(() => this.po()?.status === 'DRAFT');
  readonly isOrdered = computed(() => this.po()?.status === 'ORDERED');
  readonly isPartiallyReceived = computed(() => this.po()?.status === 'PARTIALLY_RECEIVED');
  readonly isReceived = computed(() => this.po()?.status === 'RECEIVED');
  readonly isClosed = computed(() => this.po()?.status === 'CLOSED');
  readonly isVoid = computed(() => this.po()?.status === 'VOID');

  readonly isReceivable = computed(() =>
    this.isOrdered() || this.isPartiallyReceived() || this.isReceived(),
  );
  readonly isCloseable = computed(() =>
    this.isOrdered() || this.isPartiallyReceived() || this.isReceived(),
  );
  readonly isVoidable = computed(() => !this.isClosed() && !this.isVoid());

  readonly orderLabel = computed(() => {
    const p = this.po();
    if (!p) return '';
    return p.orderNumber ?? 'DRAFT';
  });

  /**
   * "Change supplier": DRAFT only, and not while the order is under approval (the server refuses
   * that too — this just avoids offering a dead button), and only to PO creators.
   */
  readonly canChangeSupplier = computed(() => {
    if (!this.isDraft() || !this.canCreate()) return false;
    const status = this.effectiveApprovalStatus();
    return status !== 'PENDING' && status !== 'APPROVED';
  });

  readonly hasLines = computed(() => this.lines().length > 0);

  /**
   * True when the suggested price is in a different currency from the order. No conversion is
   * attempted anywhere — the buyer is simply told, so a figure from a foreign-currency quote is
   * never mistaken for an order-currency amount.
   */
  readonly costCurrencyMismatch = computed(() => {
    const suggestion = this.costSuggestion();
    const orderCurrency = this.po()?.currency;
    if (!suggestion || !orderCurrency) return false;
    return suggestion.currency !== orderCurrency;
  });

  /**
   * The effective approval status: prefer the field from the PO DTO — the persisted, reconciled
   * status — falling back to the locally tracked signal only for the brief window between a
   * successful submit and the refetch that confirms it from the server.
   */
  readonly effectiveApprovalStatus = computed<PoApprovalStatus | null>(() => {
    const fromDto = this.po()?.approvalStatus;
    if (fromDto) return fromDto;
    return this.localApprovalStatus();
  });

  /**
   * True when the approval gate is enabled and the PO's current total meets or exceeds the
   * threshold. BigDecimal comes as a JSON string from the wire — coerce with Number() before
   * comparing. If settings are unavailable, returns false (fail-safe: don't block "Place").
   */
  readonly requiresApproval = computed(() => {
    const settings = this.purchaseSettings();
    const po = this.po();
    if (!settings || !po) return false;
    if (!settings.poApprovalEnabled) return false;
    const threshold = Number(settings.poApprovalThresholdAmount);
    const total = Number(po.orderTotalAmount);
    return Number.isFinite(total) && Number.isFinite(threshold) && total >= threshold;
  });

  /**
   * DRAFT POs show "Submit for Approval" when the gate requires it AND the order isn't already
   * pending or approved.
   */
  readonly showSubmitForApproval = computed(() => {
    if (!this.isDraft() || !this.canCreate()) return false;
    if (!this.requiresApproval()) return false;
    const status = this.effectiveApprovalStatus();
    return status !== 'PENDING' && status !== 'APPROVED';
  });

  /**
   * "Place Order" is available on DRAFT when: no approval is required, OR approval has been
   * granted (APPROVED). Hidden while PENDING or REJECTED.
   */
  readonly canPlace = computed(() => {
    if (!this.isDraft() || !this.hasLines() || !this.canCreate()) return false;
    if (!this.requiresApproval()) return true;
    return this.effectiveApprovalStatus() === 'APPROVED';
  });

  /**
   * Display-only: an in-tolerance over-receipt leaves the server's outstanding negative (e.g. -5).
   * Show that as "0 (5 over)" so a storekeeper reads "delivered 5 over, within tolerance" rather
   * than a bare minus sign that looks like a broken subtraction. Formatting only — no computation.
   */
  outstandingLabel(line: PurchaseOrderLineDto): string {
    if (line.outstandingQtyInBase === null || line.outstandingQtyInBase === undefined) return '';
    // PUR-01 / LUI-02: shown under the line's unit, so convert from base (crates, not bottles).
    const o = this.inLineUnit(line, line.outstandingQtyInBase);
    if (Number.isFinite(o) && o < 0) return `0 (${-o} over)`;
    return String(o);
  }

  /** Received so far, in the line's unit (the DTO carries it in base units). */
  receivedLabel(line: PurchaseOrderLineDto): string {
    if (line.receivedQtyInBase === null || line.receivedQtyInBase === undefined) return '';
    return String(this.inLineUnit(line, line.receivedQtyInBase));
  }

  /** A base quantity in the line's unit: base × orderedQty ÷ orderedQtyInBase. */
  private inLineUnit(line: PurchaseOrderLineDto, baseQty: string | number): number {
    const ordered = Number(line.orderedQty);
    const orderedBase = Number(line.orderedQtyInBase);
    const factor = ordered > 0 && orderedBase > 0 ? orderedBase / ordered : 1;
    return Number((Number(baseQty) / factor).toFixed(6));
  }

  constructor() {
    this.productSearch$
      .pipe(
        debounceTime(300),
        distinctUntilChanged(),
        switchMap((q) => {
          const companyId = this.po()?.companyId;
          if (!companyId || !q.trim()) { this.productResults.set([]); return []; }
          return this.productService.list(companyId, q.trim(), 0, 10);
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: ({ rows }) => this.productResults.set(rows.filter((r) => r.status !== 'ARCHIVED')),
        error: () => this.productResults.set([]),
      });

    this.supplierSearch$
      .pipe(
        debounceTime(300),
        distinctUntilChanged(),
        switchMap((q) => {
          const companyId = this.po()?.companyId;
          if (!companyId || !q.trim()) { this.supplierResults.set([]); return []; }
          return this.supplierService.list(companyId, q.trim(), 0, 10);
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: ({ rows }) => this.supplierResults.set(rows.filter((s) => s.status === 'ACTIVE')),
        error: () => this.supplierResults.set([]),
      });

    queueMicrotask(() => this.init());
  }

  private init(): void {
    this.loadPo();
    this.loadLines();
    this.loadSettings();
  }

  // ── PO ─────────────────────────────────────────────────────────────────────

  private loadPo(): void {
    this.poState.set('loading');
    this.purchasesService.getOrderByUid(this.uid()).subscribe({
      next: (po) => {
        this.po.set(po);
        this.poState.set('idle');
        // Seed the local approval status from the reconciled DTO field.
        if (po.approvalStatus) {
          this.localApprovalStatus.set(po.approvalStatus);
        }
      },
      error: () => this.poState.set('error'),
    });
  }

  private refetchPo(): void {
    this.purchasesService.getOrderByUid(this.uid()).subscribe({
      next: (po) => {
        this.po.set(po);
        if (po.approvalStatus) {
          this.localApprovalStatus.set(po.approvalStatus);
        }
      },
      error: () => undefined,
    });
  }

  // ── Settings (approval gate) ───────────────────────────────────────────────

  private loadSettings(): void {
    const companyUid = this.session.user()?.activeCompanyUid;
    if (!companyUid) return;
    this.purchaseSettingsService.getByCompany(companyUid).subscribe({
      next: (s) => this.purchaseSettings.set(s),
      // Non-critical: if settings fail to load, approval logic falls back to "not required"
      // (fail-safe) — the user can still place the order; backend enforces the gate regardless.
      error: () => undefined,
    });
  }

  // ── Lines ──────────────────────────────────────────────────────────────────

  loadLines(): void {
    this.linesState.set('loading');
    this.purchasesService.listOrderLines(this.uid()).subscribe({
      next: (rows) => {
        this.lines.set(rows);
        this.linesState.set('idle');
      },
      error: () => this.linesState.set('error'),
    });
  }

  private loadUnitsForProduct(productUid: string): void {
    this.lineUnits.set([]);
    this.newLineUnitUid.set('');
    this.lineUnitsState.set('loading');
    this.productService.listProductUnits(productUid).subscribe({
      next: (units) => {
        this.lineUnits.set(units);
        this.lineUnitsState.set('idle');
        // Default-select the first returned unit (the base unit).
        if (units.length > 0) {
          this.newLineUnitUid.set(units[0].uid);
          this.loadCostSuggestion(units[0].uid);
        }
      },
      error: () => this.lineUnitsState.set('error'),
    });
  }

  onProductSearchChange(q: string): void {
    this.productSearchQ.set(q);
    this.selectedProduct.set(null);
    this.newLineUnitUid.set('');
    this.lineUnits.set([]);
    this.clearCostSuggestion();
    this.clearStockOnHand();
    this.productSearch$.next(q);
  }

  selectProduct(product: ProductModel): void {
    this.selectedProduct.set({ uid: product.uid, label: `${product.code} — ${product.name}` });
    this.productResults.set([]);
    this.productSearchQ.set(`${product.code} — ${product.name}`);
    this.loadUnitsForProduct(product.uid);
    this.loadStockOnHand(product.uid);
  }

  /** Prices are per unit, so a new unit invalidates the current suggestion — look it up again. */
  onLineUnitChange(unitUid: string): void {
    this.newLineUnitUid.set(unitUid);
    this.loadCostSuggestion(unitUid);
  }

  /**
   * Once the buyer edits the cost, it is theirs: a later suggestion may still be shown as a hint,
   * but it no longer overwrites what they typed.
   */
  onUnitCostChange(value: unknown): void {
    this.newLineUnitCost.set(this.asStr(value));
    this.costPrefilled.set(false);
  }

  // ── Unit-cost suggestion ───────────────────────────────────────────────────

  /**
   * Fetch the suggested unit cost for the picked product + unit and pre-fill the cost box with it.
   * Only an empty box is filled, so a figure the buyer typed is never overwritten. Nothing found
   * (or a failed lookup) shows no hint and no error — the box simply stays blank.
   */
  private loadCostSuggestion(unitUid: string): void {
    const productUid = this.selectedProduct()?.uid;
    this.costSuggestion.set(null);
    // Anything WE filled in belongs to the previous product/unit — drop it before looking the new
    // one up, so a carton price can never linger on a line that is now ordered per piece.
    if (this.costPrefilled()) {
      this.newLineUnitCost.set('');
      this.costPrefilled.set(false);
    }
    if (!productUid || !unitUid) return;

    const request = ++this.suggestionRequest;
    this.purchasesService.costSuggestion(this.uid(), productUid, unitUid).subscribe({
      next: (suggestion) => {
        if (request !== this.suggestionRequest) return;   // a newer pick already superseded this
        this.costSuggestion.set(suggestion);
        if (suggestion && this.asStr(this.newLineUnitCost()) === '') {
          this.newLineUnitCost.set(String(suggestion.amount));
          this.costPrefilled.set(true);
        }
      },
      error: () => {
        if (request === this.suggestionRequest) this.costSuggestion.set(null);
      },
    });
  }

  private clearCostSuggestion(): void {
    this.suggestionRequest++;
    this.costSuggestion.set(null);
    // Drop the box too when the figure in it is OURS: otherwise switching product leaves the old
    // product's price sitting in a non-empty box, which then blocks the new product's suggestion
    // from ever being applied — the line would be added at the previous product's price.
    if (this.costPrefilled()) this.newLineUnitCost.set('');
    this.costPrefilled.set(false);
  }

  // ── Stock on hand ─────────────────────────────────────────────────

  /**
   * Look up what the company already holds of the picked product. Race-guarded the same way as the
   * cost suggestion: a slow answer for a product the buyer has already moved on from is dropped,
   * never shown against the new one.
   *
   * <p>Any failure is silent. An empty list is NOT a failure — it means none is held, which is
   * exactly the answer a buyer about to order needs, so it renders as zero rather than as nothing.
   */
  private loadStockOnHand(productUid: string): void {
    const companyId = this.po()?.companyId;
    this.stockRows.set(null);
    if (!companyId) {
      this.stockState.set('idle');
      return;
    }

    const request = ++this.stockRequest;
    this.stockState.set('loading');
    this.stockService.listOnHandByProduct(productUid, companyId).subscribe({
      next: (rows) => {
        if (request !== this.stockRequest) return;   // superseded by a newer pick
        this.stockRows.set(rows);
        this.stockState.set('ready');
      },
      error: () => {
        if (request !== this.stockRequest) return;
        this.stockRows.set(null);
        this.stockState.set('unavailable');
      },
    });
  }

  private clearStockOnHand(): void {
    this.stockRequest++;
    this.stockRows.set(null);
    this.stockState.set('idle');
  }

  /** Friendly provenance wording for the hint under the cost box. */
  costSourceLabel(source: PurchaseCostSource): string {
    switch (source) {
      case 'LAST_QUOTE':
        return 'From the last quote';
      case 'LAST_PURCHASE':
        return 'From the last purchase';
      case 'PRODUCT_COST':
        return 'From the product cost price';
    }
  }

  /** Coerce a number-typed-input signal value to a trimmed string (ngModel on type="number"
   *  emits a number, so raw .trim() throws; the backend takes qty/cost as strings on the wire). */
  private asStr(v: unknown): string {
    return v === null || v === undefined ? '' : String(v).trim();
  }

  addLine(): void {
    const selected = this.selectedProduct();
    const unitUid = this.newLineUnitUid();
    const qty = this.asStr(this.newLineQty());
    const cost = this.asStr(this.newLineUnitCost());

    if (!selected) { this.lineFormError.set('Select a product.'); return; }
    if (!unitUid) { this.lineFormError.set('Select a unit.'); return; }
    if (!qty || Number.isNaN(Number(qty)) || Number(qty) <= 0) {
      this.lineFormError.set('Enter a valid quantity greater than zero.');
      return;
    }
    if (!cost || Number.isNaN(Number(cost)) || Number(cost) < 0) {
      this.lineFormError.set('Enter a valid unit cost (zero or positive).');
      return;
    }

    this.addingLine.set(true);
    this.lineFormError.set(null);

    const request: AddPurchaseOrderLineRequest = {
      productUid: selected.uid,
      unitUid,
      orderedQty: qty,
      unitCostAmount: cost,
      note: this.newLineNote().trim() || undefined,
    };

    this.purchasesService.addLine(this.uid(), request).subscribe({
      next: () => {
        this.selectedProduct.set(null);
        this.productSearchQ.set('');
        this.productResults.set([]);
        this.newLineUnitUid.set('');
        this.newLineQty.set('');
        this.newLineUnitCost.set('');
        this.newLineNote.set('');
        this.clearCostSuggestion();
        this.clearStockOnHand();
        this.addingLine.set(false);
        this.alerts.success('Line added');
        this.loadLines();
        this.refetchPo();
      },
      error: (err) => {
        this.lineFormError.set(this.messageFrom(err, 'Could not add line.'));
        this.addingLine.set(false);
      },
    });
  }

  removeLine(line: PurchaseOrderLineDto): void {
    if (this.rowBusyLineUid() !== null) return;
    this.rowBusyLineUid.set(line.uid);
    this.purchasesService.removeLine(this.uid(), line.uid).subscribe({
      next: () => {
        this.rowBusyLineUid.set(null);
        this.alerts.success('Line removed');
        this.loadLines();
        this.refetchPo();
      },
      error: () => this.rowBusyLineUid.set(null),
    });
  }

  // ── Submit for Approval ────────────────────────────────────────────────────

  submitForApproval(): void {
    if (this.submitting()) return;
    this.submitting.set(true);
    this.submitError.set(null);
    this.purchasesService.submitForApproval(this.uid()).subscribe({
      next: () => {
        this.submitting.set(false);
        this.alerts.success('Order submitted for approval');
        // Optimistic local update — refetchPo() below reconciles it against the persisted status.
        this.localApprovalStatus.set('PENDING');
        this.refetchPo();
      },
      error: (err) => {
        this.submitError.set(this.messageFrom(err, 'Could not submit order for approval.'));
        this.submitting.set(false);
      },
    });
  }

  // ── Place ──────────────────────────────────────────────────────────────────

  place(): void {
    if (this.placing()) return;
    this.placing.set(true);
    this.placeError.set(null);
    this.purchasesService.placeOrder(this.uid()).subscribe({
      next: () => {
        this.placing.set(false);
        this.alerts.success('Order placed');
        this.loadPo();
      },
      error: (err) => {
        this.placeError.set(this.messageFrom(err, 'Could not place order.'));
        this.placing.set(false);
      },
    });
  }

  // ── Change supplier ────────────────────────────────────────────────────────

  openChangeSupplier(): void {
    this.supplierSearchQ.set('');
    this.supplierResults.set([]);
    this.pickedSupplier.set(null);
    this.confirmSupplier.set(false);
    this.supplierError.set(null);
    this.showChangeSupplier.set(true);
  }

  closeChangeSupplier(): void {
    if (this.changingSupplier()) return;
    this.showChangeSupplier.set(false);
  }

  onSupplierSearchChange(q: string): void {
    this.supplierSearchQ.set(q);
    this.pickedSupplier.set(null);
    this.confirmSupplier.set(false);
    this.supplierSearch$.next(q);
  }

  pickSupplier(s: SupplierModel): void {
    const label = `${s.code} — ${s.displayName}`;
    this.pickedSupplier.set({ uid: s.uid, label });
    this.supplierSearchQ.set(label);
    this.supplierResults.set([]);
    this.supplierError.set(null);
  }

  /** First click asks for confirmation (the order's payment terms follow the new supplier). */
  askChangeSupplier(): void {
    if (!this.pickedSupplier()) {
      this.supplierError.set('Choose a supplier.');
      return;
    }
    this.supplierError.set(null);
    this.confirmSupplier.set(true);
  }

  changeSupplier(): void {
    const picked = this.pickedSupplier();
    if (!picked || this.changingSupplier()) return;
    this.changingSupplier.set(true);
    this.supplierError.set(null);
    this.purchasesService.updateOrder(this.uid(), { supplierUid: picked.uid }).subscribe({
      next: () => {
        this.changingSupplier.set(false);
        this.showChangeSupplier.set(false);
        this.alerts.success('Supplier changed');
        this.refetchPo();
      },
      error: (err) => {
        this.supplierError.set(this.messageFrom(err, 'Could not change the supplier.'));
        this.confirmSupplier.set(false);
        this.changingSupplier.set(false);
      },
    });
  }

  // ── Close ──────────────────────────────────────────────────────────────────

  /** PUR-25: the button only opens the confirmation; {@link close} runs on "Yes, close order". */
  readonly showCloseConfirm = signal(false);

  askClose(): void {
    this.closeError.set(null);
    this.showCloseConfirm.set(true);
  }

  close(): void {
    if (this.closing()) return;
    this.closing.set(true);
    this.closeError.set(null);
    this.purchasesService.closeOrder(this.uid()).subscribe({
      next: () => {
        this.closing.set(false);
        this.showCloseConfirm.set(false);
        this.alerts.success('Order closed');
        this.loadPo();
      },
      error: (err) => {
        this.closeError.set(this.messageFrom(err, 'Could not close order.'));
        this.closing.set(false);
      },
    });
  }

  // ── Void ───────────────────────────────────────────────────────────────────

  toggleVoidForm(): void {
    this.showVoidForm.update((v) => !v);
    this.voidError.set(null);
    this.voidReason.set('');
  }

  submitVoid(): void {
    const reason = this.voidReason().trim();
    if (!reason) { this.voidError.set('A void reason is required.'); return; }
    if (this.voiding()) return;
    this.voiding.set(true);
    this.voidError.set(null);
    const request: VoidPurchaseOrderRequest = { reason };
    this.purchasesService.voidOrder(this.uid(), request).subscribe({
      next: () => {
        this.voiding.set(false);
        this.showVoidForm.set(false);
        this.alerts.success('Order voided');
        this.loadPo();
      },
      error: (err) => {
        this.voidError.set(this.messageFrom(err, 'Could not void order.'));
        this.voiding.set(false);
      },
    });
  }

  // ── Print PDF ────────────────────────────────────────────────────────────

  /**
   * Render the purchase order as a PDF and trigger a browser download.
   * Mirrors the documents-module pattern (DocumentsService.renderBlob →
   * triggerBlobDownload). Hidden for DRAFT orders in the template so an
   * unconfirmed order is never shared with a supplier.
   */
  printPdf(): void {
    if (this.printing()) return;
    this.printing.set(true);
    this.printError.set(null);
    this.documentsService
      .renderBlob('PURCHASE_ORDER', this.uid())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (blob) => {
          this.printing.set(false);
          const name = `purchase-order-${this.po()?.orderNumber ?? this.uid()}.pdf`;
          triggerBlobDownload(blob, name);
        },
        error: (err) => {
          this.printing.set(false);
          // The error body is a Blob (responseType: 'blob'), so read the friendly server message
          // out of it; falls back to a generic line if it isn't a JSON error envelope.
          void blobErrorMessage(err, 'Could not generate the PDF.').then((m) => this.printError.set(m));
        },
      });
  }

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}

/** Create an object URL for a blob and click a synthetic anchor to download it. */
function triggerBlobDownload(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = filename;
  anchor.click();
  URL.revokeObjectURL(url);
}
