import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../../core/api/api-response.model';
import { SILENT_ERROR, SKIP_UNWRAP } from '../../../../core/api/http-context.tokens';
import { environment } from '../../../../../environments/environment';
import { OfferReport, PromotionDto, SaveOfferRequest } from './offer.model';

/** Offers API (ADR-0086). Writes are SILENT_ERROR: the form shows the server's sentence. */
@Injectable({ providedIn: 'root' })
export class OfferService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/pricing-rules/promotions`;

  list(companyId: string, page = 0, size = 20): Observable<{ rows: PromotionDto[]; meta: PageMeta }> {
    const params = new HttpParams().set('companyId', companyId).set('page', page).set('size', size)
      .append('sort', 'status,asc').append('sort', 'effectiveTo,desc'); // running offers first
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http.get<ApiResponse<PromotionDto[]>>(this.base, { params, context }).pipe(
      map((env) => ({
        rows: env.data ?? [],
        meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
      })),
    );
  }

  get(uid: string): Observable<PromotionDto> {
    return this.http.get<PromotionDto>(`${this.base}/uid/${uid}`);
  }

  create(request: SaveOfferRequest): Observable<PromotionDto> {
    return this.http.post<PromotionDto>(this.base, request, silent());
  }

  update(uid: string, request: SaveOfferRequest): Observable<PromotionDto> {
    return this.http.put<PromotionDto>(`${this.base}/uid/${uid}`, request, silent());
  }

  stop(uid: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/uid/${uid}`);
  }

  report(filter: { companyId: string; fromDate: string; toDate: string; branchUid?: string }): Observable<OfferReport> {
    let params = new HttpParams()
      .set('companyId', filter.companyId)
      .set('fromDate', filter.fromDate)
      .set('toDate', filter.toDate);
    if (filter.branchUid) params = params.set('branchUid', filter.branchUid);
    return this.http.get<OfferReport>(`${environment.apiBaseUrl}/reports/offers`, { params });
  }
}

function silent(): { context: HttpContext } {
  return { context: new HttpContext().set(SILENT_ERROR, true) };
}
