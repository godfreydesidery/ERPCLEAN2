import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { ApiResponse, PageMeta } from '../../../../core/api/api-response.model';
import { SILENT_ERROR, SKIP_UNWRAP } from '../../../../core/api/http-context.tokens';
import { environment } from '../../../../../environments/environment';

/** Points and gift vouchers (ADR-0086, second part). Field names equal the contract. */

export interface RewardsSettings {
  companyUid: string;
  pointsEnabled: boolean;
  spendPerPoint: number;
  pointValue: number;
  minPointsToUse: number;
  pointsExpiryMonths: number;
  vouchersEnabled: boolean;
  voucherExpiryMonths: number;
  refundToVoucher: boolean;
}

export type PointsEntryType = 'EARNED' | 'USED' | 'TAKEN_BACK' | 'GIVEN_BACK' | 'EXPIRED' | 'ADJUSTED';

export interface PointsEntry {
  uid: string;
  entryType: PointsEntryType;
  points: number;
  amount: number | null;
  currency: string | null;
  invoiceUid: string | null;
  reason: string | null;
  createdAt: string;
}

export interface CustomerPoints {
  customerUid: string;
  points: number;
  pointsValue: number;
  entries: PointsEntry[];
}

export type VoucherStatus = 'ACTIVE' | 'USED' | 'EXPIRED' | 'CANCELLED';

export interface VoucherRow {
  uid: string;
  last4: string;
  kind: 'GIFT' | 'REFUND';
  customerName: string | null;
  initialAmount: number;
  balance: number;
  currency: string;
  expiresOn: string;
  status: VoucherStatus;
  createdAt: string;
  /** Only in the answer to a cancel: money to hand back. */
  cashRefundAmount?: number | null;
}

/** Writes are SILENT_ERROR: the screen shows the server's sentence. */
@Injectable({ providedIn: 'root' })
export class RewardsService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiBaseUrl}/customer-rewards`;
  private readonly vouchersBase = `${environment.apiBaseUrl}/sales-vouchers`;

  settings(companyUid: string): Observable<RewardsSettings> {
    return this.http.get<RewardsSettings>(`${this.base}/settings`, {
      params: new HttpParams().set('companyUid', companyUid),
    });
  }

  saveSettings(settings: RewardsSettings): Observable<RewardsSettings> {
    const params = new HttpParams().set('companyUid', settings.companyUid);
    return this.http.put<RewardsSettings>(`${this.base}/settings`, settings, { params, ...silent() });
  }

  points(customerUid: string): Observable<CustomerPoints> {
    return this.http.get<CustomerPoints>(`${this.base}/customers/uid/${customerUid}/points`, silent());
  }

  adjustPoints(customerUid: string, points: number, reason: string): Observable<unknown> {
    return this.http.post<unknown>(`${this.base}/customers/uid/${customerUid}/points`, { points, reason }, silent());
  }

  vouchers(filter: {
    companyId: string;
    status?: VoucherStatus | '';
    q?: string;
    page?: number;
    size?: number;
  }): Observable<{ rows: VoucherRow[]; meta: PageMeta }> {
    const page = filter.page ?? 0;
    const size = filter.size ?? 20;
    let params = new HttpParams().set('companyId', filter.companyId).set('page', page).set('size', size);
    if (filter.status) params = params.set('status', filter.status);
    if (filter.q) params = params.set('q', filter.q);
    const context = new HttpContext().set(SKIP_UNWRAP, true);
    return this.http.get<ApiResponse<VoucherRow[]>>(this.vouchersBase, { params, context }).pipe(
      map((env) => ({
        rows: env.data ?? [],
        meta: env.meta ?? { page, size, totalElements: env.data?.length ?? 0, totalPages: 1, hasNext: false },
      })),
    );
  }

  cancelVoucher(uid: string, reason: string): Observable<VoucherRow> {
    return this.http.post<VoucherRow>(`${this.vouchersBase}/uid/${uid}/cancel`, { reason }, silent());
  }
}

function silent(): { context: HttpContext } {
  return { context: new HttpContext().set(SILENT_ERROR, true) };
}
