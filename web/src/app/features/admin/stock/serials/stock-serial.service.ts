import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../../core/api/api-response.model';
import { SILENT_ERROR, SKIP_UNWRAP } from '../../../../core/api/http-context.tokens';
import { environment } from '../../../../../environments/environment';
import { SerialSearchDto, SerialStatus, SerialStockStatusDto, StockSerialDto } from './stock-serial.model';

export interface StockSerialPage {
  rows: StockSerialDto[];
  meta: PageMeta;
}

/**
 * Stock Serial API client.
 * All list methods use SKIP_UNWRAP.
 * Base: /api/v1/stock-serials
 *
 * NOTE: The backend @RequestParam accepts Long numeric ids (companyId, locationId, productId).
 * Callers must pass the numeric `id` field from the relevant DTO, not the uid.
 */
@Injectable({ providedIn: 'root' })
export class StockSerialService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/stock-serials`;

  /** A unit by its number, any product, either letter case. Empty when there is none. */
  search(serialNumber: string): Observable<SerialSearchDto[]> {
    const params = new HttpParams().set('serialNumber', serialNumber);
    // The screen shows failures inline.
    const context = new HttpContext().set(SILENT_ERROR, true);
    return this.http.get<SerialSearchDto[]>(`${this.base}/search`, { params, context });
  }

  /**
   * Units with and without a number at one location of the active branch (STOCK.ADJUST).
   * No location = the branch's default.
   */
  stockStatus(productUid: string, locationUid = ''): Observable<SerialStockStatusDto> {
    let params = new HttpParams().set('productUid', productUid);
    if (locationUid) params = params.set('locationUid', locationUid);
    const context = new HttpContext().set(SILENT_ERROR, true);
    return this.http.get<SerialStockStatusDto>(`${this.base}/status`, { params, context });
  }

  /** Gives numbers to units already in stock at the active branch (STOCK.ADJUST). */
  register(productUid: string, serialNumbers: string[], locationUid = ''): Observable<SerialStockStatusDto> {
    const context = new HttpContext().set(SILENT_ERROR, true);
    return this.http.post<SerialStockStatusDto>(
      `${this.base}/register`,
      { productUid, serialNumbers, locationUid: locationUid || null }, { context });
  }

  /** Takes numbers off file whose units are no longer here; no quantity moves (STOCK.ADJUST). */
  retire(productUid: string, serialNumbers: string[], reason: string, locationUid = ''): Observable<SerialStockStatusDto> {
    const context = new HttpContext().set(SILENT_ERROR, true);
    return this.http.post<SerialStockStatusDto>(
      `${this.base}/retire`,
      { productUid, serialNumbers, reason, locationUid: locationUid || null }, { context });
  }

  getByUid(uid: string): Observable<StockSerialDto> {
    return this.http.get<StockSerialDto>(`${this.base}/uid/${uid}`);
  }

  /** Look up a serial by number within a company+product scope. */
  lookup(companyId: string, productId: string, serialNumber: string): Observable<StockSerialDto> {
    const params = new HttpParams()
      .set('companyId', companyId)
      .set('productId', productId)
      .set('serialNumber', serialNumber);
    // LUI-03: "serial not found" is a 404 the screen renders inline; keep the global modal out.
    const context = new HttpContext().set(SILENT_ERROR, true);
    return this.http.get<StockSerialDto>(`${this.base}/lookup`, { params, context });
  }

  /** Paged list at a location for a product. All ids are numeric Long ids (strings on wire). */
  listAtLocation(
    companyId: string,
    locationId: string,
    productId: string,
    status?: SerialStatus,
    page = 0,
    size = 20,
  ): Observable<StockSerialPage> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('locationId', locationId)
      .set('productId', productId)
      .set('page', String(page))
      .set('size', String(size));
    if (status) params = params.set('status', status);
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<StockSerialDto[]>>(this.base, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  /** Full history paged list by product uid. companyId is the numeric Long id. */
  listByProduct(
    productUid: string,
    companyId: string,
    page = 0,
    size = 20,
  ): Observable<StockSerialPage> {
    const params = new HttpParams()
      .set('companyId', companyId)
      .set('page', String(page))
      .set('size', String(size));
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<StockSerialDto[]>>(
        `${this.base}/product/uid/${productUid}`,
        { params, context },
      )
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }
}
