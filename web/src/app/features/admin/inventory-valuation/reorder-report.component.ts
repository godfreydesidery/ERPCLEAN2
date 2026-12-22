import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Observable, forkJoin, map, of, switchMap } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { formatReportAddress, ReportCompanyHeaderDto } from '../models/report-company-header.model';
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

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/** How many suppliers one search returns — a search, not a listing. */
const SUPPLIER_SEARCH_SIZE = 20;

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
 * Route: /admin/reports/reorder. Gated STOCK.VIEW; export additionally REPORT.EXPORT.
 */
@Component({
  selector: 'app-reorder-report',
  imports: [FormsModule, DatePipe, UidPickerComponent],
  templateUrl: './reorder-report.component.html',
  styleUrl: './reorder-report.component.scss',
})
export class ReorderReportComponent implements OnInit {
  private readonly api = inject(StockReorderAgeingService);
  private readonly options = inject(ReportFilterOptionsService);
  private readonly supplierService = inject(SupplierService);
  private readonly productService = inject(ProductService);
  private readonly requisitions = inject(PurchaseRequisitionService);
  private readonly router = inject(Router);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  protected readonly fmtAmount = fmtMoneyOrDash;
  protected readonly fmtQty = fmtQuantity;

  readonly branchUid = signal('');
  readonly supplierUid = signal('');
  readonly branchOptions = signal<UidOption[]>([]);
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
  readonly columnCount = computed(
    () => (this.costVisible() ? 10 : 8) + (this.canCreateRequisition() ? 1 : 0),
  );

  // ── Reorder → purchase requisition (B-13) ──────────────────────────────────
  /** Row keys (`productUid|locationCode`) ticked for the requisition. */
  readonly selectedKeys = signal<ReadonlySet<string>>(new Set());
  readonly creatingRequisition = signal(false);
  readonly requisitionError = signal<string | null>(null);
  readonly selectableRows = computed(() =>
    (this.report()?.rows ?? []).filter((r) => r.suggestedOrderQty > 0),
  );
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
    this.run();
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
    const picked = this.selectableRows().filter((r) => this.isSelected(r));
    const companyUid = this.companyUid();
    if (picked.length === 0 || !companyUid) return;

    const byProduct = new Map<string, { qty: number; cost: number | null; label: string }>();
    for (const r of picked) {
      const cur = byProduct.get(r.productUid);
      byProduct.set(r.productUid, {
        qty: (cur?.qty ?? 0) + r.suggestedOrderQty,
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
    return { branchUid: this.branchUid() || null, supplierUid: this.supplierUid() || null };
  }

  addressLine(c: ReportCompanyHeaderDto): string {
    return formatReportAddress(c);
  }
}
