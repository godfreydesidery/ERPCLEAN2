import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map, switchMap } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../core/api/api-response.model';
import { SILENT_ERROR, SKIP_UNWRAP } from '../../../core/api/http-context.tokens';
import { environment } from '../../../../environments/environment';
import {
  AddBarcodeRequest,
  AddComponentRequest,
  UpdateComponentRequest,
  RecipeCardDto,
  AssignProductBranchRequest,
  SetBranchMenuRequest,
  CreateBulkPackRequest,
  CreatePriceListRequest,
  CreateProductRequest,
  CreateUnitOfMeasureRequest,
  PriceListDto,
  ProductBarcodeDto,
  ProductBranchDto,
  ProductBulkPackDto,
  ProductComponentDto,
  ProductModel,
  ProductPriceDto,
  ResolvedUnitPriceDto,
  ResolveUnitPricesRequest,
  SetProductPriceRequest,
  SetProductWeighingRequest,
  UnitOfMeasureDto,
  UpdateBulkPackRequest,
  UpdatePriceListRequest,
  UpdateProductRequest,
  UpdateUnitOfMeasureRequest,
} from '../models/product.model';

export interface ProductPage {
  rows: ProductModel[];
  meta: PageMeta;
}

/**
 * Rows fetched per keystroke-driven product search behind a picker.
 * A dropdown, not a report: enough to recognise the right row, small enough to stay snappy on a
 * catalogue of any size. The seed each screen preloads is separate (and only ever a first page).
 */
export const PRODUCT_PICKER_SEARCH_SIZE = 25;

/**
 * Product API client.
 * list() uses SKIP_UNWRAP to read both data and PageMeta.
 * All other methods use the auto-unwrap path (interceptor strips the envelope).
 * Base: /api/v1/products; price-lists: /api/v1/price-lists.
 */
