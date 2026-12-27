/**
 * Product feature models — mirrors backend DTOs exactly.
 * All Long id fields are typed `string` (wire contract: Jackson stringifies Longs).
 * Money follows ADR-0005 D-7: { amount: string; currency: string }.
 */

// ── Enums ──────────────────────────────────────────────────────────────────────

import type { ProductMedicineInfo } from '../pharmacy/pharmacy.model';

export type ProductType = 'GOODS' | 'SERVICE';
export type ProductStatus = 'ACTIVE' | 'INACTIVE' | 'ARCHIVED';
export type UomStatus = 'ACTIVE' | 'INACTIVE' | 'ARCHIVED';
/** VAT classification for a product. Mirrors VatStatus on the backend. */
export type VatStatus = 'STANDARD' | 'ZERO_RATED' | 'EXEMPT';
/** Age restriction the till enforces (ADR-0044 D-3a). Mirrors RestrictedKind on the backend. */
export type RestrictedKind = 'NONE' | 'AGE_18' | 'AGE_21';
/** Planning fields an update may clear explicitly (PRD-05: null/absent means "unchanged"). */
export type ClearableProductField =
  | 'reorderLevel'
  | 'reorderQty'
  | 'safetyStock'
  | 'minStock'
  | 'maxStock'
  | 'leadTimeDays'
  | 'preferredSupplierId'
  | 'warrantyMonths'
  | 'nearExpiryDays';
/**
 * Physical dimension family of a unit (P2 D5, ADR-0041 D5). Groups units for conversion
 * semantics — e.g. weighed goods (ADR-0044 D-1b) require the product's base unit to be WEIGHT.
 * Defaults to COUNT server-side.
 */
export type DimensionType = 'COUNT' | 'WEIGHT' | 'VOLUME' | 'LENGTH' | 'TIME';

// ── UnitOfMeasureDto ──────────────────────────────────────────────────────────

export interface UnitOfMeasureDto {
  id: string;
  uid: string;
  companyId: string;
  code: string;
  name: string;
  status: UomStatus;
  /** Groups this unit for conversion semantics — e.g. gates whether a product using it may be sold by weight. */
  dimensionType?: DimensionType;
  /** Decimal places used to round quantities transacted in this unit. */
  decimalPlaces?: number;
  /** Whether fractional quantities are allowed in this unit. */
  fractional?: boolean;
  version: string | null;
  createdAt: string | null;
  createdBy: string | null;
  updatedAt: string | null;
  updatedBy: string | null;
}

export interface CreateUnitOfMeasureRequest {
  companyUid: string;
  code: string;
  name: string;
}

export interface UpdateUnitOfMeasureRequest {
  name: string;
}

// ── Money (ADR-0005 D-7) ──────────────────────────────────────────────────────

export interface Money {
  amount: string;
  currency: string;
}

// ── ProductDto ────────────────────────────────────────────────────────────────

export interface ProductModel {
  id: string;
  uid: string;
  companyId: string;
  code: string;
  name: string;
  description: string | null;
  type: ProductType;
  sellable: boolean;
  stockable: boolean;
  /** Replaced by FK references; backend now returns baseUnitUid / baseUnitCode / baseUnitName. */
  baseUnitUid: string;
  baseUnitCode: string;
  baseUnitName: string;
  cost: Money | null;
  /** VAT classification — added in sales module iteration. Defaults to STANDARD. */
  vatStatus: VatStatus;
  status: ProductStatus;
  /** Free-text department / category label. */
  category?: string | null;
  brand?: string | null;
  manufacturer?: string | null;
  purchasable?: boolean;
  preferredSupplierId?: string | null;
  hsCode?: string | null;
  imageUrl?: string | null;
  notes?: string | null;
  lotTracked?: boolean;
  serialTracked?: boolean;
  /** ADR-0078: months of warranty given at sale; null = none. Items tracked by serial number only. */
  warrantyMonths?: number | null;
  expiryTracked?: boolean;
  /** ADR-0083: days before expiry to warn; null = the company setting. */
  nearExpiryDays?: number | null;
  reorderLevel?: string | null;
  reorderQty?: string | null;
  safetyStock?: string | null;
  minStock?: string | null;
  maxStock?: string | null;
  /** Supply lead time in days. */
  leadTimeDays?: number | null;
  /** Age restriction (18+/21+) the till enforces. Defaults to NONE server-side. */
  restrictedKind?: RestrictedKind;
  /**
   * ADR-0044 D-1b: sell-by-weight configuration. `weighed` requires the product's base unit to
   * be a WEIGHT unit (e.g. kg) — enforced server-side. tare/scaleStep/maxSaleWeight are cleared
   * by the server whenever weighed is set false.
   */
  weighed?: boolean;
  /** Container/tare weight in the base weight unit. Configuration only — the server does not auto-deduct it. */
  tareWeight?: string | null;
  /** Scale division (e.g. 0.005 kg) the sold weight is rounded to. Null = no rounding. */
  scaleStep?: string | null;
  /** ADR-0085 B-3: made ahead in kitchen batches; a sale takes the item itself, not its recipe. */
  madeInBatches?: boolean;
  /** Safety ceiling in the base weight unit — a weighed line above this is rejected. Null = no ceiling. */
  maxSaleWeight?: string | null;
  version: string | null;
  createdAt: string | null;
  createdBy: string | null;
  updatedAt: string | null;
  updatedBy: string | null;
  /** The variant group this product belongs to (#489); null for a product in none. */
  variantGroupUid?: string | null;
  variantGroupName?: string | null;
  /** ADR-0087: medicine details; null when not set. */
  medicine?: ProductMedicineInfo | null;
}

