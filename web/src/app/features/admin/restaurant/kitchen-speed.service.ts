import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { ExportFormat } from '../reporting/models/reporting.model';
import { KitchenSpeedDto, KitchenSpeedFilter } from './models/kitchen-speed.model';

/**
 * Kitchen speed API client (read-only).
 *
 *   GET /api/v1/reports/restaurant/kitchen-speed[/export]   SALES.INVOICE.VIEW (+ REPORT.EXPORT)
 */
@Injectable({ providedIn: 'root' })
export class KitchenSpeedService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/reports/restaurant/kitchen-speed`;

  report(f: KitchenSpeedFilter): Observable<KitchenSpeedDto> {
    return this.http.get<KitchenSpeedDto>(this.base, { params: this.params(f) });
  }

  export(f: KitchenSpeedFilter, format: ExportFormat): Observable<Blob> {
    return this.http.get(`${this.base}/export`, {
      params: this.params(f).set('format', format),
      responseType: 'blob',
    });
  }

  private params(f: KitchenSpeedFilter): HttpParams {
    let p = new HttpParams().set('fromDate', f.fromDate).set('toDate', f.toDate);
    if (f.branchUid) p = p.set('branchUid', f.branchUid);
    return p;
  }
}
