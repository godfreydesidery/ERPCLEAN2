import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import {
  DueTenant,
  PlanCatalogue,
  PriceChange,
  SubscriptionInvoice,
  SubscriptionOverview,
  SubscriptionPrice,
  UpgradeRequest,
  RecordPaymentRequest,
  SaveSubscriptionRequest,
  TenantSubscription,
} from './subscription.model';

/** Platform-operator API client for tenant subscriptions (ADR-0069). Typed to the unwrapped DTOs. */
@Injectable({ providedIn: 'root' })
export class SubscriptionService {
  private readonly http = inject(HttpClient);
  private readonly api = environment.apiBaseUrl;

  catalogue(): Observable<PlanCatalogue> {
    return this.http.get<PlanCatalogue>(`${this.api}/subscription-plans`);
  }

  get(orgUid: string): Observable<TenantSubscription> {
    return this.http.get<TenantSubscription>(`${this.api}/organisations/uid/${orgUid}/subscription`);
  }

  /** Creates the subscription when there is none ("assign plan"), otherwise updates it. */
  save(orgUid: string, request: SaveSubscriptionRequest): Observable<TenantSubscription> {
    return this.http.put<TenantSubscription>(
      `${this.api}/organisations/uid/${orgUid}/subscription`,
      request,
    );
  }

  recordPayment(orgUid: string, request: RecordPaymentRequest): Observable<TenantSubscription> {
    return this.http.post<TenantSubscription>(
      `${this.api}/organisations/uid/${orgUid}/subscription/payments`,
      request,
    );
  }

  // ── Price list ──

  prices(): Observable<SubscriptionPrice[]> {
    return this.http.get<SubscriptionPrice[]>(`${this.api}/subscription-prices`);
  }

  /** Saves the changed rows only; a null amount removes that price. Returns the full list. */
  savePrices(prices: PriceChange[]): Observable<SubscriptionPrice[]> {
    return this.http.put<SubscriptionPrice[]>(`${this.api}/subscription-prices`, { prices });
  }

  // ── Invoices ──

  /** periodEnd is only needed (and only sent) for a CUSTOM billing cycle. */
  issueInvoice(orgUid: string, periodEnd?: string): Observable<SubscriptionInvoice> {
    return this.http.post<SubscriptionInvoice>(
      `${this.api}/organisations/uid/${orgUid}/subscription/invoices`,
      periodEnd ? { periodEnd } : {},
    );
  }

  invoice(uid: string): Observable<SubscriptionInvoice> {
    return this.http.get<SubscriptionInvoice>(`${this.api}/subscription-invoices/uid/${uid}`);
  }

  voidInvoice(uid: string, reason: string): Observable<SubscriptionInvoice> {
    return this.http.post<SubscriptionInvoice>(
      `${this.api}/subscription-invoices/uid/${uid}/void`,
      { reason },
    );
  }

  // ── Subscriptions desk ──

  due(days: number): Observable<DueTenant[]> {
    return this.http.get<DueTenant[]>(`${this.api}/subscriptions/due`, { params: { days } });
  }

  overview(): Observable<SubscriptionOverview> {
    return this.http.get<SubscriptionOverview>(`${this.api}/subscriptions/overview`);
  }

  upgradeRequests(openOnly: boolean): Observable<UpgradeRequest[]> {
    return this.http.get<UpgradeRequest[]>(`${this.api}/subscriptions/upgrade-requests`, {
      params: { openOnly },
    });
  }

  handleUpgradeRequest(
    uid: string,
    status: 'DONE' | 'DECLINED',
    note: string | null,
  ): Observable<UpgradeRequest> {
    return this.http.put<UpgradeRequest>(`${this.api}/subscriptions/upgrade-requests/uid/${uid}`, {
      status,
      ...(note ? { note } : {}),
    });
  }
}
