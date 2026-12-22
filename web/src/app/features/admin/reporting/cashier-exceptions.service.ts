import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import {
  CashierExceptionsFilter,
  CashierExceptionsReportDto,
} from './models/cashier-exceptions.model';
import { ExportFormat } from './models/reporting.model';

/**
 * Cashier exceptions API client (read-only).
 *
 *   GET /api/v1/reports/cashier-exceptions[/export]   POS.CASHUP.VIEW (+ REPORT.EXPORT)
 *
 * `detail=true` on export downloads the event list instead of the per-cashier summary. A blank
 * filter is omitted, never sent as an empty string.
 */
@Injectable({ providedIn: 'root' })
export class CashierExceptionsService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/reports/cashier-exceptions`;

  report(f: CashierExceptionsFilter): Observable<CashierExceptionsReportDto> {
    return this.http.get<CashierExceptionsReportDto>(this.base, { params: this.params(f) });
  }

  export(f: CashierExceptionsFilter, format: ExportFormat, detail: boolean): Observable<Blob> {
    return this.http.get(`${this.base}/export`, {
      params: this.params(f).set('format', format).set('detail', String(detail)),
      responseType: 'blob',
    });
  }

  private params(f: CashierExceptionsFilter): HttpParams {
    let p = new HttpParams().set('fromDate', f.fromDate).set('toDate', f.toDate);
    if (f.branchUid) p = p.set('branchUid', f.branchUid);
    if (f.cashierUid) p = p.set('cashierUid', f.cashierUid);
    return p;
  }
}
