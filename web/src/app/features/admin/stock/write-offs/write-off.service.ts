import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../../core/api/api-response.model';
import { SKIP_UNWRAP } from '../../../../core/api/http-context.tokens';
import { environment } from '../../../../../environments/environment';
import {
  WriteOffClaimRequest,
  WriteOffDto,
  WriteOffFilter,
  WriteOffRequest,
  WriteOffSummaryRow,
} from './write-off.model';

export interface WriteOffPage {
  rows: WriteOffDto[];
  meta: PageMeta;
}

@Injectable({ providedIn: 'root' })
export class WriteOffService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/stock-write-offs`;

  list(filter: WriteOffFilter, page = 0, size = 20): Observable<WriteOffPage> {
    let params = new HttpParams().set('page', String(page)).set('size', String(size));
    for (const [key, value] of Object.entries(filter)) {
      if (value) params = params.set(key, value);
    }
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http.get<ApiResponse<WriteOffDto[]>>(this.base, { params, context }).pipe(
      map((env) => ({
        rows: env.data ?? [],
        meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
      })),
    );
  }

  summary(from: string, to: string): Observable<WriteOffSummaryRow[]> {
    let params = new HttpParams();
    if (from) params = params.set('from', from);
    if (to) params = params.set('to', to);
    return this.http.get<WriteOffSummaryRow[]>(`${this.base}/summary`, { params });
  }

  getByUid(uid: string): Observable<WriteOffDto> {
    return this.http.get<WriteOffDto>(`${this.base}/uid/${uid}`);
  }

  create(request: WriteOffRequest): Observable<WriteOffDto> {
    return this.http.post<WriteOffDto>(this.base, request);
  }

  update(uid: string, request: WriteOffRequest): Observable<WriteOffDto> {
    return this.http.put<WriteOffDto>(`${this.base}/uid/${uid}`, request);
  }

  submit(uid: string): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/uid/${uid}/submit`, {});
  }

  cancel(uid: string): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/uid/${uid}/cancel`, {});
  }

  approve(uid: string, note: string | null): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/uid/${uid}/approve`, { note });
  }

  reject(uid: string, note: string | null): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/uid/${uid}/reject`, { note });
  }

  claim(uid: string, request: WriteOffClaimRequest): Observable<unknown> {
    return this.http.put<unknown>(`${this.base}/uid/${uid}/claim`, request);
  }
}
