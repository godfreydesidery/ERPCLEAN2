import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  computed,
  inject,
  input,
  OnInit,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { forkJoin, of, throwError } from 'rxjs';
import { catchError, switchMap } from 'rxjs/operators';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { Branch } from '../models/branch.model';
import { Company } from '../models/company.model';
import {
  AddBarcodeRequest,
  AssignProductBranchRequest,
  CreateBulkPackRequest,
  CreateProductRequest,
  Money,
  PriceListDto,
  ProductBarcodeDto,
  ProductBranchDto,
  ProductBulkPackDto,
  ProductModel,
  ProductPriceDto,
  ProductType,
  SetProductPriceRequest,
  SetProductWeighingRequest,
  UnitOfMeasureDto,
  RestrictedKind,
  ClearableProductField,
  UpdateProductRequest,
  VatStatus,
} from '../models/product.model';
import { SupplierModel } from '../models/party.model';
import { OpeningBalanceRequest } from '../models/stock.model';
import { BranchService } from '../branch/branch.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { ProductService } from './product.service';
import { SupplierService } from '../parties/supplier.service';
import { StockService } from '../stock/stock.service';
import { RestaurantService } from '../restaurant/restaurant.service';
import { PrepStationCategoryDto, PrepStationDto } from '../restaurant/models/restaurant.model';
import { CurrencySelectComponent } from '../../../shared/currency-select/currency-select.component';
import { LookupFailure, LookupNoticeComponent, lookupFailure } from '../../../shared/lookup-access';
import {
  INVALID_AMOUNT_MESSAGE,
  isInvalidAmount,
  normaliseAmount,
} from '../../../shared/money.util';
import { todayLocal } from '../../../shared/date.util';
import { MedicineCardComponent } from '../pharmacy/medicine-card.component';
import { CostHintComponent, TypedPrice } from './cost-hint.component';

// ── Save-sequence section status ──────────────────────────────────────────────

export type SectionStatus = 'idle' | 'pending' | 'saving' | 'done' | 'failed';

export interface SectionResult {
  label: string;
  status: SectionStatus;
  error: string | null;
}

// ── Barcode row (UI model) ─────────────────────────────────────────────────────

export interface BarcodeRow {
  /** Temp local id for tracking before save */
  localId: number;
  /** Set after save: uid returned by backend */
  savedUid?: string;
  barcode: string;
  barcodeType: string;
  uomUid: string;
  /**
   * The numeric units_of_measure id exactly as the server sent it. The wire keys a barcode by id
   * while this row (and the picker) speak uid — holding the id keeps the loaded unit while the
   * units that translate it are still in flight, and keeps it nameable when it is not in the
   * ACTIVE list the picker offers.
   */
  uomId?: string;
  isPrimary: boolean;
}

// ── Bulk-pack row (UI model) ───────────────────────────────────────────────────

export interface BulkPackRow {
  localId: number;
  /** Set when the row came back from the server. Rows carrying one are already persisted and must
   *  NOT be re-POSTed on edit — the (product, unit) unique constraint would 409. */
  savedUid?: string;
  unitUid: string;
  factorToBase: string;
}

// ── Branch assignment row (UI model) ──────────────────────────────────────────

export interface BranchAssignRow {
  branch: Branch;
  active: boolean;
  reorderLevel: string;
  branchPrice: string;
  /** True when a branch price was saved server-side — blanking it must send clearBranchPrice. */
  hadPrice?: boolean;
}

// ── Price row (UI model) ───────────────────────────────────────────────────────

export interface PriceRow {
  priceListUid: string;
  amount: string;
  currency: string;
  effectiveFrom: string;
  /** Set when the price is for a pack, not the base unit; it must be saved back as that. */
  unitUid?: string;
  unitName?: string;
}

// ── Tab ids ───────────────────────────────────────────────────────────────────

export type TabId = 'general' | 'pricing' | 'supplier' | 'stock' | 'branches';

/**
 * Product Master — full product wizard screen.
 * Supports both create (/admin/products/master) and edit (/admin/products/master/uid/:uid).
 * Gated by PRODUCT.MANAGE.
 *
 * Save sequence:
 *   1. POST /products (anchor) or PUT /products/uid/{uid}
 *   2. POST /products/uid/{uid}/prices (per price row)
 *   3. POST /products/uid/{uid}/barcodes (per barcode row)
 *   4. POST /products/uid/{uid}/bulk-packs (per pack row)
 *   5. POST /products/uid/{uid}/branches (per branch assignment)
 *   6. POST /stock/opening-balances (if stockable + qty>0)
 *
 * Each sub-step is independent; failures surface per-section without losing the product.
 * If the anchor itself fails (e.g. duplicate code), that is surfaced too — formError() plus the
 * result panel (Product section marked failed, savedUid() stays null) — never a silent no-op
 * behind the global HTTP-error toast. "Continue editing" reopens the form to retry.
 * BR-PROD-01: SERVICE type forces stockable=false.
 */
