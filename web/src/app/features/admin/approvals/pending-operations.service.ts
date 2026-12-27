import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { ApiResponse, PageMeta } from '../../../core/api/api-response.model';
import { SILENT_ERROR, SKIP_UNWRAP } from '../../../core/api/http-context.tokens';
import { PendingOperationDto, PendingOperationStatus, PendingOperationType } from './models/pending-operation.model';

export interface PendingOperationPage {
  rows: PendingOperationDto[];
  meta: PageMeta;
}

/** Payments and journals that wait for approval before they are posted (ADR-0084 B-1). */
@Injectable({ providedIn: 'root' })
export class PendingOperationsService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/pending-operations`;
  private readonly silent = new HttpContext().set(SILENT_ERROR, true);

  /** Would the server refuse to post this directly? */
  isRequired(documentType: PendingOperationType, amount: number, branchUid?: string): Observable<boolean> {
    let params = new HttpParams().set('documentType', documentType).set('amount', String(amount));
    if (branchUid) params = params.set('branchUid', branchUid);
    return this.http
      .get<{ required: boolean }>(`${this.base}/required`, { params, context: this.silent })
      .pipe(map((r) => r.required));
  }

  /** `payload` is the body of the normal endpoint, unchanged. */
  submit(documentType: PendingOperationType, payload: object): Observable<PendingOperationDto> {
    return this.http.post<PendingOperationDto>(this.base, { documentType, payload }, { context: this.silent });
  }

  list(
    companyId: string,
    filter: { status?: PendingOperationStatus | ''; documentType?: PendingOperationType | '' },
    page = 0,
    size = 20,
  ): Observable<PendingOperationPage> {
    let params = new HttpParams().set('companyId', companyId).set('page', String(page)).set('size', String(size));
    if (filter.status) params = params.set('status', filter.status);
    if (filter.documentType) params = params.set('documentType', filter.documentType);
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http.get<ApiResponse<PendingOperationDto[]>>(this.base, { params, context }).pipe(
      map((env) => ({
        rows: env.data ?? [],
        meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
      })),
    );
  }

  get(uid: string): Observable<PendingOperationDto> {
    return this.http.get<PendingOperationDto>(`${this.base}/uid/${uid}`);
  }

  post(uid: string): Observable<PendingOperationDto> {
    return this.http.post<PendingOperationDto>(`${this.base}/uid/${uid}/post`, {}, { context: this.silent });
  }

  cancel(uid: string): Observable<PendingOperationDto> {
    return this.http.post<PendingOperationDto>(`${this.base}/uid/${uid}/cancel`, {}, { context: this.silent });
  }
}
