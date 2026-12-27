import { AppDatePipe } from '../../../../shared/app-date.pipe';
import { BatchChoiceDto } from '../batches/stock-batch.model';
import { StockBatchService } from '../batches/stock-batch.service';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AlertService } from '../../../../core/feedback/alert.service';
import { SessionStore } from '../../../../core/auth/session.store';
import { CompanyService } from '../../company/company.service';
import { BranchService } from '../../branch/branch.service';
import { OrganisationService } from '../../organisation/organisation.service';
import { PRODUCT_PICKER_SEARCH_SIZE, ProductService } from '../../products/product.service';
import { Observable, map } from 'rxjs';
import { UidPickerComponent, UidOption } from '../../../../shared/uid-picker/uid-picker.component';
import { Branch } from '../../models/branch.model';
import { Company } from '../../models/company.model';
import { ProductModel, UnitOfMeasureDto } from '../../models/product.model';
import {
  CreateStockTransferRequest,
  StockLocationDto,
} from './stock-transfer.model';
import { StockTransferService } from './stock-transfer.service';
import { StockService } from '../stock.service';
import { todayLocal } from '../../../../shared/date.util';
import { RequiredFieldsDirective } from '../../../../shared/required-fields/required-fields.directive';

interface LineEntry {
  productUid: string;
  qty: string;
  /** Empty until a product is picked; then the product's base unit, which the user may change. */
  unitUid: string;
  /** The units this product may be counted in — base first, then its configured pack sizes. */
  units: UnitOfMeasureDto[];
  unitsState: 'idle' | 'loading' | 'error';
  /**
   * Optional unit cost per ONE of `unitUid` (V116) — reference only, printed on the transfer, never
   * used to value the stock. Empty = not entered.
   */
  unitCost: string;
  /** True once the user has typed in the cost box; a typed value is never overwritten by prefill. */
  costTouched: boolean;
  /** The product's average cost per BASE unit, when the caller may see it; null = unknown/hidden. */
  baseAvgCost: number | null;
  /** Pack unit uid → factorToBase, for converting the base average into the chosen unit. */
  packFactors: Record<string, number>;
  lotTracked: boolean;
  /** '' = the server takes the earliest expiry first. */
  lotNumber: string;
  batches: BatchChoiceDto[];
}

/** A fresh, empty line. Units arrive only once a product is chosen. */
function blankLine(): LineEntry {
  return {
    productUid: '', qty: '', unitUid: '', units: [], unitsState: 'idle',
    unitCost: '', costTouched: false, baseAvgCost: null, packFactors: {},
    lotTracked: false, lotNumber: '', batches: [],
  };
}

/** Cost at 4 dp (the backend's scale), without trailing zeros, as the input's string value. */
function costString(n: number): string {
  return String(Number(n.toFixed(4)));
}

/**
 * Create a stock transfer. Route: /admin/stock-transfers/new.
 *
 * Transfer mode, stated accurately (K10 — the previous copy had it backwards):
 *  - INSTANT    — stock leaves the source and lands at the destination in one step. Nobody at the
 *                 destination confirms anything, and it is NOT restricted to one branch: the server
 *                 only refuses source == destination LOCATION, and completing an instant transfer
 *                 checks nothing about the caller's branch.
 *  - IN_TRANSIT — dispatch, then someone at the destination receives it. Use when the receiving
 *                 side should check the goods in.
 *
 * The default stays IN_TRANSIT: it is the mode that leaves a receiving record, so a mis-click is
 * recoverable. Choosing INSTANT is a deliberate act.
 *
 * G-51 branch stock request: `?request=1` opens the same form as a REQUEST — the destination is
 * preset to the branch the user is working in (its default location), the mode to IN_TRANSIT, and
 * the user picks the branch to ask. It is an ordinary DRAFT transfer: the source branch reviews it
 * and dispatches it (only the source branch may), or it is cancelled; nothing moves before then.
 */
@Component({
  selector: 'app-stock-transfer-create',
  imports: [RequiredFieldsDirective, FormsModule, RouterLink, UidPickerComponent, AppDatePipe],
  templateUrl: './stock-transfer-create.component.html',
  styleUrl: './stock-transfer-create.component.scss',
})
export class StockTransferCreateComponent {
  private readonly transferService = inject(StockTransferService);
  private readonly companyService = inject(CompanyService);
  private readonly branchService = inject(BranchService);
  private readonly orgService = inject(OrganisationService);
  private readonly productService = inject(ProductService);
  private readonly stockService = inject(StockService);
  private readonly batchService = inject(StockBatchService);
  private readonly alerts = inject(AlertService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute, { optional: true });
  protected readonly session = inject(SessionStore);

