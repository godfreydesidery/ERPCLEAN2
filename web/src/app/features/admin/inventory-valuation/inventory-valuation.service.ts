import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { ExportFormat } from '../reporting/models/reporting.model';
import {
  OpeningValuationResultDto,
  SetOpeningValuationRequest,
  StockValuationReportDto,
} from './models/inventory-valuation.model';

/**
 * Inventory Valuation API client (ADR-0020, FR-INV-06/07).
 *
 * The backend auto-wraps responses in ApiResponse<T> via ApiResponseAdvice.
 * The HTTP interceptor unwraps the envelope — feature code receives T directly.
 *
 * Endpoints:
 *   GET  /api/v1/stock/valuation/report        → StockValuationReportDto  (INVENTORY.VALUATION.VIEW)
 *   GET  /api/v1/stock/valuation/report/export → raw PDF/XLSX/CSV bytes
 *                                                (INVENTORY.VALUATION.VIEW + REPORT.EXPORT)
 *   POST /api/v1/stock/valuation/opening       → OpeningValuationResultDto (INVENTORY.OPENING.SET)
 */
@Injectable({ providedIn: 'root' })
export class InventoryValuationService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/stock/valuation`;

  /**
   * Fetch the stock valuation report for the caller's company context.
   * The backend derives companyId from the JWT principal — no param needed.
   * `branchUid` narrows it to one branch; the accounts comparison is then left out.
   * Optional `asOf` is reserved for future point-in-time queries; currently ignored.
   */
  report(branchUid = ''): Observable<StockValuationReportDto> {
    const params = branchUid ? new HttpParams().set('branchUid', branchUid) : new HttpParams();
    return this.http.get<StockValuationReportDto>(`${this.base}/report`, { params });
  }

  /**
   * The same report as a file. Raw bytes — the ApiResponse envelope is bypassed for downloads, so
   * responseType 'blob' and no unwrapping.
   */
  export(format: ExportFormat, branchUid = ''): Observable<Blob> {
    let params = new HttpParams().set('format', format);
    if (branchUid) params = params.set('branchUid', branchUid);
    return this.http.get(`${this.base}/report/export`, { params, responseType: 'blob' });
  }

  /**
   * Set the one-time opening unit cost for an on-hand row that has quantity but no cost.
   * Rejected by the backend if the row is already valued (avg_cost IS NOT NULL).
   */
  setOpening(request: SetOpeningValuationRequest): Observable<OpeningValuationResultDto> {
    return this.http.post<OpeningValuationResultDto>(`${this.base}/opening`, request);
  }
}
