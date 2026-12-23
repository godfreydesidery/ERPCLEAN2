import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { BranchComparisonDto, CashForecastDto } from './models/planning.model';
import { ExportFormat } from './models/reporting.model';

/**
 * Owner planning reports API client (G-60): branch P&L comparison, forward cash forecast and the
 * monthly management-accounts pack. Reads return the DTO (the interceptor unwraps the envelope);
 * exports are blobs.
 */
@Injectable({ providedIn: 'root' })
export class PlanningReportsService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/reports/planning`;

  branchComparison(companyId: string, fromDate: string, toDate: string): Observable<BranchComparisonDto> {
    const params = new HttpParams()
      .set('companyId', companyId)
      .set('fromDate', fromDate)
      .set('toDate', toDate);
    return this.http.get<BranchComparisonDto>(`${this.base}/branch-comparison`, { params });
  }

  exportBranchComparison(
    companyId: string,
    fromDate: string,
    toDate: string,
    format: ExportFormat,
  ): Observable<Blob> {
    const params = new HttpParams()
      .set('companyId', companyId)
      .set('fromDate', fromDate)
      .set('toDate', toDate)
      .set('format', format);
    return this.http.get(`${this.base}/branch-comparison/export`, { params, responseType: 'blob' });
  }

  cashForecast(companyId: string, weeks: number, branchUid?: string | null): Observable<CashForecastDto> {
    let params = new HttpParams().set('companyId', companyId).set('weeks', String(weeks));
    if (branchUid) params = params.set('branchUid', branchUid);
    return this.http.get<CashForecastDto>(`${this.base}/cash-forecast`, { params });
  }

  exportCashForecast(
    companyId: string,
    weeks: number,
    format: ExportFormat,
    branchUid?: string | null,
  ): Observable<Blob> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('weeks', String(weeks))
      .set('format', format);
    if (branchUid) params = params.set('branchUid', branchUid);
    return this.http.get(`${this.base}/cash-forecast/export`, { params, responseType: 'blob' });
  }

  exportManagementPack(
    companyId: string,
    year: number,
    month: number,
    format: ExportFormat,
    branchUid?: string | null,
  ): Observable<Blob> {
    let params = new HttpParams()
      .set('companyId', companyId)
      .set('year', String(year))
      .set('month', String(month))
      .set('format', format);
    if (branchUid) params = params.set('branchUid', branchUid);
    return this.http.get(`${this.base}/management-pack/export`, { params, responseType: 'blob' });
  }
}