  /** G-51: opened as a stock request to another branch (`?request=1`). */
  readonly requestMode = signal(this.route?.snapshot.queryParamMap.get('request') === '1');

  // ── Context ───────────────────────────────────────────────────────────────────
  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly selectedCompanyUid = signal('');
  readonly contextState = signal<'loading' | 'idle' | 'error'>('loading');

  // ── Branches ──────────────────────────────────────────────────────────────────
  readonly branches = signal<Branch[]>([]);
  readonly branchOptions = computed<UidOption[]>(() =>
    this.branches().map((b) => ({ uid: b.uid, label: b.name, hint: b.code })),
  );

  // ── Source ────────────────────────────────────────────────────────────────────
  readonly sourceBranchUid = signal('');
  readonly sourceLocations = signal<StockLocationDto[]>([]);
  readonly sourceLocationOptions = computed<UidOption[]>(() =>
    this.sourceLocations().map((l) => ({ uid: l.uid, label: l.name, hint: l.code })),
  );
  readonly sourceLocationUid = signal('');

  // ── Destination ───────────────────────────────────────────────────────────────
  readonly destBranchUid = signal('');
  readonly destLocations = signal<StockLocationDto[]>([]);
  readonly destLocationOptions = computed<UidOption[]>(() =>
    this.destLocations().map((l) => ({ uid: l.uid, label: l.name, hint: l.code })),
  );
  readonly destLocationUid = signal('');

  // ── Transfer header ───────────────────────────────────────────────────────────
  readonly transferMode = signal<'INSTANT' | 'IN_TRANSIT'>('IN_TRANSIT');
  readonly transferDate = signal(todayLocal());
  readonly notes = signal('');

  // ── Product options ───────────────────────────────────────────────────────────
  readonly products = signal<ProductModel[]>([]);
  readonly productOptions = computed<UidOption[]>(() =>
    this.products().map((p) => ({ uid: p.uid, label: p.name, hint: p.code })),
  );

  // ── Lines ─────────────────────────────────────────────────────────────────────
  readonly lines = signal<LineEntry[]>([blankLine()]);

  // ── Reference-data availability ───────────────────────────────────────────────
  /** True when the branch list could not be loaded (non-fatal; user sees notice and can retry). */
  readonly branchesUnavailable = signal(false);
  /** True when the product list could not be loaded (non-fatal; user sees notice and can retry). */
  readonly productsUnavailable = signal(false);

  // ── Form state ────────────────────────────────────────────────────────────────
  readonly saving = signal(false);
  readonly formError = signal<string | null>(null);

  readonly canCreate = computed(() => this.session.hasPermission('STOCK.TRANSFER.CREATE'));

  /**
   * Whether the unit-cost box may be prefilled with the product's average cost. The source is the
   * Item Inquiry lookup (PRODUCT.VIEW + STOCK.VIEW), which only reveals cost to holders of
   * INVENTORY.VALUATION.VIEW — so without all three there is nothing to ask for, and the box simply
   * starts blank. The server enforces the same rule; this only spares a pointless request.
   */
  readonly canPrefillCost = computed(
    () =>
      this.session.hasPermission('INVENTORY.VALUATION.VIEW') &&
      this.session.hasPermission('STOCK.VIEW') &&
      this.session.hasPermission('PRODUCT.VIEW'),
  );

  /** Product uid → code, from every product list this screen has seen (the cost lookup is by code). */
  private readonly productCodes = new Map<string, string>();
  private readonly lotTrackedUids = new Set<string>();

  constructor() {
    if (this.requestMode()) {
      this.transferMode.set('IN_TRANSIT');
      this.notes.set('Stock request');
    }
    this.loadContext();
  }

  private loadContext(): void {
    this.contextState.set('loading');
    this.orgService.current().subscribe({
      next: (org) => {
        this.companyService.list(org.uid).subscribe({
          next: (companies) => {
            this.companies.set(companies);
            this.contextState.set('idle');
            if (companies.length > 0) {
              // Default to the active company from session; fall back to companies[0].
              const activeCompanyUid = this.session.user()?.activeCompanyUid ?? null;
              const co = activeCompanyUid
                ? (companies.find((c) => c.uid === activeCompanyUid) ?? companies[0])
                : companies[0];
              this.selectedCompanyId.set(co.id);
              this.selectedCompanyUid.set(co.uid);
              this.loadBranches(co.uid);
              this.loadProducts(co.id);
            }
          },
          error: () => this.contextState.set('error'),
        });
      },
      error: () => this.contextState.set('error'),
    });
  }