// ── CreateProductRequest ──────────────────────────────────────────────────────
// NOTE: uses companyUid (not companyId) — backend contract for create only.

export interface CreateProductRequest {
  companyUid: string;
  /** Optional; blank → backend auto-assigns PROD-####. */
  code?: string;
  name: string;
  description?: string;
  type: ProductType;
  sellable: boolean;
  stockable: boolean;
  /** uid of a units_of_measure row scoped to the same company. */
  baseUnitUid: string;
  cost?: Money;
  /** VAT classification. Defaults to STANDARD on the backend if omitted. */
  vatStatus?: VatStatus;
  /** Free-text product department / category label. No FK — not linked to HR departments. */
  category?: string;
  /** Optional brand / trade name. */
  brand?: string;
  /** Optional manufacturer name. */
  manufacturer?: string;
  /** Whether the product can be purchased. Default true. */
  purchasable?: boolean;
  /** Numeric party id (wire: string) of the preferred supplier. */
  preferredSupplierId?: string;
  /** HS tariff code for customs / EFD. */
  hsCode?: string;
  /** Public image URL for POS / catalogue display. */
  imageUrl?: string;
  /** Internal free-text notes. */
  notes?: string;
  /** Whether stock is tracked by lot number. Default false. */
  lotTracked?: boolean;
  /** Whether stock is tracked by serial number. Default false. */
  serialTracked?: boolean;
  /** Months of warranty given at sale (1 to 120). Omitted = none. */
  warrantyMonths?: number;
  /** Whether expiry dates are tracked. Default false. */
  expiryTracked?: boolean;
  nearExpiryDays?: number;
  /** Product-level default reorder point (units). */
  reorderLevel?: string;
  /** Product-level default replenishment quantity (units). */
  reorderQty?: string;
  /** Safety stock buffer quantity. */
  safetyStock?: string;
  /** Minimum allowed stock level. */
  minStock?: string;
  /** Maximum allowed stock level. */
  maxStock?: string;
  /** Age restriction. Omitted = NONE. */
  restrictedKind?: RestrictedKind;
}

// ── UpdateProductRequest ──────────────────────────────────────────────────────

export interface UpdateProductRequest {
  name: string;
  description?: string;
  type: ProductType;
  sellable: boolean;
  stockable: boolean;
  /** uid of a units_of_measure row scoped to the same company. */
  baseUnitUid: string;
  cost?: Money;
  /** VAT classification. Defaults to STANDARD on the backend if omitted. */
  vatStatus?: VatStatus;
  /** Free-text product department / category label. No FK. */
  category?: string;
  brand?: string;
  manufacturer?: string;
  purchasable?: boolean;
  preferredSupplierId?: string;
  hsCode?: string;
  imageUrl?: string;
  notes?: string;
  lotTracked?: boolean;
  serialTracked?: boolean;
  /** Omitted = unchanged; name it in `clearFields` to remove it. */
  warrantyMonths?: number;
  expiryTracked?: boolean;
  nearExpiryDays?: number;
  reorderLevel?: string;
  reorderQty?: string;
  safetyStock?: string;
  minStock?: string;
  maxStock?: string;
  leadTimeDays?: number;
  /** Age restriction. Omitted = unchanged (send NONE to remove one). */
  restrictedKind?: RestrictedKind;
  /** ADR-0085 B-3: update only; omitted = unchanged. */
  madeInBatches?: boolean;
  /**
   * PRD-05: on update an omitted field is left unchanged, so a cleared planning field must be
   * named here to be removed. Descriptive text (category, brand, …) is cleared by sending ''.
   */
  clearFields?: ClearableProductField[];
}

