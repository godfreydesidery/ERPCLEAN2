import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../core/api/api-response.model';
import { SKIP_UNWRAP } from '../../../core/api/http-context.tokens';
import { environment } from '../../../../environments/environment';
import { ExportFormat } from '../reporting/models/reporting.model';
import { SessionReport, SessionSearchFilter, SessionSearchRow } from './models/session-report.model';

export interface SessionSearchPage {
  rows: SessionSearchRow[];
  meta: PageMeta;
}

/** Session Report endpoints (GET /api/v1/pos/sessions/search, /uid/{uid}/report[/export]). */
@Injectable({ providedIn: 'root' })
export class SessionReportService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/pos/sessions`;

  search(filter: SessionSearchFilter, page = 0, size = 20): Observable<SessionSearchPage> {
    let params = new HttpParams()
      .set('fromDate', filter.fromDate)
      .set('toDate', filter.toDate)
      .set('page', String(page))
      .set('size', String(size));
    if (filter.branchUid) params = params.set('branchUid', filter.branchUid);
    if (filter.tillUid) params = params.set('tillUid', filter.tillUid);
    if (filter.status) params = params.set('status', filter.status);
    if (filter.q?.trim()) params = params.set('q', filter.q.trim());
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http
      .get<ApiResponse<SessionSearchRow[]>>(`${this.base}/search`, { params, context })
      .pipe(
        map((env) => ({
          rows: env.data ?? [],
          meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
        })),
      );
  }

  report(uid: string): Observable<SessionReport> {
    return this.http.get<SessionReport>(`${this.base}/uid/${uid}/report`);
  }

  export(uid: string, format: ExportFormat): Observable<Blob> {
    return this.http.get(`${this.base}/uid/${uid}/report/export`, {
      params: new HttpParams().set('format', format),
      responseType: 'blob',
    });
  }
}
