import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../core/api/api-response.model';
import { SKIP_UNWRAP } from '../../../core/api/http-context.tokens';
import { environment } from '../../../../environments/environment';
import {
  KitchenBatchDto,
  KitchenBatchPreviewDto,
  MakeKitchenBatchRequest,
} from './models/kitchen-batch.model';

export interface KitchenBatchFilter {
  branchUid: string;
  from: string;
  to: string;
}

@Injectable({ providedIn: 'root' })
export class KitchenBatchService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/kitchen/batches`;

  list(
    filter: KitchenBatchFilter,
    page = 0,
    size = 20,
  ): Observable<{ rows: KitchenBatchDto[]; meta: PageMeta }> {
    let params = new HttpParams().set('from', filter.from).set('to', filter.to);
    params = params.set('page', String(page)).set('size', String(size));
    if (filter.branchUid) params = params.set('branchUid', filter.branchUid);
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http.get<ApiResponse<KitchenBatchDto[]>>(this.base, { params, context }).pipe(
      map((env) => ({
        rows: env.data ?? [],
        meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
      })),
    );
  }

  get(uid: string): Observable<KitchenBatchDto> {
    return this.http.get<KitchenBatchDto>(`${this.base}/uid/${uid}`);
  }

  /** What the recipe needs for this many, with what is in stock. */
  preview(productUid: string, quantity: number, branchUid: string): Observable<KitchenBatchPreviewDto> {
    let params = new HttpParams().set('productUid', productUid).set('quantity', String(quantity));
    if (branchUid) params = params.set('branchUid', branchUid);
    return this.http.get<KitchenBatchPreviewDto>(`${this.base}/preview`, { params });
  }

  make(request: MakeKitchenBatchRequest): Observable<KitchenBatchDto> {
    return this.http.post<KitchenBatchDto>(this.base, request);
  }

  reverse(uid: string, reason: string): Observable<KitchenBatchDto> {
    return this.http.post<KitchenBatchDto>(`${this.base}/uid/${uid}/reverse`, { reason });
  }
}
