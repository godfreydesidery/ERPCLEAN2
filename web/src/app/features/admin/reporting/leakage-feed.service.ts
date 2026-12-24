import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { LeakageFeedDto, LeakageFeedFilter } from './models/leakage-feed.model';
import { ExportFormat } from './models/reporting.model';

/**
 * Leakage feed API client (read-only).
 *
 *   GET /api/v1/reports/leakage[/export]   POS.CASHUP.VIEW (+ REPORT.EXPORT)
 *
 * A blank filter is omitted, never sent as an empty string.
 */
@Injectable({ providedIn: 'root' })
export class LeakageFeedService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/reports/leakage`;

  feed(f: LeakageFeedFilter): Observable<LeakageFeedDto> {
    return this.http.get<LeakageFeedDto>(this.base, { params: this.params(f) });
  }

  export(f: LeakageFeedFilter, format: ExportFormat): Observable<Blob> {
    return this.http.get(`${this.base}/export`, {
      params: this.params(f).set('format', format),
      responseType: 'blob',
    });
  }

  private params(f: LeakageFeedFilter): HttpParams {
    let p = new HttpParams().set('fromDate', f.fromDate).set('toDate', f.toDate);
    if (f.branchUid) p = p.set('branchUid', f.branchUid);
    if (f.type) p = p.set('type', f.type);
    return p;
  }
}
