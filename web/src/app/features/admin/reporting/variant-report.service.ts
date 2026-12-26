import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { ExportFormat } from './models/reporting.model';
import { VariantReportDto, VariantReportFilter } from './models/variant-report.model';

/**
 * Stock and Sales by Variant API client.
 *
 *   GET /api/v1/reports/variants[/export]   — STOCK.VIEW or SALES.INVOICE.VIEW (+ REPORT.EXPORT)
 *
 * Company scope comes from the JWT; a blank filter is omitted, never sent as "".
 */
@Injectable({ providedIn: 'root' })
export class VariantReportService {
  private readonly http = inject(HttpClient);
  private readonly url = `${environment.apiBaseUrl}/reports/variants`;

  report(filter: VariantReportFilter): Observable<VariantReportDto> {
    return this.http.get<VariantReportDto>(this.url, { params: this.params(filter) });
  }

  export(filter: VariantReportFilter, format: ExportFormat): Observable<Blob> {
    return this.http.get(`${this.url}/export`, {
      params: this.params(filter).set('format', format),
      responseType: 'blob',
    });
  }

  private params(filter: VariantReportFilter): HttpParams {
    let p = new HttpParams();
    for (const [key, value] of Object.entries(filter)) {
      if (value) p = p.set(key, value);
    }
    return p;
  }
}