  private loadBranches(companyUid: string): void {
    this.branchesUnavailable.set(false);
    this.branchService.list(companyUid).subscribe({
      next: (list) => {
        this.branches.set(list);
        // G-51 request: the stock comes TO the branch the user is working in.
        const active = this.session.activeBranchUid() ?? this.session.user()?.activeBranchUid ?? null;
        if (this.requestMode() && active && list.some((b) => b.uid === active)) {
          this.onDestBranchChange(active, true);
        }
      },
      error: () => { this.branches.set([]); this.branchesUnavailable.set(true); },
    });
  }

  /**
   * Seeds the line picker with the first page of products. This is a SEED, not the catalogue —
   * anything past it is reached by typing, which goes to the server via searchProducts below.
   */
  private loadProducts(companyId: string): void {
    this.productsUnavailable.set(false);
    this.productService.list(companyId, '', 0, 200).subscribe({
      next: ({ rows }) => {
        rows.forEach((p) => this.rememberProduct(p));
        this.products.set(rows.filter((p) => p.status !== 'ARCHIVED'));
      },
      error: () => { this.products.set([]); this.productsUnavailable.set(true); },
    });
  }

  /**
   * Server-side product lookup for the line picker (arrow property so `this` survives the input
   * binding). The seed above is only the first page, so filtering it in memory would hide every
   * product beyond it — the server search is what makes the whole catalogue reachable.
   */
  readonly searchProducts = (q: string): Observable<readonly UidOption[]> =>
    this.productService.list(this.selectedCompanyId(), q, 0, PRODUCT_PICKER_SEARCH_SIZE).pipe(
      map(({ rows }) =>
        rows
          .filter((p) => p.status !== 'ARCHIVED')
          .map((p) => {
            this.rememberProduct(p);
            return p;
          })
          .map((p) => ({ uid: p.uid, label: p.name, hint: p.code })),
      ),
    );

  private rememberProduct(p: ProductModel): void {
    this.productCodes.set(p.uid, p.code);
    if (p.lotTracked) this.lotTrackedUids.add(p.uid);
  }

  onSourceLocationChange(uid: string): void {
    this.sourceLocationUid.set(uid);
    this.lines().forEach((_, i) => {
      this.patchLine(i, { lotNumber: '', batches: [] });
      this.loadBatchesForLine(i);
    });
  }

  private loadBatchesForLine(index: number): void {
    const line = this.lines()[index];
    const location = this.sourceLocationUid();
    if (!line?.lotTracked || !location) return;
    this.batchService.choices(line.productUid, location).subscribe({
      next: (c) => {
        if (this.lines()[index]?.productUid === line.productUid && this.sourceLocationUid() === location) {
          this.patchLine(index, { batches: c.batches });
        }
      },
      // Left blank, the server takes the earliest expiry first.
      error: () => undefined,
    });
  }

  updateLineBatch(index: number, lotNumber: string): void {
    this.patchLine(index, { lotNumber });
  }

  onSourceBranchChange(uid: string): void {
    this.sourceBranchUid.set(uid);
    this.onSourceLocationChange('');
    this.sourceLocations.set([]);
    if (uid) {
      this.transferService.activeLocations(uid).subscribe({
        next: (locs) => this.sourceLocations.set(locs),
        error: () => this.sourceLocations.set([]),
      });
    }
  }

  onDestBranchChange(uid: string, preselectDefault = false): void {
    this.destBranchUid.set(uid);
    this.destLocationUid.set('');
    this.destLocations.set([]);
    if (uid) {
      this.transferService.activeLocations(uid).subscribe({
        next: (locs) => {
          this.destLocations.set(locs);
          const def = preselectDefault ? locs.find((l) => l.isDefault) : undefined;
          if (def && this.destBranchUid() === uid) this.destLocationUid.set(def.uid);
        },
        error: () => this.destLocations.set([]),
      });
    }
  }

  addLine(): void {
    this.lines.update((ls) => [...ls, blankLine()]);
  }

  removeLine(index: number): void {
    this.lines.update((ls) => ls.filter((_, i) => i !== index));
  }