@Injectable({ providedIn: 'root' })
export class ProductService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/products`;
  private readonly priceListBase = `${environment.apiBaseUrl}/price-lists`;

  // ── Product CRUD ──────────────────────────────────────────────────────────

  list(companyId: string, q?: string, page = 0, size = 20, soldHere = false, category?: string, includeGeneric = false): Observable<ProductPage> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size));
    if (q?.trim()) params = params.set('q', q.trim());
    if (soldHere) params = params.set('soldHere', 'true');
    if (category) params = params.set('category', category);
    // ADR-0087: also match the generic name. Only for screens that show a list and never auto-add.
    if (includeGeneric && q?.trim()) params = params.set('includeGeneric', 'true');

    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<ProductModel[]>>(this.base, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  /** The departments (categories) in use in the company, for the department suggestions. */
  listCategories(companyId: string): Observable<string[]> {
    return this.http.get<string[]>(`${this.base}/categories`, { params: { companyId } });
  }

  /** Sets only the category (blank clears it) — PRODUCT.MANAGE. */
  setCategory(uid: string, category: string | null): Observable<ProductModel> {
    return this.http.put<ProductModel>(`${this.base}/uid/${uid}/category`, { category });
  }

  getByUid(uid: string): Observable<ProductModel> {
    return this.http.get<ProductModel>(`${this.base}/uid/${uid}`);
  }

  create(request: CreateProductRequest): Observable<ProductModel> {
    return this.http.post<ProductModel>(this.base, request);
  }

  update(uid: string, request: UpdateProductRequest): Observable<ProductModel> {
    return this.http.put<ProductModel>(`${this.base}/uid/${uid}`, request);
  }

  archive(uid: string): Observable<ProductModel> {
    return this.http.put<ProductModel>(`${this.base}/uid/${uid}/archive`, {});
  }

  restore(uid: string): Observable<ProductModel> {
    return this.http.put<ProductModel>(`${this.base}/uid/${uid}/restore`, {});
  }

  /**
   * Resolve a scanned barcode to its product. The lookup endpoint answers with the barcode row
   * (ProductBarcodeDto), not the product — so follow its productUid to load the product itself.
   * A 404 from either call surfaces unchanged (the caller shows "not found").
   */
  barcodeLookup(companyId: string, barcode: string): Observable<ProductModel> {
    const params = new HttpParams().set('companyId', companyId).set('barcode', barcode);
    // LUI-03: an unknown barcode is a normal 404 the caller renders inline ("No product found");
    // without SILENT_ERROR the interceptor also popped the blocking "Something went wrong" modal.
    const context = new HttpContext().set(SILENT_ERROR, true);
    return this.http
      .get<ProductBarcodeDto>(`${this.base}/barcode-lookup`, { params, context })
      .pipe(switchMap((row) => this.getByUid(row.productUid ?? '')));
  }

  // ── Barcodes ──────────────────────────────────────────────────────────────

  listBarcodes(uid: string): Observable<ProductBarcodeDto[]> {
    return this.http.get<ProductBarcodeDto[]>(`${this.base}/uid/${uid}/barcodes`);
  }

  addBarcode(uid: string, request: AddBarcodeRequest): Observable<ProductBarcodeDto> {
    return this.http.post<ProductBarcodeDto>(`${this.base}/uid/${uid}/barcodes`, request);
  }

  /** Gives a product with no barcode an in-house one; one that has a barcode keeps it. */
  generateBarcode(uid: string): Observable<ProductBarcodeDto> {
    return this.http.post<ProductBarcodeDto>(`${this.base}/uid/${uid}/barcodes/generate`, {});
  }

  removeBarcode(uid: string, barcodeUid: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/uid/${uid}/barcodes/${barcodeUid}`);
  }

  // ── Bulk Packs ────────────────────────────────────────────────────────────

  listBulkPacks(uid: string): Observable<ProductBulkPackDto[]> {
    return this.http.get<ProductBulkPackDto[]>(`${this.base}/uid/${uid}/bulk-packs`);
  }

  addBulkPack(uid: string, request: CreateBulkPackRequest): Observable<ProductBulkPackDto> {
    return this.http.post<ProductBulkPackDto>(`${this.base}/uid/${uid}/bulk-packs`, request);
  }

  /**
   * Corrects a mistyped pack size in place. A dedicated action rather than remove + re-add: the row
   * keeps its uid, so prices and barcodes keyed to that pack survive the correction. The response
   * may carry SOFT warnings (e.g. a factor below 1) — the pack is saved either way.
   */
  updateBulkPack(uid: string, bulkPackUid: string, factorToBase: string): Observable<ProductBulkPackDto> {
    const request: UpdateBulkPackRequest = { factorToBase };
    return this.http.put<ProductBulkPackDto>(`${this.base}/uid/${uid}/bulk-packs/${bulkPackUid}`, request);
  }

  removeBulkPack(uid: string, bulkPackUid: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/uid/${uid}/bulk-packs/${bulkPackUid}`);
  }

  // ── Prices ────────────────────────────────────────────────────────────────

  /**
   * Batch price READ — what the server will charge (POST /product-prices/resolve). With
   * `customerUid` + `currency` (PRD-01) it answers for that customer: contract price, then their
   * default price list, then the company default list — the same rule the posted sale uses.
   * Used by the web POS; the invoice line hint calls it as {@link resolveUnitPrices} (SAL-28).
   */
  resolvePrices(request: ResolveUnitPricesRequest): Observable<ResolvedUnitPriceDto[]> {
    return this.http.post<ResolvedUnitPriceDto[]>(
      `${environment.apiBaseUrl}/product-prices/resolve`, request);
  }

  /** SAL-28 name for {@link resolvePrices} — the invoice add-line price hint. */
  resolveUnitPrices(request: ResolveUnitPricesRequest): Observable<ResolvedUnitPriceDto[]> {
    return this.resolvePrices(request);
  }

  listPrices(uid: string): Observable<ProductPriceDto[]> {
    return this.http.get<ProductPriceDto[]>(`${this.base}/uid/${uid}/prices`);
  }

  /** unitUid absent/undefined ⇒ base-unit price row; set ⇒ per-unit (pack) price row (ADR-0048). */
  setPrice(uid: string, request: SetProductPriceRequest): Observable<ProductPriceDto> {
    return this.http.post<ProductPriceDto>(`${this.base}/uid/${uid}/prices`, request);
  }

  /** unitUid absent ⇒ base row (back-compatible); set ⇒ the per-unit (pack) price row (ADR-0048). */
  removePrice(uid: string, priceListUid: string, unitUid?: string): Observable<void> {
    const params = unitUid ? new HttpParams().set('unitUid', unitUid) : undefined;
    return this.http.delete<void>(`${this.base}/uid/${uid}/prices/${priceListUid}`, { params });
  }

  // ── Weighed Goods (ADR-0044 D-1b) ─────────────────────────────────────────

  /**
   * Configures the sell-by-weight profile. weighed=false clears tare/scaleStep/maxSaleWeight
   * server-side. Kept as a dedicated sub-resource call (like setPrice/addBarcode) rather than
   * folded into the main product update.
   */
  setWeighing(uid: string, request: SetProductWeighingRequest): Observable<ProductModel> {
    return this.http.post<ProductModel>(`${this.base}/uid/${uid}/weighing`, request);
  }

  // ── Components / Recipe ───────────────────────────────────────────────────

  listComponents(uid: string): Observable<ProductComponentDto[]> {
    return this.http.get<ProductComponentDto[]>(`${this.base}/uid/${uid}/components`);
  }

  addComponent(uid: string, request: AddComponentRequest): Observable<ProductComponentDto> {
    return this.http.post<ProductComponentDto>(`${this.base}/uid/${uid}/components`, request);
  }

  updateComponent(
    uid: string,
    componentUid: string,
    request: UpdateComponentRequest,
  ): Observable<ProductComponentDto> {
    return this.http.put<ProductComponentDto>(
      `${this.base}/uid/${uid}/components/${componentUid}`,
      request,
    );
  }

  /** What the recipe costs, for callers who may see cost (INVENTORY.VALUATION.VIEW). */
  recipeCard(uid: string, branchUid?: string | null): Observable<RecipeCardDto> {
    let params = new HttpParams();
    if (branchUid) params = params.set('branchUid', branchUid);
    return this.http.get<RecipeCardDto>(`${this.base}/uid/${uid}/recipe-card`, { params });
  }

  removeComponent(uid: string, componentUid: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/uid/${uid}/components/${componentUid}`);
  }

  // ── Branch Associations ───────────────────────────────────────────────────

  listBranches(uid: string): Observable<ProductBranchDto[]> {
    return this.http.get<ProductBranchDto[]>(`${this.base}/uid/${uid}/branches`);
  }

  assignBranch(uid: string, request: AssignProductBranchRequest): Observable<ProductBranchDto> {
    return this.http.post<ProductBranchDto>(`${this.base}/uid/${uid}/branches`, request);
  }

  /** Edits one branch's menu entry; returns every row of the item (ADR-0073). */
  setBranchMenu(uid: string, request: SetBranchMenuRequest): Observable<ProductBranchDto[]> {
    return this.http.put<ProductBranchDto[]>(`${this.base}/uid/${uid}/branch-menu`, request);
  }

  removeBranch(uid: string, branchUid: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/uid/${uid}/branches/${branchUid}`);
  }

  // ── Product-scoped units ──────────────────────────────────────────────────

  /**
   * Returns the valid transaction units for a specific product:
   * base unit first, then each active bulk-pack unit (de-duplicated).
   * Calls GET /api/v1/products/uid/{uid}/units — gated by PRODUCT.VIEW.
   */
  listProductUnits(uid: string): Observable<UnitOfMeasureDto[]> {
    return this.http.get<UnitOfMeasureDto[]>(`${this.base}/uid/${uid}/units`);
  }

  // ── Units of Measure ─────────────────────────────────────────────────────

  private readonly unitBase = `${environment.apiBaseUrl}/units`;

  listUnits(companyId: string, q?: string, page = 0, size = 200): Observable<{ rows: UnitOfMeasureDto[]; meta: PageMeta }> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size));
    if (q?.trim()) params = params.set('q', q.trim());
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<UnitOfMeasureDto[]>>(this.unitBase, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  getUnitByUid(uid: string): Observable<UnitOfMeasureDto> {
    return this.http.get<UnitOfMeasureDto>(`${this.unitBase}/uid/${uid}`);
  }

  createUnit(request: CreateUnitOfMeasureRequest): Observable<UnitOfMeasureDto> {
    return this.http.post<UnitOfMeasureDto>(this.unitBase, request);
  }

  updateUnit(uid: string, request: UpdateUnitOfMeasureRequest): Observable<UnitOfMeasureDto> {
    return this.http.put<UnitOfMeasureDto>(`${this.unitBase}/uid/${uid}`, request);
  }

  archiveUnit(uid: string): Observable<UnitOfMeasureDto> {
    return this.http.put<UnitOfMeasureDto>(`${this.unitBase}/uid/${uid}/archive`, {});
  }

  restoreUnit(uid: string): Observable<UnitOfMeasureDto> {
    return this.http.put<UnitOfMeasureDto>(`${this.unitBase}/uid/${uid}/restore`, {});
  }

  // ── Price Lists ───────────────────────────────────────────────────────────

  listPriceLists(companyId: string): Observable<PriceListDto[]> {
    return this.http.get<PriceListDto[]>(this.priceListBase, { params: { companyId } });
  }

  getPriceListByUid(uid: string): Observable<PriceListDto> {
    return this.http.get<PriceListDto>(`${this.priceListBase}/uid/${uid}`);
  }

  createPriceList(request: CreatePriceListRequest): Observable<PriceListDto> {
    return this.http.post<PriceListDto>(this.priceListBase, request);
  }

  updatePriceList(uid: string, request: UpdatePriceListRequest): Observable<PriceListDto> {
    return this.http.put<PriceListDto>(`${this.priceListBase}/uid/${uid}`, request);
  }

  /**
   * Makes this list the company default, clearing the flag on the others in one transaction.
   *
   * A dedicated action, not a generic update: it moves only the flag (an update would also rewrite
   * fields the admin never opened), it cannot leave the company with no default at all, and it is
   * what the audit log records as setting a default rather than as an edit.
   */
  setDefaultPriceList(uid: string): Observable<PriceListDto> {
    return this.http.patch<PriceListDto>(`${this.priceListBase}/uid/${uid}/default`, {});
  }

  archivePriceList(uid: string): Observable<PriceListDto> {
    return this.http.put<PriceListDto>(`${this.priceListBase}/uid/${uid}/archive`, {});
  }

  restorePriceList(uid: string): Observable<PriceListDto> {
    return this.http.put<PriceListDto>(`${this.priceListBase}/uid/${uid}/restore`, {});
  }
}
