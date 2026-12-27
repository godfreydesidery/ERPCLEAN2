import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Observable, concatMap, forkJoin, from, map, of, switchMap, toArray } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { formatReportAddress, ReportCompanyHeaderDto } from '../models/report-company-header.model';
import { BranchService } from '../branch/branch.service';
import { PurchasesService } from '../purchases/purchases.service';
import { StockTransferService } from '../stock/transfer/stock-transfer.service';
import { CreateStockTransferRequest, StockLocationDto } from '../stock/transfer/stock-transfer.model';
import { SupplierService } from '../parties/supplier.service';
import { ProductService } from '../products/product.service';
import {
  CreatePurchaseRequisitionRequest,
  RequisitionLineRequest,
} from '../purchases/requisition/purchase-requisition.model';
import { PurchaseRequisitionService } from '../purchases/requisition/purchase-requisition.service';
import { ExportFormat } from '../reporting/models/reporting.model';
import {
  ReportFilterOptionsService,
  fmtMoneyOrDash,
  fmtQuantity,
  serverMessage,
  todayIso,
} from '../reporting/report-filter-options.service';
import { downloadBlob } from '../reporting/reporting.utils';
import { ReorderReportDto, ReorderReportFilter, ReorderRowDto } from './models/reorder-report.model';
import { StockReorderAgeingService } from './stock-reorder-ageing.service';
import { AppDatePipe } from '../../../shared/app-date.pipe';

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/** How many suppliers one search returns — a search, not a listing. */
const SUPPLIER_SEARCH_SIZE = 20;

/** Which suggestion the documents raised from the report use. */
export type QtyBasis = 'LEVELS' | 'VELOCITY';

/** Note on a PO line raised with no known cost — the server requires one for a zero cost. */
const NO_COST_NOTE = 'No previous cost found. Enter the agreed price before submitting.';

/** One line to raise, in the product's base unit. */
interface PlannedLine {
  productUid: string;
  unitUid: string;
  qty: number;
  cost: number | null;
  label: string;
}

/**
 * Reorder Report — items at or below their reorder level, with the shortfall, a suggested order
 * quantity and the preferred supplier. Filter to one supplier and it is that supplier's order list.
 *
 * Cost is a hidden COLUMN, not a refused screen: the storekeeper who reorders holds STOCK.VIEW but
 * not necessarily INVENTORY.VALUATION.VIEW. The server says which it did (`costVisible`); when
 * false the cost columns are left out entirely rather than shown blank, because blank reads as
 * "no cost on record".
 *
 * The supplier picker searches the server as you type (suppliers can run past any preload).
 *
 * G-51 — closing the replenishment loop. Beside the min/max suggestion each product × branch also
 * shows a VELOCITY suggestion (average daily sales over a window × lead time + buffer, less what the
 * branch holds, has on order and has in transit); the settings are request parameters. Ticked rows
 * become DRAFTS only — a requisition, purchase orders (one per preferred, else last, supplier, at
 * the last cost) or stock transfers from a chosen source branch (one per destination location) —
 * which the user then reviews and submits through the normal flow and approvals. Each button is
 * guarded by the code its endpoint checks.
 *
 * Route: /admin/reports/reorder. Gated STOCK.VIEW; export additionally REPORT.EXPORT.
 */
@Component({
  selector: 'app-reorder-report',
  imports: [AppDatePipe, FormsModule, UidPickerComponent],
  templateUrl: './reorder-report.component.html',
  styleUrl: './reorder-report.component.scss',
})
export class ReorderReportComponent implements OnInit {
  private readonly api = inject(StockReorderAgeingService);
  private readonly options = inject(ReportFilterOptionsService);
  private readonly supplierService = inject(SupplierService);
  private readonly productService = inject(ProductService);
  private readonly requisitions = inject(PurchaseRequisitionService);
  private readonly purchases = inject(PurchasesService);
  private readonly transfers = inject(StockTransferService);
  private readonly branchService = inject(BranchService);
  private readonly router = inject(Router);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  protected readonly fmtAmount = fmtMoneyOrDash;
  protected readonly fmtQty = fmtQuantity;

  readonly branchUid = signal('');
  readonly supplierUid = signal('');
  readonly branchOptions = signal<UidOption[]>([]);

  // ── G-51 velocity settings (request parameters; nothing stored) ────────────
  readonly velocityDays = signal<number | null>(30);
  /** Empty = each item's own lead time (product, else supplier). */
  readonly leadTimeDays = signal<number | null>(null);
  readonly bufferDays = signal<number | null>(7);
  /** Which suggestion the documents raised from the ticked rows use. */
  readonly qtyBasis = signal<QtyBasis>('LEVELS');
  private readonly companyId = signal('');
  private readonly companyUid = signal('');

