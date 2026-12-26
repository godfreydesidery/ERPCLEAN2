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

  pdf(companyId: string, kind: LabelKind, items: { productUid: string; copies: number }[]): Observable<Blob> {
    return this.http.post(`${this.base}/pdf`, { companyId, kind, items }, { responseType: 'blob' });
  }
}