  updateLineProduct(index: number, uid: string): void {
    // A new product invalidates the unit beside it: "Carton" on the old product means nothing on
    // the new one, and leaving it there would submit a unit the backend refuses — or worse, one it
    // accepts with a different factor.
    // The previous product's average and pack factors go with it. A cost the user TYPED stays —
    // it is theirs to change — but a prefilled one is cleared so it cannot outlive its product.
    this.lines.update((ls) => {
      const copy = [...ls];
      const prev = copy[index];
      copy[index] = {
        ...prev, productUid: uid, unitUid: '', units: [], unitsState: 'idle',
        baseAvgCost: null, packFactors: {},
        unitCost: prev.costTouched ? prev.unitCost : '',
        lotTracked: this.lotTrackedUids.has(uid), lotNumber: '', batches: [],
      };
      return copy;
    });
    if (uid) {
      this.loadUnitsForLine(index, uid);
      this.loadCostForLine(index, uid);
      this.loadBatchesForLine(index);
    }
  }

  /**
   * Prefill source for the unit-cost box: the product's average cost per BASE unit, from the Item
   * Inquiry lookup (company-wide, the same moving average the transfer itself is valued at), plus
   * the product's pack factors so the average can be quoted per carton when a carton is chosen.
   *
   * Every failure is silent and leaves the box blank: no permission (403, or `costVisible` false),
   * a product never costed (null), or a lookup that did not find the product. The cost is optional
   * and for reference — nothing here may stand in the way of raising the transfer.
   */
  private loadCostForLine(index: number, productUid: string): void {
    if (!this.canPrefillCost()) return;
    const code = this.productCodes.get(productUid);
    if (!code) return;

    this.stockService.itemInquiry(code, null, true).subscribe({
      next: (res) => {
        const row = res.costVisible ? res.rows.find((r) => r.productUid === productUid) : undefined;
        const raw = row?.buyingPrice;
        const avg = raw === null || raw === undefined || raw === '' ? NaN : +raw;
        if (!Number.isFinite(avg) || avg < 0) return;
        if (this.lines()[index]?.productUid !== productUid) return;   // superseded
        this.patchLine(index, { baseAvgCost: avg });
        this.applyCostPrefill(index);
      },
      error: () => { /* silent: the box stays blank */ },
    });

    this.productService.listBulkPacks(productUid).subscribe({
      next: (packs) => {
        if (this.lines()[index]?.productUid !== productUid) return;
        const packFactors: Record<string, number> = {};
        for (const p of packs) {
          const f = +p.factorToBase;
          if (Number.isFinite(f) && f > 0) packFactors[p.unitUid] = f;
        }
        this.patchLine(index, { packFactors });
        this.applyCostPrefill(index);
      },
      error: () => { /* silent: a pack unit then gets no prefill */ },
    });
  }

  /**
   * Puts the average cost, converted to the line's unit (avg per base × the unit's factorToBase),
   * into the cost box — but only while the user has not typed there. A unit whose factor is not
   * known yet (or at all) clears a stale prefill rather than leaving the wrong unit's figure.
   */
  private applyCostPrefill(index: number): void {
    const line = this.lines()[index];
    if (!line || line.costTouched) return;
    if (line.baseAvgCost === null) {
      if (line.unitCost !== '') this.patchLine(index, { unitCost: '' });
      return;
    }
    const baseUid = line.units[0]?.uid ?? '';
    const factor =
      !line.unitUid || line.unitUid === baseUid ? 1 : (line.packFactors[line.unitUid] ?? null);
    const next = factor === null ? '' : costString(line.baseAvgCost * factor);
    if (next !== line.unitCost) this.patchLine(index, { unitCost: next });
  }

  /**
   * Fetch the units this product may be counted in and default to the first, which the endpoint
   * guarantees is the base unit. Defaulting matters: a blank unit would be sent as "base" anyway,
   * so showing the base unit is the honest version of what will happen.
   *
   * A failed lookup leaves the line on its base unit rather than blocking the transfer — the line
   * still submits, and submitting with no unit means base, which is what it would have meant
   * before units existed at all.
   */
  private loadUnitsForLine(index: number, productUid: string): void {
    this.patchLine(index, { unitsState: 'loading' });
    this.productService.listProductUnits(productUid).subscribe({
      next: (units) => {
        const current = this.lines()[index];
        if (!current || current.productUid !== productUid) return;   // superseded by a newer pick
        this.patchLine(index, {
          units,
          unitUid: units.length > 0 ? units[0].uid : '',
          unitsState: 'idle',
        });
        this.applyCostPrefill(index);
      },
      error: () => {
        const current = this.lines()[index];
        if (!current || current.productUid !== productUid) return;
        this.patchLine(index, { units: [], unitUid: '', unitsState: 'error' });
      },
    });
  }

  updateLineUnit(index: number, unitUid: string): void {
    this.patchLine(index, { unitUid });
    // A different unit means a different price per unit — re-quote it, unless the user typed one.
    this.applyCostPrefill(index);
  }