  readonly report = signal<ReorderReportDto | null>(null);
  readonly state = signal<LoadState>('idle');
  readonly exporting = signal(false);
  readonly loadError = signal<string | null>(null);

  readonly canView = computed(() => this.session.hasPermission('STOCK.VIEW'));
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.report() === null);
  readonly costVisible = computed(() => this.report()?.costVisible === true);
  /** PURCHASE.REQUISITION.CREATE — the code the requisition create endpoint checks. */
  readonly canCreateRequisition = computed(() => this.session.hasPermission('PURCHASE.REQUISITION.CREATE'));
  /** PURCHASE.ORDER.CREATE — create, cost-suggestion and add-line all check it. */
  readonly canCreatePurchaseOrder = computed(() => this.session.hasPermission('PURCHASE.ORDER.CREATE'));
  /**
   * STOCK.TRANSFER.CREATE for the transfer, STOCK.LOCATION.VIEW for the source branch's locations
   * (GET /stock-locations/active) — the button needs both endpoints.
   */
  readonly canCreateTransfer = computed(
    () =>
      this.session.hasPermission('STOCK.TRANSFER.CREATE') &&
      this.session.hasPermission('STOCK.LOCATION.VIEW'),
  );
  /** Rows can be ticked when at least one document may be raised from them. */
  readonly canSelect = computed(
    () => this.canCreateRequisition() || this.canCreatePurchaseOrder() || this.canCreateTransfer(),
  );
  readonly columnCount = computed(
    () => (this.costVisible() ? 12 : 10) + (this.canSelect() ? 1 : 0),
  );

  // ── Reorder → purchase requisition (B-13) ──────────────────────────────────
  /** Row keys (`productUid|locationCode`) ticked for the requisition. */
  readonly selectedKeys = signal<ReadonlySet<string>>(new Set());
  readonly creatingRequisition = signal(false);
  readonly requisitionError = signal<string | null>(null);
  readonly selectableRows = computed(() =>
    (this.report()?.rows ?? []).filter((r) => this.qtyFor(r) > 0),
  );

  // ── Reorder → purchase orders / transfers (G-51) ───────────────────────────
  readonly creatingOrders = signal(false);
  readonly creatingTransfers = signal(false);
  readonly documentError = signal<string | null>(null);
  /** Every active branch of the company — a request may go to a branch the user does not work in. */
  readonly sourceBranchOptions = signal<UidOption[]>([]);
  readonly sourceBranchUid = signal('');
  readonly selectedCount = computed(() => this.selectedKeys().size);
  readonly allSelected = computed(
    () => this.selectableRows().length > 0 && this.selectedKeys().size === this.selectableRows().length,
  );

  /** Server-side supplier lookup (arrow property so `this` survives the template binding). */
  readonly searchSuppliers = (q: string): Observable<readonly UidOption[]> => {
    if (!this.companyId()) return of([]);
    return this.supplierService.list(this.companyId(), q, 0, SUPPLIER_SEARCH_SIZE).pipe(
      map(({ rows }) =>
        rows
          .filter((s) => s.status === 'ACTIVE')
          .map((s) => ({ uid: s.uid, label: s.displayName, hint: s.code })),
      ),
    );
  };

  ngOnInit(): void {
    if (!this.canView()) return;
    const company$ = this.options.company();
    company$.subscribe((c) => {
      this.companyId.set(c?.id ?? '');
      this.companyUid.set(c?.uid ?? '');
    });
    this.options.branchOptions(company$).subscribe((opts) => this.branchOptions.set(opts));
    if (this.canCreateTransfer()) {
      company$
        .pipe(switchMap((c) => (c ? this.branchService.list(c.uid) : of([]))))
        .subscribe({
          next: (list) =>
            this.sourceBranchOptions.set(
              list
                .filter((b) => b.status === 'ACTIVE')
                .map((b) => ({ uid: b.uid, label: b.name, hint: b.code })),
            ),
          error: () => this.sourceBranchOptions.set([]),
        });
    }
    this.run();
  }

  /** The quantity a document raised from this row asks for, on the chosen basis. */
  qtyFor(row: ReorderRowDto): number {
    return this.qtyBasis() === 'VELOCITY' ? (row.velocitySuggestedQty ?? 0) : row.suggestedOrderQty;
  }

  setQtyBasis(basis: QtyBasis): void {
    this.qtyBasis.set(basis);
    // What is tickable depends on the basis — a stale selection could hold zero-quantity rows.
    this.selectedKeys.set(new Set());
  }

  /** Who a PO for this row goes to: the preferred supplier, else whoever last delivered it. */
  supplierFor(row: ReorderRowDto): { uid: string; name: string } | null {
    if (row.supplierUid) return { uid: row.supplierUid, name: row.supplierName ?? '' };
    if (row.lastSupplierUid) return { uid: row.lastSupplierUid, name: row.lastSupplierName ?? '' };
    return null;
  }

  private pickedRows(): ReorderRowDto[] {
    return this.selectableRows().filter((r) => this.isSelected(r));
  }

  private static label(r: ReorderRowDto): string {
    return `${r.productCode} — ${r.productName}`;
  }

  /** Sums rows of the same product into one line in the base unit. */
  private planLines(rows: ReorderRowDto[]): PlannedLine[] {
    const byProduct = new Map<string, PlannedLine>();
    for (const r of rows) {
      const cur = byProduct.get(r.productUid);
      byProduct.set(r.productUid, {
        productUid: r.productUid,
        unitUid: r.unitUid ?? '',
        qty: (cur?.qty ?? 0) + this.qtyFor(r),
        cost: r.lastCost ?? cur?.cost ?? null,
        label: ReorderReportComponent.label(r),
      });
    }
    return [...byProduct.values()];
  }

  private static qtyString(n: number): string {
    return String(Math.round(n * 1000) / 1000);
  }

  /**
   * G-51: one DRAFT purchase order per supplier (preferred, else the last one that delivered) for
   * the ticked rows, at the last cost — the report's last receipt cost when the caller may see it,
   * else the PO screen's own cost suggestion, else zero with a note asking for the price. Orders are
   * raised for the branch the user is working in (the server takes the branch from the session), so
   * rows of another branch are refused rather than ordered into the wrong store. The drafts then go
   * through the normal review, submit and approval flow.
   */
  createPurchaseOrders(): void {
    if (!this.canCreatePurchaseOrder() || this.creatingOrders()) return;
    const picked = this.pickedRows();
    const companyUid = this.companyUid();
    const report = this.report();
    if (picked.length === 0 || !companyUid || !report) return;

    const active = this.session.activeBranchUid();
    if (active && picked.some((r) => r.branchUid !== active)) {
      this.documentError.set(
        'Purchase orders are raised for the branch you are working in. Untick the items of ' +
          'other branches, or switch to that branch first.',
      );
      return;
    }
    const noSupplier = picked.find((r) => this.supplierFor(r) === null);
    if (noSupplier) {
      this.documentError.set(
        `${ReorderReportComponent.label(noSupplier)} has no preferred supplier and has never been ` +
          'received. Untick it, or set a preferred supplier on the product.',
      );
      return;
    }
    const noUnit = picked.find((r) => !r.unitUid);
    if (noUnit) {
      this.documentError.set(`The unit of ${ReorderReportComponent.label(noUnit)} could not be resolved.`);
      return;
    }

    const bySupplier = new Map<string, ReorderRowDto[]>();
    for (const r of picked) {
      const s = this.supplierFor(r)!.uid;
      bySupplier.set(s, [...(bySupplier.get(s) ?? []), r]);
    }
    const costVisible = this.costVisible();

    this.creatingOrders.set(true);
    this.documentError.set(null);
    from([...bySupplier.entries()])
      .pipe(
        concatMap(([supplierUid, rows]) =>
          this.purchases
            .createOrder({
              companyUid,
              supplierUid,
              currency: report.currency,
              notes: 'Created from the Reorder Report',
              lines: [],
            })
            .pipe(
              switchMap((po) =>
                from(this.planLines(rows)).pipe(
                  // One line at a time: each add touches the order's totals and version.
                  concatMap((line) => this.addOrderLine(po.uid, line, costVisible)),
                  toArray(),
                  map(() => po.uid),
                ),
              ),
            ),
        ),
        toArray(),
      )
      .subscribe({
        next: (uids) => {
          this.creatingOrders.set(false);
          this.alerts.success(
            uids.length === 1 ? 'Draft purchase order created' : `${uids.length} draft purchase orders created`,
            'Review them, then submit for approval.',
          );
          void this.router.navigate(
            uids.length === 1 ? ['/admin/purchase-orders/uid', uids[0]] : ['/admin/purchase-orders'],
          );
        },
        error: (err: unknown) => {
          this.creatingOrders.set(false);
          this.documentError.set(
            serverMessage(err, 'Could not create the purchase orders. Any already created are drafts you can open from Purchase Orders.'),
          );
        },
      });
  }

  private addOrderLine(poUid: string, line: PlannedLine, costVisible: boolean): Observable<unknown> {
    const known = costVisible && line.cost != null ? line.cost : null;
    const cost$: Observable<number | null> =
      known != null
        ? of(known)
        : this.purchases
            .costSuggestion(poUid, line.productUid, line.unitUid)
            .pipe(map((s) => (s && Number.isFinite(+s.amount) ? +s.amount : null)));
    return cost$.pipe(
      concatMap((cost) =>
        this.purchases.addLine(poUid, {
          productUid: line.productUid,
          unitUid: line.unitUid,
          orderedQty: ReorderReportComponent.qtyString(line.qty),
          unitCostAmount: String(cost ?? 0),
          ...(cost == null || cost === 0 ? { note: NO_COST_NOTE } : {}),
        }),
      ),
    );
  }

  /**
   * G-51 / branch stock request: DRAFT IN_TRANSIT transfers from the chosen source branch's default
   * location to each ticked row's own location (one transfer per destination). Nothing moves until
   * the SOURCE branch reviews the draft and dispatches it — the server only lets the source branch
   * dispatch — and the destination then receives it, exactly as for any transfer.
   */
  createTransfers(): void {
    if (!this.canCreateTransfer() || this.creatingTransfers()) return;
    const picked = this.pickedRows();
    const sourceBranchUid = this.sourceBranchUid();
    if (picked.length === 0) return;
    if (!sourceBranchUid) {
      this.documentError.set('Choose the branch to request the stock from.');
      return;
    }
    const sourceName =
      this.sourceBranchOptions().find((b) => b.uid === sourceBranchUid)?.label ?? 'the source branch';

    this.creatingTransfers.set(true);
    this.documentError.set(null);
    this.transfers
      .activeLocations(sourceBranchUid)
      .pipe(
        switchMap((locs) => {
          const source = ReorderReportComponent.sourceLocation(locs);
          if (!source) {
            throw new Error(`${sourceName} has no stock location to send from.`);
          }
          const clash = picked.find((r) => r.locationUid === source.uid);
          if (clash) {
            throw new Error(
              `${ReorderReportComponent.label(clash)} is short at the location you are requesting ` +
                'from. Untick it, or choose another branch.',
            );
          }
          const byDest = new Map<string, ReorderRowDto[]>();
          for (const r of picked) byDest.set(r.locationUid, [...(byDest.get(r.locationUid) ?? []), r]);
          const today = todayIso();
          return from([...byDest.values()]).pipe(
            concatMap((rows) => {
              const request: CreateStockTransferRequest = {
                sourceLocationUid: source.uid,
                destLocationUid: rows[0].locationUid,
                transferDate: today,
                transferMode: 'IN_TRANSIT',
                notes: `Stock request from ${rows[0].branchName} (Reorder Report)`,
                lines: this.planLines(rows).map((l) => ({
                  productUid: l.productUid,
                  qty: ReorderReportComponent.qtyString(l.qty),
                  ...(l.unitUid ? { unitUid: l.unitUid } : {}),
                })),
              };
              return this.transfers.create(request);
            }),
            toArray(),
          );
        }),
      )
      .subscribe({
        next: (created) => {
          this.creatingTransfers.set(false);
          this.alerts.success(
            created.length === 1 ? 'Draft transfer created' : `${created.length} draft transfers created`,
            `${sourceName} reviews and dispatches it; you receive it when it arrives.`,
          );
          void this.router.navigate(
            created.length === 1 ? ['/admin/stock-transfers/uid', created[0].uid] : ['/admin/stock-transfers'],
          );
        },
        error: (err: unknown) => {
          this.creatingTransfers.set(false);
          this.documentError.set(
            err instanceof HttpErrorResponse
              ? serverMessage(err, 'Could not create the transfer. Please try again.')
              : err instanceof Error
                ? err.message
                : 'Could not create the transfer. Please try again.',
          );
        },
      });
  }

  /** The source branch's default location, else its first location that is not the in-transit one. */
  private static sourceLocation(locs: StockLocationDto[]): StockLocationDto | null {
    return (
      locs.find((l) => l.isDefault) ??
      locs.find((l) => !l.code.toUpperCase().startsWith('TRANSIT-')) ??
      null
    );
  }

  rowKey(row: ReorderRowDto): string {
    return `${row.productUid}|${row.locationCode}`;
  }

  isSelected(row: ReorderRowDto): boolean {
    return this.selectedKeys().has(this.rowKey(row));
  }

  toggleRow(row: ReorderRowDto, checked: boolean): void {
    this.selectedKeys.update((s) => {
      const next = new Set(s);
      if (checked) next.add(this.rowKey(row)); else next.delete(this.rowKey(row));
      return next;
    });
  }

  toggleAll(checked: boolean): void {
    this.selectedKeys.set(checked ? new Set(this.selectableRows().map((r) => this.rowKey(r))) : new Set());
  }

  /**
   * Create a DRAFT purchase requisition from the ticked rows, then open it so the buyer can review,
   * edit and submit. Rows of the same product (several branches / locations) are summed into one
   * line, in the product's base unit — the unit the report counts stock in. Requires
   * PURCHASE.REQUISITION.CREATE.
   */
  createRequisition(): void {
    if (!this.canCreateRequisition() || this.creatingRequisition()) return;
    const picked = this.pickedRows();
    const companyUid = this.companyUid();
    if (picked.length === 0 || !companyUid) return;

    const byProduct = new Map<string, { qty: number; cost: number | null; label: string }>();
    for (const r of picked) {
      const cur = byProduct.get(r.productUid);
      byProduct.set(r.productUid, {
        qty: (cur?.qty ?? 0) + this.qtyFor(r),
        cost: r.lastCost ?? cur?.cost ?? null,
        label: `${r.productCode} — ${r.productName}`,
      });
    }

    this.creatingRequisition.set(true);
    this.requisitionError.set(null);
    forkJoin(
      [...byProduct.entries()].map(([productUid, v]) =>
        forkJoin({
          product: this.productService.getByUid(productUid),
          units: this.productService.listProductUnits(productUid),
        }).pipe(
          map(({ product, units }): RequisitionLineRequest => {
            const unit = units.find((u) => u.uid === product.baseUnitUid);
            if (!unit) throw new Error(`The unit of ${v.label} could not be resolved.`);
            return {
              productId: product.id,
              unitId: unit.id,
              requestedQty: String(Math.round(v.qty * 1000) / 1000),
              estimatedUnitCost: v.cost != null && this.costVisible() ? String(v.cost) : undefined,
            };
          }),
        ),
      ),
    )
      .pipe(
        switchMap((lines) => {
          const request: CreatePurchaseRequisitionRequest = {
            companyUid,
            notes: 'Created from the Reorder Report',
            lines,
          };
          return this.requisitions.create(request);
        }),
      )
      .subscribe({
        next: (created) => {
          this.creatingRequisition.set(false);
          this.alerts.success('Draft requisition created', 'Review it, then submit.');
          void this.router.navigate(['/admin/purchase-requisitions/uid', created.uid]);
        },
        error: (err: unknown) => {
          this.creatingRequisition.set(false);
          this.requisitionError.set(
            err instanceof HttpErrorResponse
              ? serverMessage(err, 'Could not create the requisition. Please try again.')
              : err instanceof Error
                ? err.message
                : 'Could not create the requisition. Please try again.',
          );
        },
      });
  }

  run(): void {
    this.selectedKeys.set(new Set());
    this.requisitionError.set(null);
    this.documentError.set(null);
    this.state.set('loading');
    this.loadError.set(null);
    this.api.reorder(this.currentFilter()).subscribe({
      next: (dto) => {
        this.report.set(dto);
        this.state.set('idle');
      },
      error: (err: unknown) => {
        this.report.set(null);
        const forbidden = err instanceof HttpErrorResponse && err.status === 403;
        this.loadError.set(
          serverMessage(err, forbidden ? '' : 'Could not build the Reorder Report. Please try again.'),
        );
        this.state.set(forbidden ? 'forbidden' : 'error');
      },
    });
  }

  export(format: ExportFormat): void {
    if (this.exporting()) return;
    this.exporting.set(true);
    this.api.exportReorder(this.currentFilter(), format).subscribe({
      next: (blob) => {
        downloadBlob(blob, `reorder_${todayIso()}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: () => this.exporting.set(false),
    });
  }

  private currentFilter(): ReorderReportFilter {
    return {
      branchUid: this.branchUid() || null,
      supplierUid: this.supplierUid() || null,
      velocityDays: ReorderReportComponent.days(this.velocityDays()),
      leadTimeDays: ReorderReportComponent.days(this.leadTimeDays()),
      bufferDays: ReorderReportComponent.days(this.bufferDays()),
    };
  }

  /** A day count from a number box; blank or not a number is "not given" (the server defaults it). */
  private static days(v: number | string | null): number | null {
    if (v === null || v === undefined || v === '') return null;
    const n = Math.trunc(Number(v));
    return Number.isFinite(n) ? n : null;
  }

  addressLine(c: ReportCompanyHeaderDto): string {
    return formatReportAddress(c);
  }
}