@Component({
  selector: 'app-product-master',
  standalone: true,
  imports: [CostHintComponent, FormsModule, RouterLink, CurrencySelectComponent, LookupNoticeComponent, MedicineCardComponent],
  templateUrl: './product-master.component.html',
  styleUrl: './product-master.component.scss',
})
export class ProductMasterComponent implements OnInit {
  // ── DI ────────────────────────────────────────────────────────────────────
  private readonly productService = inject(ProductService);
  private readonly branchService = inject(BranchService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly supplierService = inject(SupplierService);
  private readonly stockService = inject(StockService);
  private readonly restaurantService = inject(RestaurantService);
  private readonly alerts = inject(AlertService);
  private readonly router = inject(Router);
  protected readonly session = inject(SessionStore);

  // ── Route param: present only in edit mode ────────────────────────────────
  readonly uid = input<string | undefined>(undefined);
  /** Create mode only (?copyFrom=<uid>): start from this product's settings (#489, Copy product). */
  readonly copyFrom = input<string | undefined>(undefined);
  readonly copyState = signal<'idle' | 'loading' | 'error'>('idle');

  readonly isEdit = computed(() => !!this.uid());
  readonly canManage = computed(() => this.session.hasPermission('PRODUCT.MANAGE'));

  // ── Active tab ────────────────────────────────────────────────────────────
  readonly activeTab = signal<TabId>('general');

  // ── Company / session context ─────────────────────────────────────────────
  readonly companies = signal<Company[]>([]);
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');
  readonly selectedCompanyId = signal('');
  readonly selectedCompanyUid = computed(
    () => this.companies().find((c) => c.id === this.selectedCompanyId())?.uid ?? '',
  );

  // ── Loaded product (edit mode) ────────────────────────────────────────────
  readonly product = signal<ProductModel | null>(null);
  readonly productLoadState = signal<'loading' | 'idle' | 'error'>('idle');

  /** uid known after create; anchors all sub-resource calls. */
  readonly savedUid = signal<string | null>(null);

  // ── Tab 1: General ────────────────────────────────────────────────────────
  readonly fCode = signal('');
  readonly fName = signal('');
  readonly fDescription = signal('');
  readonly fType = signal<ProductType>('GOODS');
  readonly fCategory = signal('');
  /** Departments already in use, offered as suggestions. */
  readonly departments = signal<string[]>([]);

  // ── Where the department prints (Tulia 2026-11-12) ────────────────────────
  // A restaurant routes each department to a kitchen/bar station, per branch. Empty (a shop, or
  // no access) hides the "Prints at" field.
  readonly stations = signal<PrepStationDto[]>([]);
  readonly routes = signal<PrepStationCategoryDto[]>([]);
  /** The station the user picked; null = leave the department where it prints. */
  readonly fPrintsAt = signal<string | null>(null);
  readonly canMoveDepartment = computed(() =>
    this.session.hasPermission('RESTAURANT.SETUP.MANAGE'),
  );
  /** The route of the department as typed; null when blank or new. */
  readonly currentRoute = computed(() => {
    const key = departmentKey(this.fCategory());
    return key ? (this.routes().find((r) => departmentKey(r.category) === key) ?? null) : null;
  });
  /** A department this branch has not routed yet: it must be given a station. */
  readonly departmentIsNew = computed(
    () => this.stations().length > 0 && !!departmentKey(this.fCategory()) && !this.currentRoute(),
  );
  /** What the "Prints at" select shows. */
  readonly printsAtValue = computed(
    () => this.fPrintsAt() ?? this.currentRoute()?.prepStationUid ?? '',
  );
  readonly defaultStationName = computed<string | null>(() => {
    const st = this.stations();
    const pick: PrepStationDto | undefined = st.find((s) => s.defaultStation) ?? st[0];
    return pick ? pick.name : null;
  });
  /** The route change this save would make, or null when nothing changes. */
  readonly pendingRoute = computed(() => {
    const category = this.fCategory().trim();
    const chosen = this.fPrintsAt();
    if (!category || !chosen || this.stations().length === 0) return null;
    return chosen === this.currentRoute()?.prepStationUid ? null : { category, stationUid: chosen };
  });
  readonly fBrand = signal('');
  readonly fManufacturer = signal('');
  readonly fSellable = signal(true);
  readonly fStockable = signal(true);
  readonly fPurchasable = signal(true);
  readonly fVatStatus = signal<VatStatus>('STANDARD');
  /** PRD-33: age restriction the till enforces (18+/21+). */
  readonly fRestrictedKind = signal<RestrictedKind>('NONE');
  readonly fHsCode = signal('');
  readonly fImageUrl = signal('');
  readonly fNotes = signal('');
  readonly fLotTracked = signal(false);
  readonly fSerialTracked = signal(false);
  /** ADR-0078: months of warranty given at sale; '' = none. Only for items tracked by number. */
  readonly fWarrantyMonths = signal<string | number | null>('');
  readonly fExpiryTracked = signal(false);
  /** ADR-0083: '' = the company's warning days. */
  readonly fNearExpiryDays = signal<string | number | null>('');
  private readonly loadedNearExpiryDays = signal<number | null>(null);
  readonly showNearExpiry = computed(
    () => (this.fLotTracked() || this.fExpiryTracked()) && !this.stockableDisabled(),
  );

  // BR-PROD-01: SERVICE cannot be stockable.
  readonly stockableDisabled = computed(() => this.fType() === 'SERVICE');

  // ── Tab 2: Pricing ────────────────────────────────────────────────────────
  readonly fCostAmount = signal('');
  readonly fCostCurrency = signal('TZS');
  readonly priceRows = signal<PriceRow[]>([]);
  readonly priceLists = signal<PriceListDto[]>([]);
  /** The base-unit selling prices on the form, for the warning under the cost. */
  readonly basePrices = computed<TypedPrice[]>(() =>
    this.priceRows()
      .filter((r) => !r.unitUid)
      .map((r) => ({
        amount: r.amount,
        currency: r.currency,
        includesVat:
          this.priceLists().find((pl) => pl.uid === r.priceListUid)?.priceIncludesVat ?? true,
      })),
  );
  /** 'forbidden' = the caller may not read price lists (LRB-01 / ADM-28), not "there are none". */
  readonly priceListsState = signal<'loading' | 'idle' | LookupFailure>('idle');
  readonly defaultPriceListUid = computed(() => {
    const lists = this.priceLists();
    if (lists.length === 0) return '';
    // Resolution order:
    // 1. The list the backend marks as isDefault=true (company-configured default).
    // 2. Fallback: a list whose code matches 'DEFAULT' or 'STANDARD'.
    // 3. Fallback: the only list when exactly one exists.
    // 4. Otherwise empty — the user must pick.
    const byFlag = lists.find((pl) => pl.isDefault === true);
    if (byFlag) return byFlag.uid;
    const byCode = lists.find(
      (pl) =>
        pl.code?.toUpperCase() === 'DEFAULT' ||
        pl.code?.toUpperCase() === 'STANDARD',
    );
    if (byCode) return byCode.uid;
    if (lists.length === 1) return lists[0].uid;
    return '';
  });

  // ── Tab 3: Supplier & UoM ─────────────────────────────────────────────────
  readonly companyUnits = signal<UnitOfMeasureDto[]>([]);
  readonly unitsState = signal<'loading' | 'idle' | 'error'>('idle');
  readonly fBaseUnitUid = signal('');
  readonly bulkPackRows = signal<BulkPackRow[]>([]);
  readonly newBulkPackUnitUid = signal('');
  readonly newBulkPackFactor = signal('');

  // Weighed goods (ADR-0044 D-1b) — set via a post-create sub-resource call (setWeighing),
  // like the other sub-resources below; needs the product uid, so it can't be part of the
  // create/update anchor request.
  readonly fWeighed = signal(false);
  readonly fTareWeight = signal('');
  readonly fScaleStep = signal('');
  readonly fMaxSaleWeight = signal('');
  /**
   * Client-side pre-gate: the server requires a WEIGHT base unit to mark a product weighed
   * (still enforced as a backstop by setWeighing's own error handling), but disabling the
   * toggle up-front is friendlier than a round-trip rejection after the product is created.
   */
  readonly selectedBaseUnit = computed(() =>
    this.companyUnits().find((u) => u.uid === this.fBaseUnitUid()),
  );
  readonly baseUnitIsWeight = computed(() => this.selectedBaseUnit()?.dimensionType === 'WEIGHT');

  // ── Pack-factor guardrails (K4) ────────────────────────────────────────────
  // Same rules as the product-detail screen, and for the same reason: this one number decides how a
  // carton purchase is valued and how a carton sale is taken out of stock. State the direction in
  // words, echo the result, question anything below 1 — and never block, because a 0.5 kg pack of a
  // kg-based product is legitimate.

  /** The chosen base unit as a human label — the unit every pack size must be expressed IN. */
  readonly baseUnitLabel = computed(() => {
    const unit = this.selectedBaseUnit();
    if (unit) return unit.name || unit.code;
    return this.product()?.baseUnitName || this.product()?.baseUnitCode || 'base unit';
  });

  readonly newBulkPackUnit = computed(() =>
    this.companyUnits().find((u) => u.uid === this.newBulkPackUnitUid()),
  );
  readonly newBulkPackUnitLabel = computed(() => {
    const unit = this.newBulkPackUnit();
    return unit ? unit.name || unit.code : 'pack';
  });

  readonly newBulkPackFactorValue = computed<number | null>(() => {
    const raw = String(this.newBulkPackFactor() ?? '').trim();
    if (!raw) return null;
    const parsed = Number(raw);
    return Number.isFinite(parsed) ? parsed : null;
  });

  readonly bulkPackFactorInvalid = computed(() => {
    const raw = String(this.newBulkPackFactor() ?? '').trim();
    if (!raw) return false;
    const value = this.newBulkPackFactorValue();
    return value === null || value <= 0;
  });

  /** SOFT warning only — a pack smaller than the base unit is unusual, not illegal. */
  readonly bulkPackFactorBelowOne = computed(() => {
    const value = this.newBulkPackFactorValue();
    return value !== null && value > 0 && value < 1;
  });

  /** "1 Carton = 12 Pieces" — the entered factor read back so a reversed entry is obvious. */
  readonly bulkPackSizeInWords = computed(() => {
    const value = this.newBulkPackFactorValue();
    if (value === null || value <= 0) return '';
    return `1 ${this.newBulkPackUnitLabel()} = ${this.trimNumber(value)} ${this.baseUnitLabel()}`;
  });

  /** Inline validation message for the add-pack row; cleared on every successful add. */
  readonly bulkPackRowError = signal<string | null>(null);

  // ── Base-unit change guard (K4, edit mode only) ────────────────────────────
  /** The base unit the product was loaded with — the yardstick every stored quantity/cost is in. */
  private readonly loadedBaseUnitUid = signal('');
  readonly loadedBaseUnitLabel = computed(() => {
    const unit = this.companyUnits().find((u) => u.uid === this.loadedBaseUnitUid());
    if (unit) return unit.name || unit.code;
    return this.product()?.baseUnitName || this.product()?.baseUnitCode || 'the previous unit';
  });
  /** True once the user has moved an EXISTING product's base-unit picker off its saved value. */
  readonly baseUnitChanged = computed(
    () => !!this.loadedBaseUnitUid() && this.fBaseUnitUid() !== this.loadedBaseUnitUid(),
  );

  // Supplier search
  readonly supplierSearchQ = signal('');
  readonly supplierResults = signal<SupplierModel[]>([]);
  readonly supplierSearchState = signal<'idle' | 'loading' | 'done' | 'error'>('idle');
  readonly selectedSupplier = signal<SupplierModel | null>(null);
  readonly fPreferredSupplierId = signal('');

  // Reorder / planning
  readonly fReorderLevel = signal('');
  readonly fReorderQty = signal('');
  readonly fSafetyStock = signal('');
  readonly fMinStock = signal('');
  readonly fMaxStock = signal('');

  // ── Tab 4: Stock & Barcodes ───────────────────────────────────────────────
  readonly barcodeRows = signal<BarcodeRow[]>([]);
  private barcodeLocalIdSeq = 0;
  readonly newBarcodeValue = signal('');
  readonly newBarcodeBarcodeType = signal('');
  readonly newBarcodeUomUid = signal('');
  readonly newBarcodePrimary = signal(false);
  readonly openingQty = signal('');
  readonly openingNote = signal('');
  readonly activeBranchUid = computed(() => this.session.activeBranchUid() ?? '');

  // ── Tab 5: Branches ────────────────────────────────────────────────────────
  readonly companyBranches = signal<Branch[]>([]);
  readonly branchesState = signal<'loading' | 'idle' | 'error'>('idle');
  readonly allBranchesToggle = signal(true);
  readonly branchRows = signal<BranchAssignRow[]>([]);
  /** True when the item being edited already has branch rows on the server (ADR-0073 D-1). */
  readonly savedBranchRows = signal(false);

  // ── Save orchestration ────────────────────────────────────────────────────
  readonly saving = signal(false);
  readonly saveComplete = signal(false);
  readonly formError = signal<string | null>(null);
  readonly sectionResults = signal<SectionResult[]>([]);

  // ── Local id sequence for bulk packs ─────────────────────────────────────
  private bulkLocalIdSeq = 0;

  // ── Derived ───────────────────────────────────────────────────────────────
  readonly hasAnyFailure = computed(() =>
    this.sectionResults().some((r) => r.status === 'failed'),
  );
  readonly hasAllDone = computed(() => {
    const results = this.sectionResults();
    return results.length > 0 && results.every((r) => r.status === 'done');
  });
  /** True when the anchor (product create/update) step itself failed — nothing was saved,
   *  savedUid() is still null, and the sub-steps never ran. */
  readonly anchorFailed = computed(() => this.sectionResults()[0]?.status === 'failed');

  // ── Lifecycle ─────────────────────────────────────────────────────────────

  ngOnInit(): void {
    this.loadCompanies();
  }

  private loadCompanies(): void {
    this.companyState.set('loading');
    this.organisationService.current().subscribe({
      next: (org) => {
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.companyState.set('idle');
            if (list.length > 0) {
              const co = list[0];
              this.selectedCompanyId.set(co.id);
              this.loadDependencies(co.id, co.uid);
            }
            // In edit mode, load the product after companies are known.
            const editUid = this.uid();
            const copyUid = this.copyFrom();
            if (editUid) {
              this.loadProduct(editUid);
            } else if (copyUid) {
              this.loadCopySource(copyUid);
            }
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  private loadDependencies(companyId: string, companyUid: string): void {
    this.loadDepartments(companyId);
    this.loadUnits(companyId);
    this.loadPriceLists(companyId);
    this.loadBranches(companyUid);
  }

  private loadDepartments(companyId: string): void {
    this.productService.listCategories(companyId).subscribe({
      next: (list) => this.departments.set(list),
      error: () => undefined,
    });
    // The active branch's kitchen/bar stations and routing. A failure (no restaurant, no access)
    // simply hides "Prints at".
    forkJoin({
      stations: this.restaurantService.listStations(),
      routes: this.restaurantService.listCategoryRoutes(),
    }).subscribe({
      next: ({ stations, routes }) => {
        this.stations.set(
          stations
            .filter((s) => s.status === 'ACTIVE')
            .sort((a, b) => a.name.localeCompare(b.name)),
        );
        this.routes.set(routes);
      },
      error: () => undefined,
    });
  }

  /** The department field changed: a pick made for the old department no longer applies. */
  onCategoryChange(value: string): void {
    this.fCategory.set(value);
    this.fPrintsAt.set(null);
  }

  private loadUnits(companyId: string): void {
    this.unitsState.set('loading');
    this.productService.listUnits(companyId).subscribe({
      next: ({ rows }) => {
        const active = rows.filter((u) => u.status === 'ACTIVE');
        this.companyUnits.set(active);
        this.unitsState.set('idle');
        // Barcodes are fetched in parallel with the units that translate their numeric uomId —
        // whichever lands second has to do the mapping.
        this.resolveBarcodeUnits();
        // Auto-preselect if exactly one active unit (create mode).
        if (!this.isEdit() && active.length === 1 && !this.fBaseUnitUid()) {
          this.fBaseUnitUid.set(active[0].uid);
        }
      },
      error: () => this.unitsState.set('error'),
    });
  }

  private loadPriceLists(companyId: string): void {
    this.priceListsState.set('loading');
    this.productService.listPriceLists(companyId).subscribe({
      next: (rows) => {
        this.priceLists.set(rows.filter((pl) => pl.status === 'ACTIVE' || !pl.status));
        this.priceListsState.set('idle');
        // Initialise a default price row if none yet.
        if (!this.isEdit() && this.priceRows().length === 0) {
          this.addDefaultPriceRow();
        }
      },
      error: (err: unknown) => this.priceListsState.set(lookupFailure(err)),
    });
  }

  private addDefaultPriceRow(): void {
    const uid = this.defaultPriceListUid();
    this.priceRows.set([
      {
        priceListUid: uid,
        amount: '',
        currency: this.fCostCurrency(),
        effectiveFrom: this.todayIso(),
      },
    ]);
  }

  private loadBranches(companyUid: string): void {
    this.branchesState.set('loading');
    this.branchService.list(companyUid).subscribe({
      next: (rows) => {
        this.companyBranches.set(rows);
        this.branchesState.set('idle');
        // A copy fills the branch rows itself, from the product it copies.
        if (!this.isEdit() && !this.copyFrom()) {
          // Initialise all-branches rows.
          this.branchRows.set(
            rows.map((b) => ({
              branch: b,
              active: true,
              reorderLevel: '',
              branchPrice: '',
            })),
          );
        }
      },
      error: () => this.branchesState.set('error'),
    });
  }

  private loadProduct(editUid: string): void {
    this.productLoadState.set('loading');
    this.productService.getByUid(editUid).subscribe({
      next: (p) => {
        this.product.set(p);
        this.savedUid.set(p.uid);
        this.productLoadState.set('idle');
        this.patchFromProduct(p);
        // Scope company to the product's company.
        const matchCo = this.companies().find((c) => c.id === p.companyId);
        if (matchCo) {
          this.selectedCompanyId.set(matchCo.id);
          this.loadDependencies(matchCo.id, matchCo.uid);
        }
        // Load sub-resources.
        this.loadProductSubResources(editUid);
      },
      error: () => this.productLoadState.set('error'),
    });
  }

  /**
   * Copy product (#489): fill the empty form from an existing product. Everything that identifies
   * one item is left out: code, barcodes and stock. Read in one go, so a half-loaded copy can never
   * be saved without, say, its pack units.
   */
  private loadCopySource(sourceUid: string): void {
    this.copyState.set('loading');
    this.productService
      .getByUid(sourceUid)
      .pipe(
        switchMap((p) => {
          const co = this.companies().find((c) => c.id === p.companyId);
          if (!co) return throwError(() => new Error('The product belongs to another company.'));
          return forkJoin({
            product: of(p),
            company: of(co),
            branches: this.branchService.list(co.uid),
            packs: this.productService.listBulkPacks(sourceUid),
            prices: this.productService.listPrices(sourceUid),
            saved: this.productService.listBranches(sourceUid),
          });
        }),
      )
      .subscribe({
        next: ({ product, company, branches, packs, prices, saved }) => {
          if (this.selectedCompanyId() !== company.id) {
            this.selectedCompanyId.set(company.id);
            this.loadDependencies(company.id, company.uid);
          }
          this.patchFromProduct(product);
          this.fCode.set('');
          this.fName.set(`${product.name} (copy)`);
          this.loadedBaseUnitUid.set('');
          this.bulkPackRows.set(
            packs.map((bp) => ({
              localId: ++this.bulkLocalIdSeq,
              unitUid: bp.unitUid,
              factorToBase: bp.factorToBase,
            })),
          );
          if (prices.length > 0) {
            this.priceRows.set(
              prices.map((pr) => ({
                priceListUid: pr.priceListUid,
                amount: pr.price.amount,
                currency: pr.price.currency,
                effectiveFrom: this.todayIso(),
                unitUid: pr.unitUid ?? undefined,
                unitName: pr.unitName ?? undefined,
              })),
            );
          }
          this.companyBranches.set(branches);
          const byBranch = new Map(saved.map((r) => [r.branchId, r]));
          this.branchRows.set(
            branches.map((b) => {
              const row = byBranch.get(b.id);
              return {
                branch: b,
                // No rows = sold at every branch (ADR-0073 D-1).
                active: saved.length === 0 || (row !== undefined && row.active !== false),
                reorderLevel: row?.reorderLevel != null ? String(row.reorderLevel) : '',
                branchPrice: row?.branchPrice != null ? String(row.branchPrice) : '',
              };
            }),
          );
          this.allBranchesToggle.set(this.branchRows().every((r) => r.active));
          this.copyState.set('idle');
        },
        error: () => this.copyState.set('error'),
      });
  }

  private loadProductSubResources(editUid: string): void {
    this.productService.listBarcodes(editUid).subscribe({
      next: (rows) => {
        // The type and the unit are part of the barcode, not decoration: the POS honours the unit
        // when scanning (a label registered against CARTON rings a carton), so dropping them here
        // left the wizard unable to show — or preserve — the field that drives a scan.
        this.barcodeRows.set(
          rows.map((b) => ({
            localId: ++this.barcodeLocalIdSeq,
            savedUid: b.uid,
            barcode: b.barcode,
            barcodeType: b.barcodeType ?? '',
            uomId: b.uomId != null ? String(b.uomId) : undefined,
            uomUid: this.unitUidForId(b.uomId),
            isPrimary: b.primary,
          })),
        );
      },
      error: () => undefined,
    });

    this.productService.listBulkPacks(editUid).subscribe({
      next: (rows) => {
        this.bulkPackRows.set(
          rows.map((bp) => ({
            localId: ++this.bulkLocalIdSeq,
            savedUid: bp.uid,
            unitUid: bp.unitUid,
            factorToBase: bp.factorToBase,
          })),
        );
      },
      error: () => undefined,
    });

    this.productService.listPrices(editUid).subscribe({
      next: (rows) => {
        if (rows.length > 0) {
          this.priceRows.set(
            rows.map((pr) => ({
              priceListUid: pr.priceListUid,
              amount: pr.price.amount,
              currency: pr.price.currency,
              effectiveFrom: this.todayIso(),
              unitUid: pr.unitUid ?? undefined,
              unitName: pr.unitName ?? undefined,
            })),
          );
        }
      },
      error: () => undefined,
    });

    this.productService.listBranches(editUid).subscribe({
      next: (rows) => {
        // Merge with companyBranches.
        const branchIdSet = new Set(rows.map((r) => r.branchId));
        // PRD-09: show the saved branch overrides (BigDecimal → JSON number; coerce to string).
        const byBranch = new Map(rows.map((r) => [r.branchId, r]));
        const noRows = rows.length === 0; // no rows = sold at every branch (ADR-0073 D-1)
        this.savedBranchRows.set(!noRows);
        this.branchRows.set(
          this.companyBranches().map((b) => {
            const saved = byBranch.get(b.id);
            return {
              branch: b,
              active: noRows ? true : saved?.active !== false && branchIdSet.has(b.id),
              reorderLevel: saved?.reorderLevel != null ? String(saved.reorderLevel) : '',
              branchPrice: saved?.branchPrice != null ? String(saved.branchPrice) : '',
              hadPrice: saved?.branchPrice != null,
            };
          }),
        );
        // "All branches" stays on only when every branch has an active row (or none exist).
        if (!noRows && this.branchRows().some((r) => !r.active)) {
          this.allBranchesToggle.set(false);
        }
      },
      error: () => undefined,
    });
  }

  private patchFromProduct(p: ProductModel): void {
    this.fCode.set(p.code ?? '');
    this.fName.set(p.name ?? '');
    this.fDescription.set(p.description ?? '');
    this.fType.set(p.type);
    this.fCategory.set(p.category ?? '');
    this.fBrand.set(p.brand ?? '');
    this.fManufacturer.set(p.manufacturer ?? '');
    this.fSellable.set(p.sellable);
    this.fStockable.set(p.stockable);
    this.fPurchasable.set(p.purchasable ?? true);
    this.fVatStatus.set(p.vatStatus ?? 'STANDARD');
    this.fRestrictedKind.set(p.restrictedKind ?? 'NONE');
    this.fHsCode.set(p.hsCode ?? '');
    this.fImageUrl.set(p.imageUrl ?? '');
    this.fNotes.set(p.notes ?? '');
    this.fLotTracked.set(p.lotTracked ?? false);
    this.fSerialTracked.set(p.serialTracked ?? false);
    this.fWarrantyMonths.set(p.warrantyMonths != null ? String(p.warrantyMonths) : '');
    this.fExpiryTracked.set(p.expiryTracked ?? false);
    this.fNearExpiryDays.set(p.nearExpiryDays != null ? String(p.nearExpiryDays) : '');
    this.loadedNearExpiryDays.set(p.nearExpiryDays ?? null);
    this.fCostAmount.set(p.cost?.amount ?? '');
    this.fCostCurrency.set(p.cost?.currency ?? 'TZS');
    this.fBaseUnitUid.set(p.baseUnitUid ?? '');
    this.loadedBaseUnitUid.set(p.baseUnitUid ?? '');
    // BigDecimal → JSON number on the wire: String()-coerce so a later .trim() never throws.
    this.fReorderLevel.set(p.reorderLevel != null ? String(p.reorderLevel) : '');
    this.fReorderQty.set(p.reorderQty != null ? String(p.reorderQty) : '');
    this.fSafetyStock.set(p.safetyStock != null ? String(p.safetyStock) : '');
    this.fMinStock.set(p.minStock != null ? String(p.minStock) : '');
    this.fMaxStock.set(p.maxStock != null ? String(p.maxStock) : '');
    if (p.preferredSupplierId) {
      this.fPreferredSupplierId.set(p.preferredSupplierId);
    }
    // ADR-0044 D-1b: tare/scaleStep/maxSaleWeight are BigDecimal on the wire (JSON numbers), same
    // as reorderLevel/weight — String()-coerce so a later .trim() on the signal never throws
    // (wire-number-vs-string gotcha).
    this.fWeighed.set(p.weighed ?? false);
    this.fTareWeight.set(p.tareWeight != null ? String(p.tareWeight) : '');
    this.fScaleStep.set(p.scaleStep != null ? String(p.scaleStep) : '');
    this.fMaxSaleWeight.set(p.maxSaleWeight != null ? String(p.maxSaleWeight) : '');
  }

  // ── Company change ────────────────────────────────────────────────────────

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    const co = this.companies().find((c) => c.id === id);
    if (co) {
      this.loadDependencies(id, co.uid);
    }
    this.fBaseUnitUid.set('');
    // Units belong to a company: the old baseline is meaningless here, so drop it rather than let
    // it fire a "you changed the base unit" warning about a unit from another company.
    this.loadedBaseUnitUid.set('');
    // The base unit picker is being reset — a stale "weighed" can't be validated against it.
    this.fWeighed.set(false);
    this.priceRows.set([]);
    this.branchRows.set([]);
    this.savedBranchRows.set(false);
  }

  // ── Base unit change ─────────────────────────────────────────────────────────

  /** Moving off a weight base unit while "Sold by weight" is on must never leave an invalid combination. */
  onBaseUnitChange(unitUid: string): void {
    this.fBaseUnitUid.set(unitUid);
    if (this.fWeighed() && !this.baseUnitIsWeight()) {
      this.fWeighed.set(false);
    }
  }

  /** Backstop against the (disabled) toggle being flipped on for a non-weight base unit. */
  onWeighedToggle(on: boolean): void {
    this.fWeighed.set(on && this.baseUnitIsWeight());
  }

  // ── Type change ───────────────────────────────────────────────────────────

  onTypeChange(t: ProductType): void {
    this.fType.set(t);
    // BR-PROD-01
    if (t === 'SERVICE') {
      this.fStockable.set(false);
    }
  }

  // ── Tab nav ───────────────────────────────────────────────────────────────

  setTab(tab: TabId): void {
    this.activeTab.set(tab);
  }

  // ── Barcodes ─────────────────────────────────────────────────────────────

  addBarcodeRow(): void {
    const val = this.newBarcodeValue().trim();
    if (!val) return;
    const rows = this.barcodeRows();
    const isPrimary = this.newBarcodePrimary() || rows.length === 0;
    const row: BarcodeRow = {
      localId: ++this.barcodeLocalIdSeq,
      barcode: val,
      barcodeType: this.newBarcodeBarcodeType().trim(),
      uomUid: this.newBarcodeUomUid().trim(),
      isPrimary,
    };
    // Ensure only one primary.
    if (isPrimary) {
      this.barcodeRows.set([...rows.map((r) => ({ ...r, isPrimary: false })), row]);
    } else {
      this.barcodeRows.update((r) => [...r, row]);
    }
    this.newBarcodeValue.set('');
    this.newBarcodeBarcodeType.set('');
    this.newBarcodeUomUid.set('');
    this.newBarcodePrimary.set(false);
  }

  removeBarcodeRow(localId: number): void {
    this.barcodeRows.update((rows) => rows.filter((r) => r.localId !== localId));
  }

  setPrimaryBarcode(localId: number): void {
    this.barcodeRows.update((rows) =>
      rows.map((r) => ({ ...r, isPrimary: r.localId === localId })),
    );
  }

  // ── Bulk packs ────────────────────────────────────────────────────────────

  addBulkPackRow(): void {
    const unitUid = String(this.newBulkPackUnitUid() ?? '').trim();
    // ngModel on a type="number" input hands back a JS number (or null) — coerce before trimming.
    const factor = String(this.newBulkPackFactor() ?? '').trim();
    if (!unitUid) {
      this.bulkPackRowError.set('Choose the pack unit first.');
      return;
    }
    if (!factor) {
      this.bulkPackRowError.set(
        `Enter how many ${this.baseUnitLabel()} make one ${this.newBulkPackUnitLabel()}.`,
      );
      return;
    }
    const factorValue = Number(factor);
    if (!Number.isFinite(factorValue) || factorValue <= 0) {
      this.bulkPackRowError.set('The pack size must be a number greater than zero.');
      return;
    }
    this.bulkPackRowError.set(null);
    this.bulkPackRows.update((rows) => [
      ...rows,
      { localId: ++this.bulkLocalIdSeq, unitUid, factorToBase: factor },
    ]);
    this.newBulkPackUnitUid.set('');
    this.newBulkPackFactor.set('');
  }

  removeBulkPackRow(localId: number): void {
    const row = this.bulkPackRows().find((r) => r.localId === localId);
    const productUid = this.uid();
    // A row that only ever existed on screen is dropped locally. A persisted one has to be deleted
    // on the server too — otherwise removing a pack here looked like it worked and changed nothing.
    if (row?.savedUid && productUid) {
      this.productService.removeBulkPack(productUid, row.savedUid).subscribe({
        next: () => this.bulkPackRows.update((rows) => rows.filter((r) => r.localId !== localId)),
        error: (err) =>
          this.bulkPackRowError.set(this.messageFrom(err, 'Could not remove this pack unit.')),
      });
      return;
    }
    this.bulkPackRows.update((rows) => rows.filter((r) => r.localId !== localId));
  }

  // ── Prices ────────────────────────────────────────────────────────────────

  addPriceRow(): void {
    this.priceRows.update((rows) => [
      ...rows,
      {
        priceListUid: this.defaultPriceListUid(),
        amount: '',
        currency: this.fCostCurrency() || 'TZS',
        effectiveFrom: this.todayIso(),
      },
    ]);
  }

  removePriceRow(idx: number): void {
    this.priceRows.update((rows) => rows.filter((_, i) => i !== idx));
  }

  updatePriceRow(idx: number, patch: Partial<PriceRow>): void {
    this.priceRows.update((rows) =>
      rows.map((r, i) => (i === idx ? { ...r, ...patch } : r)),
    );
  }

  // ── Branches ─────────────────────────────────────────────────────────────

  onAllBranchesToggleChange(on: boolean): void {
    this.allBranchesToggle.set(on);
    if (on) {
      this.branchRows.update((rows) => rows.map((r) => ({ ...r, active: true })));
    }
  }

  updateBranchRow(idx: number, patch: Partial<BranchAssignRow>): void {
    this.branchRows.update((rows) =>
      rows.map((r, i) => (i === idx ? { ...r, ...patch } : r)),
    );
    // If any branch is deselected, turn off the "all branches" toggle.
    if (patch.active === false) {
      this.allBranchesToggle.set(false);
    }
  }

  // ── Supplier search ───────────────────────────────────────────────────────

  searchSuppliers(): void {
    const q = this.supplierSearchQ().trim();
    const companyId = this.selectedCompanyId();
    if (!q || !companyId) return;
    this.supplierSearchState.set('loading');
    this.supplierService.list(companyId, q, 0, 20).subscribe({
      next: ({ rows }) => {
        this.supplierResults.set(rows);
        this.supplierSearchState.set('done');
      },
      error: () => {
        this.supplierResults.set([]);
        this.supplierSearchState.set('error');
      },
    });
  }

  selectSupplier(s: SupplierModel): void {
    this.selectedSupplier.set(s);
    this.fPreferredSupplierId.set(s.id);
    this.supplierSearchQ.set(s.displayName);
    this.supplierResults.set([]);
    this.supplierSearchState.set('idle');
  }

  clearSupplier(): void {
    this.selectedSupplier.set(null);
    this.fPreferredSupplierId.set('');
    this.supplierSearchQ.set('');
    this.supplierResults.set([]);
    this.supplierSearchState.set('idle');
  }

  // ── Save orchestration ─────────────────────────────────────────────────────

  /**
   * Validates required fields then runs the save sequence:
   * 1. Anchor (create/update product)
   * 2. Selling prices
   * 3. Barcodes
   * 4. Bulk packs
   * 5. Branch assignments
   * 6. Opening stock
   */
  save(): void {
    if (this.saving()) return;
    // A half-loaded copy would be saved without its pack units, prices or branches.
    if (this.copyFrom() && this.copyState() !== 'idle') return;

    const name = this.fName().trim();
    const baseUnitUid = this.fBaseUnitUid();
    const companyId = this.selectedCompanyId();
    const company = this.companies().find((c) => c.id === companyId);

    if (!name) {
      this.formError.set('Name is required.');
      this.setTab('general');
      return;
    }
    if (!baseUnitUid) {
      this.formError.set('Base unit is required.');
      this.setTab('supplier');
      return;
    }
    if (!company) {
      this.formError.set('Select a company.');
      return;
    }

    if (this.departmentIsNew() && !this.fPrintsAt()) {
      this.formError.set(
        `"${this.fCategory().trim()}" is a new department. Choose where its orders print.`,
      );
      this.setTab('general');
      return;
    }

    // Validate exactly one primary barcode if rows exist.
    const barcodes = this.barcodeRows();
    if (barcodes.length > 0 && !barcodes.some((b) => b.isPrimary)) {
      this.formError.set('One barcode must be marked as primary.');
      this.setTab('stock');
      return;
    }

    // LUI-04: "1,800" is a valid amount; it is sent as "1800". Anything unreadable is stopped
    // here with a message that opens the Pricing tab, instead of a server error on another tab.
    const costAmount = normaliseAmount(this.fCostAmount());
    const badPriceRow = this.priceRows().some((r) => isInvalidAmount(r.amount));
    if (costAmount === null || badPriceRow) {
      this.formError.set(
        `${costAmount === null ? 'Cost price' : 'Selling price'}: ${INVALID_AMOUNT_MESSAGE}`,
      );
      this.setTab('pricing');
      return;
    }

    const nearDays = this.nearExpiryDays();
    if (nearDays !== undefined && (!Number.isInteger(nearDays) || nearDays < 1 || nearDays > 730)) {
      this.formError.set('Expiry warning days must be a whole number from 1 to 730.');
      return;
    }

    this.formError.set(null);
    this.saving.set(true);
    this.saveComplete.set(false);

    const sections: SectionResult[] = [
      { label: 'Product', status: 'pending', error: null },
      { label: 'Selling prices', status: 'pending', error: null },
      { label: 'Barcodes', status: 'pending', error: null },
      { label: 'Pack units', status: 'pending', error: null },
      { label: 'Branch availability', status: 'pending', error: null },
      { label: 'Opening stock', status: 'pending', error: null },
      { label: 'Weighed goods', status: 'pending', error: null },
    ];
    if (this.pendingRoute()) {
      sections.push({ label: 'Kitchen / bar printing', status: 'pending', error: null });
    }
    this.sectionResults.set(sections);

    const cost: Money | undefined = costAmount
      ? { amount: costAmount, currency: this.fCostCurrency() || 'TZS' }
      : undefined;

    const isService = this.fType() === 'SERVICE';

    // Step 1: Create or update.
    this.setSection(0, 'saving');

    const anchor$ = this.isEdit()
      ? this.buildUpdateRequest(baseUnitUid, cost, isService)
      : this.buildCreateRequest(company.uid, baseUnitUid, cost, isService);

    anchor$.subscribe({
      next: (saved) => {
        this.savedUid.set(saved.uid);
        this.product.set(this.keepGroup(saved));
        this.setSection(0, 'done');
        this.runSubSteps(saved.uid);
      },
      error: (err) => {
        // The anchor is the product itself — nothing was saved. Surface this clearly on-screen
        // (both the inline form banner and the result panel below) rather than relying on the
        // global HTTP-error toast/modal, which otherwise makes the Save button look inert.
        const msg = this.messageFrom(err, 'Could not save the product.');
        this.setSection(0, 'failed', msg);
        this.formError.set(msg);
        this.saveComplete.set(true);
        this.saving.set(false);
      },
    });
  }

  private buildCreateRequest(
    companyUid: string,
    baseUnitUid: string,
    cost: Money | undefined,
    isService: boolean,
  ) {
    const req: CreateProductRequest = {
      companyUid,
      code: this.fCode().trim() || undefined,
      name: this.fName().trim(),
      description: this.fDescription().trim() || undefined,
      type: this.fType(),
      sellable: this.fSellable(),
      stockable: isService ? false : this.fStockable(),
      purchasable: this.fPurchasable(),
      baseUnitUid,
      cost,
      vatStatus: this.fVatStatus(),
      category: this.fCategory().trim() || undefined,
      brand: this.fBrand().trim() || undefined,
      manufacturer: this.fManufacturer().trim() || undefined,
      preferredSupplierId: this.fPreferredSupplierId() || undefined,
      hsCode: this.fHsCode().trim() || undefined,
      imageUrl: this.fImageUrl().trim() || undefined,
      notes: this.fNotes().trim() || undefined,
      lotTracked: this.fLotTracked() || undefined,
      serialTracked: this.fSerialTracked() || undefined,
      warrantyMonths: this.warrantyMonths(),
      expiryTracked: this.fExpiryTracked() || undefined,
      nearExpiryDays: this.nearExpiryDays(),
      reorderLevel: this.fReorderLevel().trim() || undefined,
      reorderQty: this.fReorderQty().trim() || undefined,
      safetyStock: this.fSafetyStock().trim() || undefined,
      minStock: this.fMinStock().trim() || undefined,
      maxStock: this.fMaxStock().trim() || undefined,
      restrictedKind: this.fRestrictedKind(),
    };
    return this.productService.create(req);
  }

  private buildUpdateRequest(
    baseUnitUid: string,
    cost: Money | undefined,
    isService: boolean,
  ) {
    const req: UpdateProductRequest = {
      name: this.fName().trim(),
      description: this.fDescription().trim() || undefined,
      type: this.fType(),
      sellable: this.fSellable(),
      stockable: isService ? false : this.fStockable(),
      purchasable: this.fPurchasable(),
      baseUnitUid,
      cost,
      vatStatus: this.fVatStatus(),
      // PRD-03: '' clears a descriptive field on update; absent would leave it unchanged.
      category: this.fCategory().trim(),
      brand: this.fBrand().trim(),
      manufacturer: this.fManufacturer().trim(),
      preferredSupplierId: this.fPreferredSupplierId() || undefined,
      hsCode: this.fHsCode().trim(),
      imageUrl: this.fImageUrl().trim(),
      notes: this.fNotes().trim(),
      // PRD-04: explicit booleans so switching tracking OFF is also saved.
      lotTracked: this.fLotTracked(),
      serialTracked: this.fSerialTracked(),
      warrantyMonths: this.warrantyMonths(),
      expiryTracked: this.fExpiryTracked(),
      nearExpiryDays: this.nearExpiryDays(),
      reorderLevel: this.fReorderLevel().trim() || undefined,
      reorderQty: this.fReorderQty().trim() || undefined,
      safetyStock: this.fSafetyStock().trim() || undefined,
      minStock: this.fMinStock().trim() || undefined,
      maxStock: this.fMaxStock().trim() || undefined,
      restrictedKind: this.fRestrictedKind(),
      clearFields: this.emptiedPlanningFields(),
    };
    return this.productService.update(this.uid()!, req);
  }

  /**
   * PRD-05: the server leaves an omitted planning field unchanged, so a field this form shows and
   * the user emptied must be named explicitly to be cleared.
   */
  private emptiedPlanningFields(): ClearableProductField[] {
    const fields: [ClearableProductField, string][] = [
      ['reorderLevel', this.fReorderLevel()],
      ['reorderQty', this.fReorderQty()],
      ['safetyStock', this.fSafetyStock()],
      ['minStock', this.fMinStock()],
      ['maxStock', this.fMaxStock()],
      ['preferredSupplierId', this.fPreferredSupplierId()],
    ];
    // Only for an item whose form shows the field, so every other product sends what it always did.
    if (this.fSerialTracked()) fields.push(['warrantyMonths', String(this.fWarrantyMonths() ?? '')]);
    if (this.showNearExpiry() && this.loadedNearExpiryDays() !== null) {
      fields.push(['nearExpiryDays', String(this.fNearExpiryDays() ?? '')]);
    }
    return fields.filter(([, v]) => !String(v ?? '').trim()).map(([k]) => k);
  }

  /** The number typed, only for an item tracked by batch or expiry; undefined = company setting. */
  private nearExpiryDays(): number | undefined {
    const raw = String(this.fNearExpiryDays() ?? '').trim();
    return this.showNearExpiry() && raw ? Number(raw) : undefined;
  }

  /** The number typed, only for an item tracked by serial number; undefined = none. */
  private warrantyMonths(): number | undefined {
    const raw = String(this.fWarrantyMonths() ?? '').trim();
    return this.fSerialTracked() && raw ? Number(raw) : undefined;
  }

  private runSubSteps(productUid: string): void {
    // Packs first: the server refuses a pack's price or barcode until the pack exists.
    this.runBulkPacks(productUid)
      .then(() => this.runPrices(productUid))
      .then(() => this.runBarcodes(productUid))
      .then(() => this.runBranches(productUid))
      .then(() => this.runOpeningStock(productUid))
      .then(() => this.runWeighing(productUid))
      .then(() => this.runPrintsAt())
      .finally(() => {
        this.saving.set(false);
        this.saveComplete.set(true);
      });
  }

  // ── Sub-step: prices ──────────────────────────────────────────────────────

  private runPrices(productUid: string): Promise<void> {
    const rows = this.priceRows().filter((r) => normaliseAmount(r.amount) && r.priceListUid);
    if (rows.length === 0) {
      this.setSection(1, 'done');
      return Promise.resolve();
    }
    this.setSection(1, 'saving');
    return new Promise((resolve) => {
      // Sequential to avoid race on the same price-list.
      const runNext = (idx: number) => {
        if (idx >= rows.length) {
          this.setSection(1, 'done');
          resolve();
          return;
        }
        const row = rows[idx];
        const req: SetProductPriceRequest = {
          priceListUid: row.priceListUid,
          price: { amount: normaliseAmount(row.amount) ?? '', currency: row.currency || 'TZS' },
          effectiveFrom: row.effectiveFrom || this.todayIso(),
          ...(row.unitUid ? { unitUid: row.unitUid } : {}),
        };
        this.productService.setPrice(productUid, req).subscribe({
          next: () => runNext(idx + 1),
          error: (err) => {
            this.setSection(1, 'failed', this.messageFrom(err, 'Could not set selling price.'));
            resolve();
          },
        });
      };
      runNext(0);
    });
  }

  // ── Sub-step: barcodes ────────────────────────────────────────────────────

  private runBarcodes(productUid: string): Promise<void> {
    // Only rows that are not already on the server. Re-POSTing a persisted barcode 409s on the
    // unique constraint, and (before this guard) that aborted the loop and silently dropped every
    // row below it — including one the user had just typed.
    const rows = this.barcodeRows().filter((r) => r.barcode.trim() && !r.savedUid);
    if (rows.length === 0) {
      this.setSection(2, 'done');
      return Promise.resolve();
    }
    this.setSection(2, 'saving');
    return new Promise((resolve) => {
      const failures: string[] = [];
      const runNext = (idx: number) => {
        if (idx >= rows.length) {
          if (failures.length > 0) this.setSection(2, 'failed', failures.join(' '));
          else this.setSection(2, 'done');
          resolve();
          return;
        }
        const row = rows[idx];
        const req: AddBarcodeRequest = {
          barcode: row.barcode,
          isPrimary: row.isPrimary,
          primary: row.isPrimary, // compat
          barcodeType: row.barcodeType || undefined,
          unitUid: row.uomUid || undefined,
        };
        this.productService.addBarcode(productUid, req).subscribe({
          next: (saved) => {
            // Stamp it so a retry or a second save does not try to create it again.
            if (saved?.uid) this.markBarcodeSaved(row.localId, saved.uid);
            runNext(idx + 1);
          },
          error: (err) => {
            // Carry on: one bad row must not strand the rest.
            failures.push(this.messageFrom(err, `Could not add barcode ${row.barcode}.`));
            runNext(idx + 1);
          },
        });
      };
      runNext(0);
    });
  }

  private markBarcodeSaved(localId: number, uid: string): void {
    this.barcodeRows.update((rows) =>
      rows.map((r) => (r.localId === localId ? { ...r, savedUid: uid } : r)));
  }

  private markBulkPackSaved(localId: number, uid: string): void {
    this.bulkPackRows.update((rows) =>
      rows.map((r) => (r.localId === localId ? { ...r, savedUid: uid } : r)));
  }

  // ── Sub-step: bulk packs ──────────────────────────────────────────────────

  private runBulkPacks(productUid: string): Promise<void> {
    // Same guard as barcodes. Without it, editing a product re-POSTed its existing CARTON row,
    // hit uq_product_bulk_pack_unit, aborted, and silently never created the OUTER row the user
    // had just added — while the screen went on rendering it from local state.
    const rows = this.bulkPackRows().filter((r) => !r.savedUid);
    if (rows.length === 0) {
      this.setSection(3, 'done');
      return Promise.resolve();
    }
    this.setSection(3, 'saving');
    return new Promise((resolve) => {
      const failures: string[] = [];
      const runNext = (idx: number) => {
        if (idx >= rows.length) {
          if (failures.length > 0) this.setSection(3, 'failed', failures.join(' '));
          else this.setSection(3, 'done');
          resolve();
          return;
        }
        const row = rows[idx];
        const req: CreateBulkPackRequest = {
          unitUid: row.unitUid,
          factorToBase: row.factorToBase,
        };
        this.productService.addBulkPack(productUid, req).subscribe({
          next: (saved) => {
            if (saved?.uid) this.markBulkPackSaved(row.localId, saved.uid);
            runNext(idx + 1);
          },
          error: (err) => {
            failures.push(this.messageFrom(err, 'Could not add pack unit.'));
            runNext(idx + 1);
          },
        });
      };
      runNext(0);
    });
  }

  // ── Sub-step: branches ────────────────────────────────────────────────────

  private runBranches(productUid: string): Promise<void> {
    const rows = this.branchRows();
    // Every row is sent: an unticked branch must be recorded as not sold there (ADR-0073 D-4).
    const allOn = this.allBranchesToggle();
    const toAssign = rows.map((r) => (allOn ? { ...r, active: true } : r));

    // "All branches" with nothing branch-specific, on an item with no branch rows yet: write
    // nothing. No rows = sold at every branch, INCLUDING ones opened later (ADR-0073 D-1). Writing
    // a sold-here row for each existing branch instead would hide the item at the next branch
    // until someone ticks it there — how a newly opened branch ended up missing items.
    const nothingBranchSpecific = toAssign.every(
      (r) =>
        !String(r.branchPrice ?? '').trim() && !String(r.reorderLevel ?? '').trim() && !r.hadPrice,
    );
    if (allOn && !this.savedBranchRows() && nothingBranchSpecific) {
      this.setSection(4, 'done');
      return Promise.resolve();
    }

    if (toAssign.length === 0) {
      this.setSection(4, 'done');
      return Promise.resolve();
    }
    this.setSection(4, 'saving');
    return new Promise((resolve) => {
      const runNext = (idx: number) => {
        if (idx >= toAssign.length) {
          this.setSection(4, 'done');
          resolve();
          return;
        }
        const row = toAssign[idx];
        const req: AssignProductBranchRequest = {
          branchUid: row.branch.uid,
          active: row.active,
          reorderLevel: String(row.reorderLevel ?? '').trim() || undefined,
          branchPrice: String(row.branchPrice ?? '').trim() || undefined,
        };
        if (!req.branchPrice && row.hadPrice) req.clearBranchPrice = true;
        this.productService.assignBranch(productUid, req).subscribe({
          next: () => runNext(idx + 1),
          error: (err) => {
            this.setSection(4, 'failed', this.messageFrom(err, 'Could not assign branch.'));
            resolve();
          },
        });
      };
      runNext(0);
    });
  }

  // ── Sub-step: opening stock ────────────────────────────────────────────────

  private runOpeningStock(productUid: string): Promise<void> {
    const isStockable = this.fType() === 'SERVICE' ? false : this.fStockable();
    const qty = this.openingQty().trim();
    if (!isStockable || !qty || +qty <= 0) {
      this.setSection(5, 'done');
      return Promise.resolve();
    }
    if (!this.activeBranchUid()) {
      this.setSection(
        5,
        'failed',
        'No active branch set — opening stock was not seeded. Switch branch and retry.',
      );
      return Promise.resolve();
    }
    this.setSection(5, 'saving');
    const req: OpeningBalanceRequest = {
      productUid,
      quantity: qty,
      note: this.openingNote().trim() || undefined,
    };
    return new Promise((resolve) => {
      this.stockService.openingBalance(req).subscribe({
        next: () => {
          this.setSection(5, 'done');
          resolve();
        },
        error: (err) => {
          this.setSection(5, 'failed', this.messageFrom(err, 'Could not seed opening stock.'));
          resolve();
        },
      });
    });
  }

  // ── Sub-step: weighed goods (ADR-0044 D-1b) ──────────────────────────────────

  /**
   * Chained after the product exists (needs its uid). Only calls setWeighing when "Sold by
   * weight" is on — skipped (section 'done', no request) otherwise so a plain product isn't
   * touched by a weighing call at all. A rejection here (e.g. base unit isn't a weight unit)
   * only fails this section — the product itself is already saved, so the result panel shows
   * "Product saved. Some details need attention." rather than implying nothing was saved.
   */
  private runWeighing(productUid: string): Promise<void> {
    if (!this.fWeighed()) {
      this.setSection(6, 'done');
      return Promise.resolve();
    }
    this.setSection(6, 'saving');
    const req: SetProductWeighingRequest = {
      weighed: true,
      tareWeight: this.fTareWeight().trim() || null,
      scaleStep: this.fScaleStep().trim() || null,
      maxSaleWeight: this.fMaxSaleWeight().trim() || null,
    };
    return new Promise((resolve) => {
      this.productService.setWeighing(productUid, req).subscribe({
        next: (updated) => {
          this.product.set(this.keepGroup(updated));
          this.setSection(6, 'done');
          resolve();
        },
        error: (err) => {
          this.setSection(6, 'failed', this.messageFrom(err, 'Could not save the weighed-goods profile.'));
          resolve();
        },
      });
    });
  }

  // ── Sub-step: where the department prints ─────────────────────────────────

  private runPrintsAt(): Promise<void> {
    const change = this.pendingRoute();
    const idx = PRINTS_AT_SECTION;
    if (!change) return Promise.resolve();
    this.setSection(idx, 'saving');
    return new Promise((resolve) => {
      this.restaurantService.setCategoryRoute(change.category, change.stationUid).subscribe({
        next: (route) => {
          const key = departmentKey(route.category);
          this.routes.update((rs) => [
            ...rs.filter((r) => departmentKey(r.category) !== key),
            route,
          ]);
          this.fPrintsAt.set(null);
          this.setSection(idx, 'done');
          resolve();
        },
        error: (err) => {
          this.setSection(idx, 'failed', this.messageFrom(err, 'Could not set where it prints.'));
          resolve();
        },
      });
    });
  }

  // ── Retry a failed section ─────────────────────────────────────────────────

  retrySection(idx: number): void {
    const productUid = this.savedUid();
    if (!productUid) return;
    this.setSection(idx, 'pending');
    const retriers: (() => Promise<void>)[] = [
      () => Promise.resolve(), // anchor not retried here
      () => this.runPrices(productUid),
      () => this.runBarcodes(productUid),
      () => this.runBulkPacks(productUid),
      () => this.runBranches(productUid),
      () => this.runOpeningStock(productUid),
      () => this.runWeighing(productUid),
      () => this.runPrintsAt(),
    ];
    retriers[idx]?.();
  }

  openProduct(): void {
    const uid = this.savedUid();
    if (uid) {
      this.router.navigate(['/admin/products/uid', uid]);
    }
  }

  // ── Helpers ───────────────────────────────────────────────────────────────

  private setSection(idx: number, status: SectionStatus, error: string | null = null): void {
    this.sectionResults.update((sections) =>
      sections.map((s, i) => (i === idx ? { ...s, status, error } : s)),
    );
  }

  private todayIso(): string {
    return todayLocal();
  }

  /** Saving answers without the variant group; it has not changed. */
  private keepGroup(saved: ProductModel): ProductModel {
    const before = this.product();
    return before && before.uid === saved.uid
      ? { ...saved, variantGroupUid: before.variantGroupUid, variantGroupName: before.variantGroupName }
      : saved;
  }

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }

  priceListLabel(uid: string): string {
    const pl = this.priceLists().find((p) => p.uid === uid);
    return pl ? `${pl.code} — ${pl.name}` : uid;
  }

  unitLabel(uid: string): string {
    const u = this.companyUnits().find((u) => u.uid === uid);
    return u ? `${u.code} — ${u.name}` : uid;
  }

  /** Translates the numeric unit id a barcode carries on the wire into the uid this screen uses. */
  private unitUidForId(uomId: string | null | undefined): string {
    if (uomId == null || uomId === '') return '';
    return this.companyUnits().find((u) => u.id === String(uomId))?.uid ?? '';
  }

  private resolveBarcodeUnits(): void {
    this.barcodeRows.update((rows) =>
      rows.map((r) => (!r.uomUid && r.uomId ? { ...r, uomUid: this.unitUidForId(r.uomId) } : r)),
    );
  }

  /**
   * The unit a barcode is keyed to. An id that matches no ACTIVE unit (archived, or another
   * company's) still shows as a unit rather than as a blank — the alternative is the screen
   * claiming a label has no unit when it has one.
   */
  barcodeUnitLabel(row: BarcodeRow): string {
    if (row.uomUid) return this.unitLabel(row.uomUid);
    return row.uomId ? `Unit #${row.uomId}` : '—';
  }

  /** 12 → "12", 0.5 → "0.5" — a number written the way a person would write it. */
  private trimNumber(value: number): string {
    return String(Number(value.toFixed(6)));
  }

  trackByLocalId(_: number, row: { localId: number }): number {
    return row.localId;
  }

  trackByIdx(idx: number): number {
    return idx;
  }
}

/** Index of the optional "Kitchen / bar printing" result row (after the seven fixed ones). */
const PRINTS_AT_SECTION = 7;

/** The server's department matching key: trimmed, inner spaces collapsed, any case. */
export function departmentKey(value: string | null | undefined): string {
  return (value ?? '').trim().replace(/\s+/g, ' ').toLowerCase();
}