// ── SetProductWeighingRequest (ADR-0044 D-1b) ─────────────────────────────────
// POST /api/v1/products/uid/{uid}/weighing — dedicated sub-resource mutation,
// mirrors setPrice/addBarcode/addBulkPack rather than widening create/update.

export interface SetProductWeighingRequest {
  /** When true, the server requires the product's base unit to already be a WEIGHT unit. */
  weighed: boolean;
  /** Optional; must be >= 0. Ignored (cleared) server-side when weighed is false. */
  tareWeight?: string | null;
  /** Optional; must be > 0. Ignored (cleared) server-side when weighed is false. */
  scaleStep?: string | null;
  /** Optional; must be > 0. Ignored (cleared) server-side when weighed is false. */
  maxSaleWeight?: string | null;
}

// ── ProductBarcodeDto ─────────────────────────────────────────────────────────

export interface ProductBarcodeDto {
  id: string;
  uid: string;
  productId: string;
  /** The owning product's external uid — what a barcode lookup uses to load the product. */
  productUid?: string;
  companyId: string;
  barcode: string;
  /** Symbology (EAN_13, QR, UPC_A, …). Null when the row was stored without one. */
  barcodeType?: string | null;
  /**
   * Numeric units_of_measure id (wire: string) this label is keyed to — NOT a uid. The POS honours
   * it when scanning (a label registered against CARTON rings a carton), so a screen that reloads
   * barcodes must carry it rather than blank it; map it to a uid via the loaded units.
   */
  uomId?: string | null;
  primary: boolean;
}

export interface AddBarcodeRequest {
  barcode: string;
  /** Kept for product-detail.component compat; product-master uses isPrimary per contract. */
  primary?: boolean;
  /** Canonical field name per confirmed backend contract. */
  isPrimary?: boolean;
  /** Barcode type (EAN_13, QR, UPC_A, …). Optional. */
  barcodeType?: string;
  /**
   * uid of the unit this barcode is keyed to — the base unit or a configured bulk-pack unit
   * (e.g. CRATE), so a scan rings that pack. Optional; absent = the product generally.
   * Must be `unitUid`: the backend AddBarcodeRequest ignores any other spelling (PRD-06).
   */
  unitUid?: string;
}

// ── ProductBulkPackDto ────────────────────────────────────────────────────────

export interface ProductBulkPackDto {
  id: string;
  uid: string;
  productId: string;
  /** uid / code / name of the units_of_measure row (replaces free-text name). */
  unitUid: string;
  unitCode: string;
  unitName: string;
  factorToBase: string;
  /**
   * SOFT advisories raised by the write that produced this row (e.g. a factor below 1) — the row
   * was still saved. Empty/absent on read paths.
   */
  warnings?: string[];
}

export interface CreateBulkPackRequest {
  /** uid of a units_of_measure row scoped to the same company. */
  unitUid: string;
  factorToBase: string;
}

/** Corrects a mistyped pack size in place. The unit itself is not re-pointed — only the count. */
export interface UpdateBulkPackRequest {
  factorToBase: string;
}

// ── ProductPriceDto ───────────────────────────────────────────────────────────

export interface ProductPriceDto {
  id: string;
  productId: string;
  priceListId: string;
  priceListUid: string;
  priceListCode: string;
  priceListName: string;
  companyId: string;
  price: Money;
  /** ADR-0048: null = base-unit price; set = a per-unit (pack) price. */
  unitUid: string | null;
  unitCode: string | null;
  unitName: string | null;
}

/** `POST /product-prices/resolve` (SAL-28): what the server will charge, in a given unit. */
export interface ResolveUnitPricesRequest {
  productUids: string[];
  /** Absent/null = each product's own base unit. */
  unitUid?: string | null;
  /** Absent/null = walk-in pricing. */
  customerUid?: string | null;
  currency?: string | null;
}

export interface ResolvedUnitPriceDto {
  productUid: string;
  unitUid: string | null;
  /** BigDecimal on the wire — a JSON number (null when unpriced). */
  amount: number | string | null;
  currency: string | null;
  /** true ⇒ `amount` is GROSS (VAT-inclusive list); false ⇒ NET. */
  vatInclusive: boolean;
  /** RESOLVED | NO_PRICE | UNIT_NOT_APPLICABLE */
  status: string;
  priceSource?: string | null;
  priceListUid?: string | null;
  priceListName?: string | null;
}

