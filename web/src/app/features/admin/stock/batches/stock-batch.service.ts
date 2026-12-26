import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../../core/api/api-response.model';
import { SKIP_UNWRAP } from '../../../../core/api/http-context.tokens';
import { environment } from '../../../../../environments/environment';
import {
  AssignBatchRequest,
  BatchChoicesDto,
  BatchReportRow,
  BatchReportStatus,
  BatchReportSummary,
  BatchTraceDto,
} from './stock-batch.model';

export interface BatchReportPage {
  rows: BatchReportRow[];
  meta: PageMeta;
}

export interface BatchReportFilter {
  branchUid: string;
  productUid: string;
  status: BatchReportStatus;
}

@Injectable({ providedIn: 'root' })
export class StockBatchService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/stock-batches`;

  choices(productUid: string, locationUid?: string): Observable<BatchChoicesDto> {
    let params = new HttpParams().set('productUid', productUid);
    if (locationUid) params = params.set('locationUid', locationUid);
    return this.http.get<BatchChoicesDto>(`${this.base}/choices`, { params });
  }

  assign(request: AssignBatchRequest): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/assign`, request);
  }

  report(filter: BatchReportFilter, page = 0, size = 20): Observable<BatchReportPage> {
    let params = new HttpParams()
      .set('status', filter.status)
      .set('page', String(page))
      .set('size', String(size));
    if (filter.branchUid) params = params.set('branchUid', filter.branchUid);
    if (filter.productUid) params = params.set('productUid', filter.productUid);
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<BatchReportRow[]>>(`${this.base}/report`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  summary(): Observable<BatchReportSummary> {
    return this.http.get<BatchReportSummary>(`${this.base}/report/summary`);
  }

  trace(productUid: string, lotNumber: string): Observable<BatchTraceDto> {
    const params = new HttpParams().set('productUid', productUid).set('lotNumber', lotNumber);
    return this.http.get<BatchTraceDto>(`${this.base}/trace`, { params });
  }
}
