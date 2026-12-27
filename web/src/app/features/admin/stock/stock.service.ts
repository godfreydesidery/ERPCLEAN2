import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../core/api/api-response.model';
import { SILENT_ERROR, SKIP_UNWRAP } from '../../../core/api/http-context.tokens';
import { environment } from '../../../../environments/environment';
import {
  AdjustStockRequest,
  AdjustmentReasonDto,
  LocationOnHandRowDto,
  OpeningBalanceRequest,
  SetReorderLevelRequest,
  StockMovementDto,
  StockOnHandDto,
} from '../models/stock.model';
import { ItemInquiryDto } from './item-inquiry.model';
import { BranchStockDto } from './branch-stock.model';

export interface StockOnHandPage {
  rows: StockOnHandDto[];
  meta: PageMeta;
}

export interface StockMovementPage {
  rows: StockMovementDto[];
  meta: PageMeta;
}

export interface LocationOnHandPage {
  rows: LocationOnHandRowDto[];
  meta: PageMeta;
}

/**
 * Stock API client.
 * list() and movements() use SKIP_UNWRAP to read both data and PageMeta.
 * Mutation methods use the auto-unwrap path (interceptor strips the envelope).
 * Base: /api/v1/stock.
 */
@Injectable({ providedIn: 'root' })
export class StockService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/stock`;

  // ── On-hand list ─────────────────────────────────────────────────────────────

  /**
   * GET /api/v1/stock/on-hand — paged on-hand list at the caller's active branch.
   * Scope (company + branch) is governed server-side by the request context (JWT company +
   * the global branch switcher's X-Branch-Uid); the page deliberately does NOT send companyId/
   * branchId — only the optional `q` search filters within that scope by product code/name.
   */
  listOnHand(
    q?: string,
    page = 0,
    size = 20,
  ): Observable<StockOnHandPage> {
    let params = new HttpParams()
      .set('page', String(page))
      .set('size', String(size));
    if (q?.trim()) params = params.set('q', q.trim());

    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<StockOnHandDto[]>>(`${this.base}/on-hand`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  // ── Movements ledger ─────────────────────────────────────────────────────────

  listMovements(
    productUid: string,
    companyId: string,
    page = 0,
    size = 20,
  ): Observable<StockMovementPage> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size));

    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<StockMovementDto[]>>(
        `${this.base}/products/uid/${productUid}/movements`,
        { params, context },
      )
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  // ── Adjustment ───────────────────────────────────────────────────────────────

  /** What this user may record; an item with serial numbers has its own rules (ADR-0084 C-1). */
  adjustmentReasons(serialTracked: boolean): Observable<AdjustmentReasonDto[]> {
    return this.http.get<AdjustmentReasonDto[]>(`${this.base}/adjustments/reasons`, {
      params: serialTracked ? { serialTracked: 'true' } : {},
    });
  }

  adjust(request: AdjustStockRequest): Observable<StockMovementDto> {
    return this.http.post<StockMovementDto>(`${this.base}/adjustments`, request);
  }

  // ── Opening balance ──────────────────────────────────────────────────────────

  openingBalance(request: OpeningBalanceRequest): Observable<StockMovementDto> {
    return this.http.post<StockMovementDto>(`${this.base}/opening-balances`, request);
  }

  // ── Reorder level ────────────────────────────────────────────────────────────

  setReorderLevel(uid: string, request: SetReorderLevelRequest): Observable<StockOnHandDto> {
    return this.http.put<StockOnHandDto>(`${this.base}/on-hand/uid/${uid}/reorder-level`, request);
  }

  // ── Per-location on-hand (ADR-0028 D-8, FR-INVD-05/06) ───────────────────────

  /**
   * GET /api/v1/stock/on-hand/by-location — paged on-hand rows per location.
   * Requires companyId + branchId (Long ids on wire). Gated STOCK.VIEW.
   */
  listOnHandByLocation(
    companyId: string,
    branchId: string,
    page = 0,
    size = 20,
  ): Observable<LocationOnHandPage> {
    const params = new HttpParams()
      .set('companyId', companyId)
      .set('branchId', branchId)
      .set('page', String(page))
      .set('size', String(size));

    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<LocationOnHandRowDto[]>>(`${this.base}/on-hand/by-location`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  /**
   * GET /api/v1/stock/on-hand/by-product/uid/{productUid} — all locations holding the product.
   * Returns plain list (no pagination). Gated STOCK.VIEW.
   */
  listOnHandByProduct(productUid: string, companyId: string): Observable<LocationOnHandRowDto[]> {
    const params = new HttpParams().set('companyId', companyId);
    return this.http.get<LocationOnHandRowDto[]>(
      `${this.base}/on-hand/by-product/uid/${productUid}`,
      { params },
    );
  }

  // ── Item Inquiry ─────────────────────────────────────────────────────────────

  /**
   * GET /api/v1/stock/item-inquiry — the counter lookup (K-2026-08-30 #3): code, description, cost,
   * selling price and available quantity for the items matching `q` (code, name fragment, or a
   * scanned barcode). Gated PRODUCT.VIEW + STOCK.VIEW; the cost column additionally needs
   * INVENTORY.VALUATION.VIEW, which the response reports via `costVisible`.
   */
  itemInquiry(q: string, branchUid?: string | null, silent = false): Observable<ItemInquiryDto> {
    let params = new HttpParams().set('q', q);
    if (branchUid?.trim()) params = params.set('branchUid', branchUid.trim());
    // `silent` is for background lookups (e.g. prefilling a cost) whose failure the screen simply
    // ignores — they must not raise the global error modal over a form the user is filling in.
    const context = new HttpContext().set(SILENT_ERROR, silent);
    return this.http.get<ItemInquiryDto>(`${this.base}/item-inquiry`, { params, context });
  }

  /**
   * GET /api/v1/stock/branch-availability — one item's stock in each branch the caller may read
   * (STOCK.VIEW; a branch-limited user gets only their own branches). SILENT_ERROR: it is a hint
   * beside a sales line, so a failed lookup must never raise the global error modal over the form.
   */
  branchAvailability(productUid: string): Observable<BranchStockDto> {
    return this.http.get<BranchStockDto>(`${this.base}/branch-availability`, {
      params: new HttpParams().set('productUid', productUid),
      context: new HttpContext().set(SILENT_ERROR, true),
    });
  }
}