  /**
   * The user typed in the cost box: from now on prefill leaves it alone. Clearing it back to empty
   * hands it back to prefill, which only acts on the next product or unit change — so a cleared box
   * stays blank until then, which is what clearing it meant.
   */
  updateLineCost(index: number, cost: string | number | null): void {
    // ngModel on type="number" emits a JS number (or null when emptied); keep the model a string.
    const costStr = cost === null || cost === undefined ? '' : String(cost);
    this.patchLine(index, { unitCost: costStr, costTouched: costStr.trim() !== '' });
  }

  private patchLine(index: number, patch: Partial<LineEntry>): void {
    this.lines.update((ls) => {
      const copy = [...ls];
      if (!copy[index]) return ls;
      copy[index] = { ...copy[index], ...patch };
      return copy;
    });
  }

  updateLineQty(index: number, qty: string | number | null): void {
    // ngModel on type="number" emits a JS number; coerce to string so the wire
    // payload stays a string and Number(line.qty) / .trim() never crash.
    const qtyStr = qty === null || qty === undefined ? '' : String(qty);
    this.lines.update((ls) => {
      const copy = [...ls];
      copy[index] = { ...copy[index], qty: qtyStr };
      return copy;
    });
  }

  submit(): void {
    if (this.saving()) return;

    const sourceLocationUid = this.sourceLocationUid();
    const destLocationUid = this.destLocationUid();
    const transferDate = this.transferDate().trim();
    const currentLines = this.lines();

    if (!this.sourceBranchUid()) {
      this.formError.set('Select a source branch.');
      return;
    }
    if (!sourceLocationUid) {
      this.formError.set('Select a source location.');
      return;
    }
    if (!this.destBranchUid()) {
      this.formError.set('Select a destination branch.');
      return;
    }
    if (!destLocationUid) {
      this.formError.set('Select a destination location.');
      return;
    }
    if (sourceLocationUid === destLocationUid) {
      this.formError.set('Source and destination locations must be different.');
      return;
    }
    if (!transferDate) {
      this.formError.set('Transfer date is required.');
      return;
    }

    if (currentLines.length === 0) {
      this.formError.set('Add at least one line item.');
      return;
    }

    for (let i = 0; i < currentLines.length; i++) {
      const line = currentLines[i];
      if (!line.productUid) {
        this.formError.set(`Line ${i + 1}: select a product.`);
        return;
      }
      const qtyNum = Number(line.qty);
      if (!line.qty || isNaN(qtyNum) || qtyNum <= 0) {
        this.formError.set(`Line ${i + 1}: quantity must be a positive number.`);
        return;
      }
      if (line.unitCost.trim() !== '') {
        const costNum = Number(line.unitCost);
        if (isNaN(costNum) || costNum < 0) {
          this.formError.set(`Line ${i + 1}: unit cost must be zero or more, or left blank.`);
          return;
        }
      }
    }

    for (const [i, line] of currentLines.entries()) {
      const repeated = currentLines.findIndex((l) => l.productUid === line.productUid) !== i;
      const named = currentLines.filter((l) => l.productUid === line.productUid).map((l) => l.lotNumber);
      if (line.lotTracked && repeated && (named.includes('') || new Set(named).size !== named.length)) {
        this.formError.set(`Line ${i + 1}: a product on several lines needs a different batch on each.`);
        return;
      }
    }

    this.saving.set(true);
    this.formError.set(null);

    const request: CreateStockTransferRequest = {
      sourceLocationUid,
      destLocationUid,
      transferDate,
      transferMode: this.transferMode(),
      notes: this.notes().trim() || undefined,
      lines: currentLines.map((l) => ({
        productUid: l.productUid,
        qty: l.qty,
        // Omitted rather than sent empty: the backend reads absent as "the product's base unit".
        ...(l.unitUid ? { unitUid: l.unitUid } : {}),
        // Reference only (V116). Omitted when blank: absent means "not entered", never zero.
        ...(l.unitCost.trim() !== '' ? { enteredUnitCost: l.unitCost.trim() } : {}),
        ...(l.lotNumber ? { lotNumber: l.lotNumber } : {}),
      })),
    };

    this.transferService.create(request).subscribe({
      next: (created) => {
        this.saving.set(false);
        this.alerts.success('Stock transfer created', created.transferNumber ?? 'DRAFT');
        this.router.navigate(['/admin/stock-transfers/uid', created.uid]);
      },
      error: (err: unknown) => {
        this.formError.set(this.messageFrom(err, 'Could not create stock transfer.'));
        this.saving.set(false);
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
