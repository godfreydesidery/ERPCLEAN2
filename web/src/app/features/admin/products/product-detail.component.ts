import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged, Subject, switchMap } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { SessionStore } from '../../../core/auth/session.store';
import { Branch } from '../models/branch.model';
import { Company } from '../models/company.model';
import {
  AddBarcodeRequest,
  AddComponentRequest,
  AssignProductBranchRequest,
  SetBranchMenuRequest,
  CreateBulkPackRequest,
  Money,
  PriceListDto,
  ProductBarcodeDto,
  ProductBranchDto,
  ProductBulkPackDto,
  ProductComponentDto,
  ProductModel,
  ProductPriceDto,
  ProductType,
  SetProductPriceRequest,
  SetProductWeighingRequest,
  UnitOfMeasureDto,
  RestrictedKind,
  UpdateProductRequest,
  VatStatus,
} from '../models/product.model';
import { BranchService } from '../branch/branch.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { ProductService } from './product.service';
import { CurrencySelectComponent } from '../../../shared/currency-select/currency-select.component';

import { RecipeCardComponent } from './recipe-card.component';
import { MedicineCardComponent } from '../pharmacy/medicine-card.component';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { formatMoney } from '../../../shared/money.util';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';
import { CostHintComponent } from './cost-hint.component';
type LoadState = 'loading' | 'idle' | 'error';

const YIELD_ERROR = 'The usable part must be above 0 and at most 100 percent.';

/**
 * Product detail + edit screen. Route: /admin/products/uid/:uid.
 * Edit form: name, description, type, sellable/stockable, baseUnit, cost.
 * BR-PROD-01: SERVICE cannot be stockable — stockable disabled when type=SERVICE.
 * Sub-sections: barcodes, bulk packs, prices, components/recipe, branch associations.
 */
@Component({
  selector: 'app-product-detail',
  imports: [CostHintComponent, RequiredFieldsDirective, AppDatePipe, EnumLabelPipe, FormsModule, RouterLink, CurrencySelectComponent, RecipeCardComponent, MedicineCardComponent],
  templateUrl: './product-detail.component.html',
  styleUrl: './product-detail.component.scss',
})
export class ProductDetailComponent {
  protected readonly fmtMoney = formatMoney;

