import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../../environments/environment';
import { ExportFormat } from '../../reporting/models/reporting.model';
import {
  BackorderReportDto,
  DeliveredNotInvoicedDto,
  FulfilmentFilter,
} from './fulfilment-report.model';

/**
 * Order-fulfilment lists API client (read-only).
 *
 *   GET /api/v1/reports/sales-fulfilment/delivered-not-invoiced[/export]  SALES.DELIVERY.VIEW
 *   GET /api/v1/reports/sales-fulfilment/backorders[/export]              SALES.ORDER.VIEW
 *
 * Company and branch scope come from the JWT + X-Branch-Uid; `branchUid` narrows within it.
 * Exports additionally need REPORT.EXPORT.
 */
@Injectable({ providedIn: 'root' })
export class FulfilmentReportService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/reports/sales-fulfilment`;

  deliveredNotInvoiced(f: FulfilmentFilter): Observable<DeliveredNotInvoicedDto> {
    return this.http.get<DeliveredNotInvoicedDto>(`${this.base}/delivered-not-invoiced`, {
      params: this.params(f),
    });
  }

  exportDeliveredNotInvoiced(f: FulfilmentFilter, format: ExportFormat): Observable<Blob> {
    return this.http.get(`${this.base}/delivered-not-invoiced/export`, {
      params: this.params(f).set('format', format),
      responseType: 'blob',
    });
  }

  backorders(f: FulfilmentFilter): Observable<BackorderReportDto> {
    return this.http.get<BackorderReportDto>(`${this.base}/backorders`, { params: this.params(f) });
  }

  exportBackorders(f: FulfilmentFilter, format: ExportFormat): Observable<Blob> {
    return this.http.get(`${this.base}/backorders/export`, {
      params: this.params(f).set('format', format),
      responseType: 'blob',
    });
  }

  protected params(f: FulfilmentFilter): HttpParams {
    let p = new HttpParams();
    const values: Record<string, string | null | undefined> = {
      fromDate: f.fromDate,
      toDate: f.toDate,
      branchUid: f.branchUid,
      customerUid: f.customerUid,
    };
    for (const [key, value] of Object.entries(values)) {
      if (value) p = p.set(key, value);
    }
    return p;
  }
}
