import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';

export type LabelKind = 'SHELF' | 'BARCODE';

/** What would be printed for one product. Null price or barcode = the product has none. */
export interface LabelRow {
  productId: string;
  productUid: string;
  code: string;
  name: string;
  unit: string;
  price: string | null;
  barcode: string | null;
}

/** Shelf and barcode label sheets (#493). */
@Injectable({ providedIn: 'root' })
export class ProductLabelsService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/product-labels`;

  rows(companyId: string, productIds: string[]): Observable<LabelRow[]> {
    let params = new HttpParams().set('companyId', companyId);
    for (const id of productIds) params = params.append('productId', id);
    return this.http.get<LabelRow[]>(`${this.base}/rows`, { params });
  }

  /**
   * Products whose selling price at the active branch changed on or after `since` (yyyy-mm-dd).
   * `nextAfterId` fetches the rest; null when there are no more.
   */
  changedSince(companyId: string, since: string, afterId: string | null, limit: number):
      Observable<{ productIds: string[]; nextAfterId: string | null }> {
    let params = new HttpParams().set('companyId', companyId).set('since', since).set('limit', limit);
    if (afterId) params = params.set('afterId', afterId);
    return this.http.get<{ productIds: string[]; nextAfterId: string | null }>(
      `${environment.apiBaseUrl}/product-prices/changed`, { params });
  }

  pdf(companyId: string, kind: LabelKind, items: { productUid: string; copies: number }[]): Observable<Blob> {
    return this.http.post(`${this.base}/pdf`, { companyId, kind, items }, { responseType: 'blob' });
  }
}