  private readonly productService = inject(ProductService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly branchService = inject(BranchService);
  private readonly alerts = inject(AlertService);
  private readonly confirmDialog = inject(ConfirmService);
  protected readonly session = inject(SessionStore);

  /** Route input bound via withComponentInputBinding. */
  readonly uid = input.required<string>();

  // ── Product header ────────────────────────────────────────────────────────
  readonly product = signal<ProductModel | null>(null);
  readonly productState = signal<LoadState>('loading');

  // ── Edit form fields ───────────────────────────────────────────────────────
  readonly fName = signal('');
  readonly fDescription = signal('');
  readonly fType = signal<ProductType>('GOODS');
  readonly fSellable = signal(true);
  readonly fStockable = signal(true);
  readonly fBaseUnitUid = signal('');
  readonly fCostAmount = signal('');
  readonly fCostCurrency = signal('TZS');
  readonly fVatStatus = signal<VatStatus>('STANDARD');
  /** PRD-33: age restriction the till enforces (18+/21+). */
  readonly fRestrictedKind = signal<RestrictedKind>('NONE');

  readonly saving = signal(false);
  readonly saveError = signal<string | null>(null);
  readonly archiving = signal(false);

  // BR-PROD-01: SERVICE cannot be stockable.
  readonly stockableDisabled = computed(() => this.fType() === 'SERVICE');
  readonly canManage = computed(() => this.session.hasPermission('PRODUCT.MANAGE'));
  readonly canAssign = computed(() => this.session.hasPermission('PRODUCT.BRANCH.ASSIGN'));

  // ── Weighed goods (ADR-0044 D-1b) ───────────────────────────────────────────
  readonly fWeighed = signal(false);
  readonly fTareWeight = signal('');
  readonly fScaleStep = signal('');
  readonly fMaxSaleWeight = signal('');
  readonly savingWeighing = signal(false);
  readonly weighingError = signal<string | null>(null);
  /**
   * Client-side pre-gate: the server requires a WEIGHT base unit to mark a product weighed
   * (surfaced inline as a backstop if the user still manages to submit an invalid combination),
   * but disabling the toggle up-front is friendlier than a round-trip rejection.
   */
  readonly selectedBaseUnit = computed(() =>
    this.companyUnits().find((u) => u.uid === this.fBaseUnitUid()),
  );
  readonly baseUnitIsWeight = computed(() => this.selectedBaseUnit()?.dimensionType === 'WEIGHT');

  // ── Barcodes ──────────────────────────────────────────────────────────────
  readonly barcodes = signal<ProductBarcodeDto[]>([]);
  readonly barcodesState = signal<LoadState>('loading');
  readonly newBarcode = signal('');
  readonly newBarcodePrimary = signal(false);
  /** PRD-06: unit the new barcode rings ('' = base unit / product generally, or a pack unit uid). */
  readonly newBarcodeUnitUid = signal('');
  readonly addingBarcode = signal(false);
  readonly barcodeFormError = signal<string | null>(null);
  readonly rowBusyBarcodeId = signal<string | null>(null);

  // ── Bulk packs ────────────────────────────────────────────────────────────
  readonly bulkPacks = signal<ProductBulkPackDto[]>([]);
  readonly bulkPacksState = signal<LoadState>('loading');
  readonly newBulkPackUnitUid = signal('');
  readonly newBulkPackFactor = signal('');
  readonly addingBulkPack = signal(false);
  readonly bulkPackFormError = signal<string | null>(null);
  readonly rowBusyBulkPackId = signal<string | null>(null);

  // ── Inline pack-size correction ────────────────────────────────────────────
  // A mistyped factor (CARTON = 4 when it holds 48) mis-values every receipt and mis-deducts every
  // sale of that pack, and the only remedy on this screen was Remove + re-add — which drops the
  // pack's prices with it. Editing in place keeps the row's uid and everything hanging off it.
  /** uid of the pack row currently open for editing; null when no row is. */
  readonly editingBulkPackUid = signal<string | null>(null);
  readonly editBulkPackFactor = signal('');
  /** Unit label of the row being edited — kept so the read-back reads "1 Carton = 48 Pieces". */
  readonly editingBulkPackUnitLabel = signal('pack');
  readonly savingBulkPackEdit = signal(false);
  readonly bulkPackEditError = signal<string | null>(null);
  /** SOFT advisories returned by the last save — the pack was stored regardless. */
  readonly bulkPackEditWarnings = signal<string[]>([]);

  // ── Pack-factor guardrails (K4) ────────────────────────────────────────────
  // The factor is the single number that decides how a purchase in cartons is valued and how a sale
  // in cartons is taken out of stock. Entered upside-down (1/12 instead of 12) it silently mis-values
  // every receipt of that product, so this screen states the direction in words, shows the result
  // back, and questions anything below 1 — without ever blocking, because a 0.5 kg pack of a
  // kg-based product is perfectly legitimate.

  /** The product's base unit as a human label — the unit the factor must be expressed IN. */
  readonly baseUnitLabel = computed(() => {
    const unit = this.selectedBaseUnit();
    if (unit) return unit.name || unit.code;
    return this.product()?.baseUnitName || this.product()?.baseUnitCode || 'base unit';
  });

  /** The pack unit currently chosen in the add-pack form. */
  readonly newBulkPackUnit = computed(() =>
    this.companyUnits().find((u) => u.uid === this.newBulkPackUnitUid()),
  );
  readonly newBulkPackUnitLabel = computed(() => {
    const unit = this.newBulkPackUnit();
    return unit ? unit.name || unit.code : 'pack';
  });

  /** The typed factor as a number, or null when it is blank or not a number at all. */
  readonly newBulkPackFactorValue = computed<number | null>(() => {
    const raw = String(this.newBulkPackFactor() ?? '').trim();
    if (!raw) return null;
    const parsed = Number(raw);
    return Number.isFinite(parsed) ? parsed : null;
  });

  /** Something was typed but it is not a usable positive number. */
  readonly bulkPackFactorInvalid = computed(() => {
    const raw = String(this.newBulkPackFactor() ?? '').trim();
    if (!raw) return false;
    const value = this.newBulkPackFactorValue();
    return value === null || value <= 0;
  });

  /** SOFT warning only: a pack smaller than the base unit is unusual but legal (e.g. a 0.5 kg bag). */
  readonly bulkPackFactorBelowOne = computed(() => {
    const value = this.newBulkPackFactorValue();
    return value !== null && value > 0 && value < 1;
  });

  /** "1 Carton = 12 Pieces" — the entered factor read back in words so a reversed entry is obvious. */
  readonly bulkPackSizeInWords = computed(() => {
    const value = this.newBulkPackFactorValue();
    if (value === null || value <= 0) return '';
    return `1 ${this.newBulkPackUnitLabel()} = ${this.trimNumber(value)} ${this.baseUnitLabel()}`;
  });

  /** The same read-back for the row being corrected — a fix typed backwards is as bad as the typo. */
  readonly editBulkPackSizeInWords = computed(() => {
    const raw = String(this.editBulkPackFactor() ?? '').trim();
    if (!raw) return '';
    const value = Number(raw);
    if (!Number.isFinite(value) || value <= 0) return '';
    return `1 ${this.editingBulkPackUnitLabel()} = ${this.trimNumber(value)} ${this.baseUnitLabel()}`;
  });

  // ── Base-unit change guard (K4) ────────────────────────────────────────────
  /** The base unit the product was loaded with — the yardstick every stored quantity/cost is in. */
  private readonly loadedBaseUnitUid = signal('');
  readonly loadedBaseUnitLabel = computed(() => {
    const unit = this.companyUnits().find((u) => u.uid === this.loadedBaseUnitUid());
    if (unit) return unit.name || unit.code;
    return this.product()?.baseUnitName || this.product()?.baseUnitCode || 'the previous unit';
  });
  /** True once the user has moved the base-unit picker off the product's saved base unit. */
  readonly baseUnitChanged = computed(
    () => !!this.loadedBaseUnitUid() && this.fBaseUnitUid() !== this.loadedBaseUnitUid(),
  );

  // ── Prices ────────────────────────────────────────────────────────────────
  readonly prices = signal<ProductPriceDto[]>([]);
  readonly pricesState = signal<LoadState>('loading');
  readonly priceLists = signal<PriceListDto[]>([]);
  readonly priceListsState = signal<LoadState>('loading');
  readonly newPriceListUid = signal('');
  readonly newPriceAmount = signal('');
  readonly newPriceCurrency = signal('TZS');
  /** '' = base-unit price; else the uid of a configured pack unit (ADR-0048). */
  readonly newPriceUnitUid = signal('');
  readonly settingPrice = signal(false);
  readonly priceFormError = signal<string | null>(null);
  readonly rowBusyPriceId = signal<string | null>(null);

  // ── Company units (base-unit + bulk-pack selects) ─────────────────────────
  readonly companyUnits = signal<UnitOfMeasureDto[]>([]);
  readonly unitsState = signal<'idle' | 'loading' | 'error'>('idle');

  // ── Components / Recipe ───────────────────────────────────────────────────
  readonly components = signal<ProductComponentDto[]>([]);
  readonly componentsState = signal<LoadState>('loading');
  /** Free-text search query for the component picker. */
  readonly componentSearchQ = signal('');
  /** Results from the debounced component search. */
  readonly componentResults = signal<ProductModel[]>([]);
  /** The product selected from componentResults; holds uid + display label. */
  readonly selectedComponent = signal<{ uid: string; label: string } | null>(null);
  readonly newComponentQuantity = signal('');
  readonly addingComponent = signal(false);
  /** Percent left after cleaning and cooking; blank = 100, nothing lost. */
  readonly newComponentYield = signal('');
  readonly editingComponentUid = signal<string | null>(null);
  readonly editComponentQuantity = signal('');
  readonly editComponentYield = signal('');
  readonly savingComponent = signal(false);
  readonly componentEditError = signal<string | null>(null);
  readonly fMadeInBatches = signal(false);
  /** Only an item with a recipe can be made in batches, so the choice appears with the first one. */
  readonly offersBatches = computed(
    () => this.hasComponents() || !!this.product()?.madeInBatches,
  );
  readonly canSeeCost = computed(() => this.session.hasPermission('INVENTORY.VALUATION.VIEW'));
  readonly componentFormError = signal<string | null>(null);
  readonly rowBusyComponentId = signal<string | null>(null);

  private readonly componentSearch$ = new Subject<string>();

  // ── Branch associations ────────────────────────────────────────────────────
  readonly branches = signal<ProductBranchDto[]>([]);
  readonly branchesState = signal<LoadState>('loading');
  readonly rowBusyBranchId = signal<string | null>(null);
  /** Unsaved "Sold here" / "Price here" edits per branchId (ADR-0073). */
  readonly branchEdits = signal<Record<string, { sold: boolean; price: string }>>({});

  // ── Branch assign form ─────────────────────────────────────────────────────
  readonly companies = signal<Company[]>([]);
  readonly companiesState = signal<LoadState>('loading');
  readonly selectedCompanyUid = signal('');

  /** Uid of the company that owns this product — used to scope the currency picker. */
  readonly productCompanyUid = computed(() => {
    const p = this.product();
    if (!p) return '';
    const match = this.companies().find((c) => c.id === p.companyId);
    return match?.uid ?? '';
  });
  readonly companyBranches = signal<Branch[]>([]);
  readonly companyBranchesState = signal<'idle' | 'loading' | 'error'>('idle');
  readonly selectedBranchUid = signal('');
  readonly assigning = signal(false);
  readonly assignError = signal<string | null>(null);

  private readonly branchById = signal<Map<string, Branch>>(new Map());

  readonly hasBranches = computed(() => this.branches().length > 0);
  readonly hasBarcodes = computed(() => this.barcodes().length > 0);
  readonly hasBulkPacks = computed(() => this.bulkPacks().length > 0);
  readonly hasPrices = computed(() => this.prices().length > 0);
  readonly hasComponents = computed(() => this.components().length > 0);

  branchDisplay(branchId: string): string {
    const b = this.branchById().get(branchId);
    return b ? `${b.code} — ${b.name}` : branchId;
  }

  priceListLabel(pp: ProductPriceDto): string {
    // The price DTO carries the enriched price-list code/name directly; fall back
    // to the loaded price-lists or the uid if either is missing.
    if (pp.priceListCode || pp.priceListName) {
      return `${pp.priceListCode ?? ''} — ${pp.priceListName ?? ''}`.replace(/^ — | — $/g, '').trim();
    }
    const pl = this.priceLists().find((p) => p.uid === pp.priceListUid);
    return pl ? `${pl.code} — ${pl.name}` : pp.priceListUid;
  }

  /** ADR-0048: null unitUid = the base-unit price row. */
  priceUnitLabel(pp: ProductPriceDto): string {
    return pp.unitUid ? (pp.unitName ?? pp.unitCode ?? pp.unitUid) : 'Base';
  }

  /**
   * ADR-0056: the VAT-inclusive/exclusive nature is a property of the price LIST, not the
   * product-price row itself — looked up from the loaded price lists for this company.
   * Defaults to false (exclusive) if the owning list hasn't loaded yet.
   */
  priceIncludesVat(pp: ProductPriceDto): boolean {
    return this.priceLists().find((pl) => pl.uid === pp.priceListUid)?.priceIncludesVat ?? false;
  }

  constructor() {
    // Debounced component-product search (Fix 2).
    this.componentSearch$
      .pipe(
        debounceTime(300),
        distinctUntilChanged(),
        switchMap((q) => {
          const companyId = this.product()?.companyId;
          if (!companyId || !q.trim()) {
            this.componentResults.set([]);
            return [];
          }
          return this.productService.list(companyId, q.trim(), 0, 10);
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: ({ rows }) => {
          const currentUid = this.product()?.uid;
          // BR-PROD-05: exclude self; exclude ARCHIVED.
          this.componentResults.set(
            rows.filter((r) => r.uid !== currentUid && r.status !== 'ARCHIVED'),
          );
        },
        error: () => this.componentResults.set([]),
      });

    queueMicrotask(() => this.init());
  }

  private init(): void {
    this.loadProduct();
    this.loadBarcodes();
    this.loadBulkPacks();
    this.loadPrices();
    this.loadComponents();
    this.loadBranches();
    this.loadCompanies();
  }

  private loadProduct(): void {
    this.productState.set('loading');
    this.productService.getByUid(this.uid()).subscribe({
      next: (p) => {
        this.product.set(p);
        this.productState.set('idle');
        this.patchForm(p);
        // Load price lists and units for the product's company.
        this.loadPriceLists(p.companyId);
        this.loadUnits(p.companyId);
      },
      error: () => this.productState.set('error'),
    });
  }

  private loadUnits(companyId: string): void {
    this.unitsState.set('loading');
    this.productService.listUnits(companyId).subscribe({
      next: ({ rows }) => {
        this.companyUnits.set(rows.filter((u) => u.status === 'ACTIVE'));
        this.unitsState.set('idle');
        // Preselect the product's current base unit once units are loaded.
        const p = this.product();
        if (p && !this.fBaseUnitUid()) {
          this.fBaseUnitUid.set(p.baseUnitUid ?? '');
        }
      },
      error: () => this.unitsState.set('error'),
    });
  }

  private patchForm(p: ProductModel): void {
    this.fName.set(p.name ?? '');
    this.fDescription.set(p.description ?? '');
    this.fType.set(p.type);
    this.fSellable.set(p.sellable);
    this.fStockable.set(p.stockable);
    this.fMadeInBatches.set(p.madeInBatches ?? false);
    this.fBaseUnitUid.set(p.baseUnitUid ?? '');
    this.loadedBaseUnitUid.set(p.baseUnitUid ?? '');
    this.fCostAmount.set(p.cost?.amount ?? '');
    this.fCostCurrency.set(p.cost?.currency ?? 'TZS');
    this.fVatStatus.set(p.vatStatus ?? 'STANDARD');
    this.fRestrictedKind.set(p.restrictedKind ?? 'NONE');
    this.patchWeighingForm(p);
  }

  /**
   * tareWeight/scaleStep/maxSaleWeight are BigDecimal on the wire (JSON numbers), same as
   * reorderLevel/weight elsewhere on ProductDto — coerce with String() before handing to a
   * text-input signal so a later .trim() never runs on a number (wire-number-vs-string gotcha).
   */
  private patchWeighingForm(p: ProductModel): void {
    this.fWeighed.set(p.weighed ?? false);
    this.fTareWeight.set(p.tareWeight != null ? String(p.tareWeight) : '');
    this.fScaleStep.set(p.scaleStep != null ? String(p.scaleStep) : '');
    this.fMaxSaleWeight.set(p.maxSaleWeight != null ? String(p.maxSaleWeight) : '');
  }

  onTypeChange(type: ProductType): void {
    this.fType.set(type);
    // BR-PROD-01: SERVICE cannot be stockable.
    if (type === 'SERVICE') {
      this.fStockable.set(false);
    }
  }

  /** Moving off a weight base unit while "Sold by weight" is on must never leave an invalid combination. */
  onBaseUnitChange(unitUid: string): void {
    this.fBaseUnitUid.set(unitUid);
    if (this.fWeighed() && !this.baseUnitIsWeight()) {
      this.fWeighed.set(false);
    }
  }

  // ── Barcodes ──────────────────────────────────────────────────────────────

  loadBarcodes(): void {
    this.barcodesState.set('loading');
    this.productService.listBarcodes(this.uid()).subscribe({
      next: (rows) => {
        this.barcodes.set(rows);
        this.barcodesState.set('idle');
      },
      error: () => this.barcodesState.set('error'),
    });
  }

  addBarcode(): void {
    const barcode = this.newBarcode().trim();
    if (!barcode) {
      this.barcodeFormError.set('Barcode value is required.');
      return;
    }
    this.addingBarcode.set(true);
    this.barcodeFormError.set(null);
    const unitUid = this.newBarcodeUnitUid();
    const request: AddBarcodeRequest = {
      barcode,
      primary: this.newBarcodePrimary(),
      ...(unitUid ? { unitUid } : {}),
    };
    this.productService.addBarcode(this.uid(), request).subscribe({
      next: () => {
        this.newBarcode.set('');
        this.newBarcodePrimary.set(false);
        this.newBarcodeUnitUid.set('');
        this.addingBarcode.set(false);
        this.alerts.success('Barcode added');
        this.loadBarcodes();
      },
      error: (err) => {
        this.barcodeFormError.set(this.messageFrom(err, 'Could not add barcode.'));
        this.addingBarcode.set(false);
      },
    });
  }

  /** PRD-05: the loaded product's planning fields, as an update request expects them. */
  private loadedPlanningFields(): Partial<UpdateProductRequest> {
    const p = this.product();
    if (!p) return {};
    const str = (v: unknown): string | undefined => (v != null && v !== '' ? String(v) : undefined);
    return {
      reorderLevel: str(p.reorderLevel),
      reorderQty: str(p.reorderQty),
      safetyStock: str(p.safetyStock),
      minStock: str(p.minStock),
      maxStock: str(p.maxStock),
      leadTimeDays: p.leadTimeDays ?? undefined,
      purchasable: p.purchasable,
      preferredSupplierId: str(p.preferredSupplierId),
    };
  }

  /**
   * PRD-06: label for the unit a barcode rings. `uomId` is the numeric unit id; it is matched
   * against the configured packs and the company units. Null = the product generally (base unit).
   */
  barcodeUnitLabel(bc: ProductBarcodeDto): string {
    if (!bc.uomId) return 'Base unit';
    const unit = this.companyUnits().find((u) => u.id === bc.uomId);
    if (unit) return unit.name;
    return 'Pack unit';
  }

  async removeBarcode(bc: ProductBarcodeDto): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: `Remove barcode ${bc.barcode}?`,
      message: 'Scanning this barcode will no longer find the product.',
      confirmLabel: 'Remove barcode',
      tone: 'danger',
    });
    if (!ok) return;
    if (this.rowBusyBarcodeId() !== null) return;
    this.rowBusyBarcodeId.set(bc.uid);
    this.productService.removeBarcode(this.uid(), bc.uid).subscribe({
      next: () => {
        this.rowBusyBarcodeId.set(null);
        this.alerts.success('Barcode removed');
        this.loadBarcodes();
      },
      error: () => this.rowBusyBarcodeId.set(null),
    });
  }

  // ── Bulk packs ────────────────────────────────────────────────────────────

  loadBulkPacks(): void {
    this.bulkPacksState.set('loading');
    this.productService.listBulkPacks(this.uid()).subscribe({
      next: (rows) => {
        this.bulkPacks.set(rows);
        this.bulkPacksState.set('idle');
      },
      error: () => this.bulkPacksState.set('error'),
    });
  }

  addBulkPack(): void {
    const unitUid = this.newBulkPackUnitUid();
    // ngModel on a type="number" input hands back a JS number (or null) — coerce before trimming.
    const factor = String(this.newBulkPackFactor() ?? '').trim();
    if (!unitUid) {
      this.bulkPackFormError.set('Choose the pack unit first.');
      return;
    }
    if (!factor) {
      this.bulkPackFormError.set(
        `Enter how many ${this.baseUnitLabel()} make one ${this.newBulkPackUnitLabel()}.`,
      );
      return;
    }
    const factorValue = Number(factor);
    if (!Number.isFinite(factorValue) || factorValue <= 0) {
      this.bulkPackFormError.set('The pack size must be a number greater than zero.');
      return;
    }
    this.addingBulkPack.set(true);
    this.bulkPackFormError.set(null);
    const request: CreateBulkPackRequest = { unitUid, factorToBase: factor };
    this.productService.addBulkPack(this.uid(), request).subscribe({
      next: () => {
        this.newBulkPackUnitUid.set('');
        this.newBulkPackFactor.set('');
        this.addingBulkPack.set(false);
        this.alerts.success('Bulk pack added');
        this.loadBulkPacks();
      },
      error: (err) => {
        this.bulkPackFormError.set(this.messageFrom(err, 'Could not add bulk pack.'));
        this.addingBulkPack.set(false);
      },
    });
  }

  /** Opens one row for correction, seeded with what is stored. Only one row edits at a time. */
  startEditBulkPack(bp: ProductBulkPackDto): void {
    this.editingBulkPackUid.set(bp.uid);
    // factorToBase is BigDecimal on the wire (a JSON number) — coerce before it reaches a text signal.
    this.editBulkPackFactor.set(bp.factorToBase != null ? String(bp.factorToBase) : '');
    this.editingBulkPackUnitLabel.set(bp.unitName || bp.unitCode || 'pack');
    this.bulkPackEditError.set(null);
    this.bulkPackEditWarnings.set([]);
  }

  cancelEditBulkPack(): void {
    this.editingBulkPackUid.set(null);
    this.editBulkPackFactor.set('');
    this.bulkPackEditError.set(null);
  }

  /**
   * Saves the corrected pack size, then re-reads the list — the same read-back-from-the-server
   * pattern every other mutation on this screen uses, so what is shown is what is stored.
   */
  saveBulkPackFactor(bp: ProductBulkPackDto): void {
    if (this.savingBulkPackEdit()) return;
    // ngModel on a type="number" input hands back a JS number (or null) — coerce before trimming.
    const factor = String(this.editBulkPackFactor() ?? '').trim();
    if (!factor) {
      this.bulkPackEditError.set(
        `Enter how many ${this.baseUnitLabel()} make one ${this.editingBulkPackUnitLabel()}.`,
      );
      return;
    }
    const factorValue = Number(factor);
    if (!Number.isFinite(factorValue) || factorValue <= 0) {
      this.bulkPackEditError.set('The pack size must be a number greater than zero.');
      return;
    }
    this.savingBulkPackEdit.set(true);
    this.bulkPackEditError.set(null);
    this.bulkPackEditWarnings.set([]);
    this.productService.updateBulkPack(this.uid(), bp.uid, factor).subscribe({
      next: (saved) => {
        this.savingBulkPackEdit.set(false);
        this.editingBulkPackUid.set(null);
        this.editBulkPackFactor.set('');
        // Advisory, not failure: the pack saved — surface anything the server flagged about it.
        this.bulkPackEditWarnings.set(saved?.warnings ?? []);
        this.alerts.success('Pack size updated');
        this.loadBulkPacks();
      },
      error: (err) => {
        this.bulkPackEditError.set(this.messageFrom(err, 'Could not update the pack size.'));
        this.savingBulkPackEdit.set(false);
      },
    });
  }

  async removeBulkPack(bp: ProductBulkPackDto): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: 'Remove this bulk pack?',
      message: 'The pack definition is deleted, so stock can no longer be broken from this pack.',
      confirmLabel: 'Remove bulk pack',
      tone: 'danger',
    });
    if (!ok) return;
    if (this.rowBusyBulkPackId() !== null) return;
    this.rowBusyBulkPackId.set(bp.uid);
    this.productService.removeBulkPack(this.uid(), bp.uid).subscribe({
      next: () => {
        this.rowBusyBulkPackId.set(null);
        this.alerts.success('Bulk pack removed');
        this.loadBulkPacks();
      },
      error: () => this.rowBusyBulkPackId.set(null),
    });
  }

  // ── Prices ────────────────────────────────────────────────────────────────

  loadPrices(): void {
    this.pricesState.set('loading');
    this.productService.listPrices(this.uid()).subscribe({
      next: (rows) => {
        this.prices.set(rows);
        this.pricesState.set('idle');
      },
      error: () => this.pricesState.set('error'),
    });
  }

  private loadPriceLists(companyId: string): void {
    this.priceListsState.set('loading');
    this.productService.listPriceLists(companyId).subscribe({
      next: (rows) => {
        this.priceLists.set(rows);
        this.priceListsState.set('idle');
      },
      error: () => this.priceListsState.set('error'),
    });
  }

  setPrice(): void {
    const priceListUid = this.newPriceListUid();
    const amount = this.newPriceAmount().trim();
    if (!priceListUid || !amount) {
      this.priceFormError.set('Price list and amount are required.');
      return;
    }
    this.settingPrice.set(true);
    this.priceFormError.set(null);
    const unitUid = this.newPriceUnitUid();
    const request: SetProductPriceRequest = {
      priceListUid,
      price: { amount, currency: this.newPriceCurrency().trim() || 'TZS' },
      // ADR-0048: '' (base unit selected) omits unitUid ⇒ base-unit price row.
      ...(unitUid ? { unitUid } : {}),
    };
    this.productService.setPrice(this.uid(), request).subscribe({
      next: () => {
        this.newPriceListUid.set('');
        this.newPriceAmount.set('');
        this.newPriceCurrency.set('TZS');
        this.newPriceUnitUid.set('');
        this.settingPrice.set(false);
        this.alerts.success('Price set');
        this.loadPrices();
      },
      error: (err) => {
        this.priceFormError.set(this.messageFrom(err, 'Could not set price.'));
        this.settingPrice.set(false);
      },
    });
  }

  async removePrice(pp: ProductPriceDto): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: 'Remove this price?',
      message: 'The product will have no price on this price list for this unit until you add one again.',
      confirmLabel: 'Remove price',
      tone: 'danger',
    });
    if (!ok) return;
    if (this.rowBusyPriceId() !== null) return;
    this.rowBusyPriceId.set(pp.id);
    this.productService.removePrice(this.uid(), pp.priceListUid, pp.unitUid ?? undefined).subscribe({
      next: () => {
        this.rowBusyPriceId.set(null);
        this.alerts.success('Price removed');
        this.loadPrices();
      },
      error: () => this.rowBusyPriceId.set(null),
    });
  }

  // ── Components / Recipe ───────────────────────────────────────────────────

  loadComponents(): void {
    this.componentsState.set('loading');
    this.productService.listComponents(this.uid()).subscribe({
      next: (rows) => {
        this.components.set(rows);
        this.componentsState.set('idle');
      },
      error: () => this.componentsState.set('error'),
    });
  }

  onComponentSearchChange(q: string): void {
    this.componentSearchQ.set(q);
    // Clear the selection when the user edits the search box.
    this.selectedComponent.set(null);
    this.componentSearch$.next(q);
  }

  selectComponent(product: ProductModel): void {
    this.selectedComponent.set({ uid: product.uid, label: `${product.code} — ${product.name}` });
    this.componentResults.set([]);
    this.componentSearchQ.set(`${product.code} — ${product.name}`);
  }

  addComponent(): void {
    const selected = this.selectedComponent();
    const quantity = this.newComponentQuantity().trim();
    if (!selected || !quantity) {
      this.componentFormError.set('Select a component product and enter a quantity.');
      return;
    }
    const yieldPercent = this.yieldFrom(this.newComponentYield());
    if (yieldPercent === null) {
      this.componentFormError.set(YIELD_ERROR);
      return;
    }
    this.addingComponent.set(true);
    this.componentFormError.set(null);
    const request: AddComponentRequest = {
      componentProductUid: selected.uid,
      quantity,
      ...(yieldPercent === undefined ? {} : { yieldPercent }),
    };
    this.productService.addComponent(this.uid(), request).subscribe({
      next: () => {
        this.selectedComponent.set(null);
        this.componentSearchQ.set('');
        this.componentResults.set([]);
        this.newComponentQuantity.set('');
        this.newComponentYield.set('');
        this.addingComponent.set(false);
        this.alerts.success('Component added');
        this.loadComponents();
      },
      error: (err) => {
        this.componentFormError.set(this.messageFrom(err, 'Could not add component.'));
        this.addingComponent.set(false);
      },
    });
  }

  /** The percent typed; undefined when left blank, null when it is not above 0 and up to 100. */
  private yieldFrom(typed: string): number | null | undefined {
    const text = typed.trim();
    if (!text) return undefined;
    const n = Number(text);
    return n > 0 && n <= 100 ? n : null;
  }

  startComponentEdit(comp: ProductComponentDto): void {
    this.editingComponentUid.set(comp.componentProductUid);
    this.editComponentQuantity.set(String(comp.quantity));
    this.editComponentYield.set(String(comp.yieldPercent ?? 100));
    this.componentEditError.set(null);
  }

  saveComponentEdit(): void {
    const componentUid = this.editingComponentUid();
    if (!componentUid || this.savingComponent()) return;
    const quantity = this.editComponentQuantity().trim();
    if (!(Number(quantity) > 0)) {
      this.componentEditError.set('Enter a quantity above zero.');
      return;
    }
    const yieldPercent = this.yieldFrom(this.editComponentYield());
    if (yieldPercent === null) {
      this.componentEditError.set(YIELD_ERROR);
      return;
    }
    this.savingComponent.set(true);
    this.componentEditError.set(null);
    this.productService
      .updateComponent(this.uid(), componentUid, { quantity, yieldPercent: yieldPercent ?? 100 })
      .subscribe({
        next: () => {
          this.savingComponent.set(false);
          this.editingComponentUid.set(null);
          this.alerts.success('Component updated');
          this.loadComponents();
        },
        error: (err) => {
          this.componentEditError.set(this.messageFrom(err, 'Could not update the component.'));
          this.savingComponent.set(false);
        },
      });
  }

  async removeComponent(comp: ProductComponentDto): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: 'Remove this component?',
      message: "It is taken out of this product's recipe / bill of materials.",
      confirmLabel: 'Remove component',
      tone: 'danger',
    });
    if (!ok) return;
    if (this.rowBusyComponentId() !== null) return;
    this.rowBusyComponentId.set(comp.id);
    this.productService.removeComponent(this.uid(), comp.componentProductUid).subscribe({
      next: () => {
        this.rowBusyComponentId.set(null);
        this.alerts.success('Component removed');
        this.loadComponents();
      },
      error: () => this.rowBusyComponentId.set(null),
    });
  }

  // ── Branch associations ────────────────────────────────────────────────────

  loadBranches(): void {
    this.branchesState.set('loading');
    this.productService.listBranches(this.uid()).subscribe({
      next: (rows) => {
        this.branches.set(rows);
        this.branchEdits.set({});
        this.branchesState.set('idle');
      },
      error: () => this.branchesState.set('error'),
    });
  }

  private loadCompanies(): void {
    this.companiesState.set('loading');
    this.organisationService.current().subscribe({
      next: (org) => {
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.companiesState.set('idle');
            list.forEach((co) => this.loadCompanyBranchesForDisplay(co.uid));
          },
          error: () => this.companiesState.set('error'),
        });
      },
      error: () => this.companiesState.set('error'),
    });
  }

  private loadCompanyBranchesForDisplay(companyUid: string): void {
    this.branchService.list(companyUid).subscribe({
      next: (rows) => {
        this.branchById.update((map) => {
          const next = new Map(map);
          rows.forEach((b) => next.set(b.id, b));
          return next;
        });
      },
      error: () => undefined,
    });
  }

  onCompanyChange(companyUid: string): void {
    this.selectedCompanyUid.set(companyUid);
    this.selectedBranchUid.set('');
    this.companyBranches.set([]);
    if (!companyUid) {
      this.companyBranchesState.set('idle');
      return;
    }
    this.companyBranchesState.set('loading');
    this.branchService.list(companyUid).subscribe({
      next: (rows) => {
        this.companyBranches.set(rows);
        this.companyBranchesState.set('idle');
        this.branchById.update((map) => {
          const next = new Map(map);
          rows.forEach((b) => next.set(b.id, b));
          return next;
        });
      },
      error: () => this.companyBranchesState.set('error'),
    });
  }

  assign(): void {
    const branchUid = this.selectedBranchUid();
    if (!branchUid) {
      this.assignError.set('Select a branch to assign.');
      return;
    }
    this.assigning.set(true);
    this.assignError.set(null);
    const request: AssignProductBranchRequest = { branchUid };
    this.productService.assignBranch(this.uid(), request).subscribe({
      next: () => {
        this.selectedBranchUid.set('');
        this.assigning.set(false);
        this.alerts.success('Branch assigned');
        this.loadBranches();
      },
      error: (err) => {
        this.assignError.set(this.messageFrom(err, 'Could not assign branch.'));
        this.assigning.set(false);
      },
    });
  }

  branchSold(pb: ProductBranchDto): boolean {
    return this.branchEdits()[pb.branchId]?.sold ?? pb.active !== false;
  }

  branchPriceText(pb: ProductBranchDto): string {
    const e = this.branchEdits()[pb.branchId];
    if (e) return e.price;
    return pb.branchPrice != null ? String(pb.branchPrice) : '';
  }

  branchDirty(pb: ProductBranchDto): boolean {
    return this.branchEdits()[pb.branchId] !== undefined;
  }

  editBranch(pb: ProductBranchDto, patch: { sold?: boolean; price?: string }): void {
    const cur = { sold: this.branchSold(pb), price: this.branchPriceText(pb) };
    this.branchEdits.update((m) => ({ ...m, [pb.branchId]: { ...cur, ...patch } }));
  }

  /** Saves Sold here / Price here for one branch through PUT /branch-menu. */
  saveBranchMenu(pb: ProductBranchDto): void {
    if (this.rowBusyBranchId() !== null) return;
    const branch = this.branchById().get(pb.branchId);
    const edit = this.branchEdits()[pb.branchId];
    if (!branch || !edit) return;
    const price = edit.price.trim();
    const req: SetBranchMenuRequest = { branchUid: branch.uid, soldHere: edit.sold };
    if (price) req.price = price;
    else if (pb.branchPrice != null) req.clearPrice = true;
    this.rowBusyBranchId.set(pb.branchId);
    this.productService.setBranchMenu(this.uid(), req).subscribe({
      next: (rows) => {
        this.rowBusyBranchId.set(null);
        this.branches.set(rows);
        this.branchEdits.set({});
        this.alerts.success('Branch menu saved', branch.name);
      },
      error: (err) => {
        this.rowBusyBranchId.set(null);
        this.assignError.set(this.messageFrom(err, 'Could not save the branch menu.'));
      },
    });
  }

  async removeBranch(pb: ProductBranchDto): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: `Remove branch ${this.branchById().get(pb.branchId)?.name ?? 'this branch'}?`,
      message: "This product's branch assignment is removed. You can add it back later.",
      confirmLabel: 'Remove branch',
      tone: 'danger',
    });
    if (!ok) return;
    if (this.rowBusyBranchId() !== null) return;
    const branch = this.branchById().get(pb.branchId);
    if (!branch) {
      this.alerts.success('Branch not found in loaded list — refresh and try again.');
      return;
    }
    this.rowBusyBranchId.set(pb.branchId);
    this.productService.removeBranch(this.uid(), branch.uid).subscribe({
      next: () => {
        this.rowBusyBranchId.set(null);
        this.alerts.success('Branch removed', branch.name);
        this.loadBranches();
      },
      error: () => this.rowBusyBranchId.set(null),
    });
  }

  // ── Edit + Archive ─────────────────────────────────────────────────────────

  save(): void {
    const name = this.fName().trim();
    if (!name) {
      this.saveError.set('Name is required.');
      return;
    }
    const baseUnitUid = this.fBaseUnitUid();
    if (!baseUnitUid) {
      this.saveError.set('Base unit is required.');
      return;
    }
    this.saving.set(true);
    this.saveError.set(null);

    const cost: Money | undefined =
      this.fCostAmount().trim()
        ? { amount: this.fCostAmount().trim(), currency: this.fCostCurrency().trim() || 'TZS' }
        : undefined;

    const request: UpdateProductRequest = {
      name,
      description: this.fDescription().trim() || undefined,
      type: this.fType(),
      sellable: this.fSellable(),
      // BR-PROD-01: SERVICE is never stockable regardless of checkbox.
      stockable: this.fType() === 'SERVICE' ? false : this.fStockable(),
      baseUnitUid,
      cost,
      vatStatus: this.fVatStatus(),
      restrictedKind: this.fRestrictedKind(),
      ...(this.offersBatches()
        ? { madeInBatches: this.fMadeInBatches() && this.fStockable() && this.fType() !== 'SERVICE' }
        : {}),
      // PRD-05: this screen does not edit planning fields, so pass the loaded values through
      // (the server also treats an omitted one as unchanged — belt and braces).
      ...this.loadedPlanningFields(),
    };

    this.productService.update(this.uid(), request).subscribe({
      next: (updated) => {
        this.product.set(updated);
        // The saved base unit is the new yardstick — the "you changed it" notice has done its job.
        this.loadedBaseUnitUid.set(updated.baseUnitUid ?? baseUnitUid);
        this.saving.set(false);
        this.alerts.success('Product saved', updated.name);
      },
      error: (err) => {
        this.saveError.set(this.messageFrom(err, 'Could not save the product.'));
        this.saving.set(false);
      },
    });
  }

  // ── Weighed goods (ADR-0044 D-1b) ───────────────────────────────────────────

  /** Backstop against the (disabled) toggle being flipped on for a non-weight base unit. */
  onWeighedToggle(on: boolean): void {
    this.fWeighed.set(on && this.baseUnitIsWeight());
  }

  /**
   * POSTs the weighing profile as a separate action from the main product save (mirrors
   * setPrice/addBarcode/addBulkPack). Sends null for tare/scaleStep/maxSaleWeight when the
   * toggle is off — the server also clears them itself, this just keeps the form consistent
   * with what will come back on the next load.
   */
  saveWeighing(): void {
    if (this.savingWeighing()) return;
    this.savingWeighing.set(true);
    this.weighingError.set(null);

    const weighed = this.fWeighed();
    const request: SetProductWeighingRequest = {
      weighed,
      tareWeight: weighed ? this.fTareWeight().trim() || null : null,
      scaleStep: weighed ? this.fScaleStep().trim() || null : null,
      maxSaleWeight: weighed ? this.fMaxSaleWeight().trim() || null : null,
    };

    this.productService.setWeighing(this.uid(), request).subscribe({
      next: (updated) => {
        this.product.set(updated);
        this.patchWeighingForm(updated);
        this.savingWeighing.set(false);
        this.alerts.success('Weighing profile saved');
      },
      error: (err) => {
        this.weighingError.set(this.messageFrom(err, 'Could not save the weighing profile.'));
        this.savingWeighing.set(false);
      },
    });
  }

  async archive(): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: 'Archive this product?',
      message: 'It will no longer appear in sales, purchases or the POS. You can restore it later.',
      confirmLabel: 'Archive',
      tone: 'danger',
    });
    if (!ok) return;
    if (this.archiving()) return;
    this.archiving.set(true);
    this.productService.archive(this.uid()).subscribe({
      next: (updated) => {
        this.archiving.set(false);
        this.product.set(updated);
        this.alerts.success('Product archived');
      },
      error: (err) => {
        this.archiving.set(false);
        this.saveError.set(this.messageFrom(err, 'Could not archive the product.'));
      },
    });
  }

  restore(): void {
    if (this.archiving()) return;
    this.archiving.set(true);
    this.productService.restore(this.uid()).subscribe({
      next: (updated) => {
        this.archiving.set(false);
        this.product.set(updated);
        this.alerts.success('Product restored');
      },
      error: (err) => {
        this.archiving.set(false);
        this.saveError.set(this.messageFrom(err, 'Could not restore the product.'));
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

  /** 12 → "12", 0.5 → "0.5" — a number written the way a person would write it. */
  private trimNumber(value: number): string {
    return String(Number(value.toFixed(6)));
  }
}