export interface SetProductPriceRequest {
  priceListUid: string;
  price: Money;
  /** ISO-8601 date string. Default = today. Backend contract confirmed. */
  effectiveFrom?: string;
  /** ADR-0048: absent/undefined = base-unit price; set = a configured pack unit's price. */
  unitUid?: string;
}

// ── ProductComponentDto ───────────────────────────────────────────────────────

export interface ProductComponentDto {
  id: string;
  composedProductId: string;
  componentProductId: string;
  componentProductUid: string;
  componentProductCode: string;
  componentProductName: string;
  quantity: string;
  /** ADR-0085 B-3: how much is left after cleaning and cooking, in percent; 100 when nothing is lost. */
  yieldPercent?: number | null;
}

export interface AddComponentRequest {
  componentProductUid: string;
  quantity: string;
  yieldPercent?: number;
}

export interface UpdateComponentRequest {
  quantity: string;
  yieldPercent?: number;
}

/** What a dish costs and earns (ADR-0085 B-3). Money is null when it is not known. */
export interface RecipeCardDto {
  productUid: string;
  productName: string;
  sellingPrice: number | null;
  currency: string | null;
  /** Selling price without VAT. */
  netPrice: number | null;
  cost: number | null;
  marginAmount: number | null;
  foodCostPercent: number | null;
  components: RecipeCardLineDto[];
  /** Ingredients with no cost; `cost` leaves them out. */
  missingCost: string[];
}

export interface RecipeCardLineDto {
  productUid: string;
  productName: string;
  unitName: string;
  quantity: number;
  yieldPercent: number;
  usedQuantity: number;
  unitCost: number | null;
  cost: number | null;
}

// ── ProductBranchDto ──────────────────────────────────────────────────────────

export interface ProductBranchDto {
  branchId: string;
  assignedAt: string | null;
  assignedBy: string | null;
  /** Whether the product is active in this branch (confirmed contract). */
  active?: boolean;
  /** Per-branch reorder override (confirmed contract). */
  reorderLevel?: string;
  /** Per-branch price override per base unit; null/absent = company price. */
  branchPrice?: string | number | null;
}

export interface AssignProductBranchRequest {
  branchUid: string;
  /** Whether the product is active/available in this branch. Default true. */
  active?: boolean;
  /** Per-branch reorder level override. */
  reorderLevel?: string;
  /** Per-branch selling price override. */
  branchPrice?: string;
  /** Remove the stored branch price (a null branchPrice leaves it unchanged). */
  clearBranchPrice?: boolean;
}

/** PUT /products/uid/{uid}/branch-menu — edit one branch's menu entry (ADR-0073). */
export interface SetBranchMenuRequest {
  branchUid: string;
  soldHere?: boolean;
  price?: string;
  clearPrice?: boolean;
}

// ── PriceListDto ──────────────────────────────────────────────────────────────

export interface PriceListDto {
  id: string;
  uid: string;
  companyId: string;
  code: string;
  name: string;
  /** The currency its prices are in; null = the company currency. */
  currency?: string | null;
  /**
   * ADR-0056: whether prices stored under this list already include VAT (the customer-facing
   * gross) vs net/exclusive. New lists default to true on the backend when the create request
   * omits it; existing lists are preserved as stored.
   */
  priceIncludesVat: boolean;
  isDefault: boolean;
  status: string;
  version: string | null;
  createdAt: string | null;
  createdBy: string | null;
  updatedAt: string | null;
  updatedBy: string | null;
}

export interface CreatePriceListRequest {
  companyUid: string;
  code: string;
  name: string;
  /** ADR-0056: omitted ⇒ backend defaults to true (VAT-inclusive) for new lists. */
  priceIncludesVat?: boolean;
  /**
   * Marks the new list as the company's default — the one the Product List and Stock Value reports
   * read selling prices from. Omitted ⇒ backend leaves the flag false.
   */
  isDefault?: boolean;
}

export interface UpdatePriceListRequest {
  name: string;
  /** ADR-0056: omitted ⇒ backend keeps the existing stored value. */
  priceIncludesVat?: boolean;
  /**
   * The company's default price list — the one the Product List and Stock Value reports read
   * selling prices from. Omitted ⇒ backend keeps the existing stored value, which is what a plain
   * name/VAT edit must do; only the explicit "Set default" action sends it.
   */
  isDefault?: boolean;
}
