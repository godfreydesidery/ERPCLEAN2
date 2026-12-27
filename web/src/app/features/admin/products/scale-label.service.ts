import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { ScaleLayout, ScaleValueKind } from './scale-label.util';

export interface ScaleLabelDetails extends ScaleLayout {
  name: string;
  valueKind: ScaleValueKind;
  itemMatch: 'BARCODE' | 'PRODUCT_CODE';
  checkDigitMode: string | null;
  /** Lower is tried first. */
  priority: number;
}

export interface ScaleLabel extends ScaleLabelDetails {
  id: string;
  uid: string;
  companyId: string;
  code: string;
}

/** Scale labels: barcodes that carry a weight or a price (#494). The list holds active ones only. */
@Injectable({ providedIn: 'root' })
export class ScaleLabelService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/products/symbology-rules`;

  list(companyId: string): Observable<ScaleLabel[]> {
    return this.http.get<ScaleLabel[]>(this.base, { params: { companyId } });
  }

  create(request: ScaleLabelDetails & { companyUid: string; code: string }): Observable<ScaleLabel> {
    return this.http.post<ScaleLabel>(this.base, request);
  }

  update(uid: string, request: ScaleLabelDetails): Observable<ScaleLabel> {
    return this.http.put<ScaleLabel>(`${this.base}/uid/${uid}`, request);
  }

  archive(uid: string): Observable<void> {
    return this.http.delete<void>(`${this.base}/uid/${uid}`);
  }
}
