import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import { MySubscription, SmsCredit, SubscriptionInvoice } from '../platform/subscription.model';

/** Tenant-administrator API client for the caller's own subscription (COMPANY.MANAGE). */
@Injectable({ providedIn: 'root' })
export class MySubscriptionService {
  private readonly http = inject(HttpClient);
  private readonly api = environment.apiBaseUrl;

  get(): Observable<MySubscription> {
    return this.http.get<MySubscription>(`${this.api}/my-subscription`);
  }

  /** Prepaid SMS messages left (ADR-0090). */
  smsCredit(): Observable<SmsCredit> {
    return this.http.get<SmsCredit>(`${this.api}/my-subscription/sms-credit`);
  }

  invoice(uid: string): Observable<SubscriptionInvoice> {
    return this.http.get<SubscriptionInvoice>(`${this.api}/my-subscription/invoices/uid/${uid}`);
  }

  invoicePdf(uid: string): Observable<Blob> {
    return this.http.get(`${this.api}/my-subscription/invoices/uid/${uid}/pdf`, { responseType: 'blob' });
  }

  /** Where the tenant's invoices are emailed; null = its administrators. */
  setBillingEmail(billingEmail: string | null): Observable<void> {
    return this.http.put<void>(`${this.api}/my-subscription/billing-email`, { billingEmail });
  }

  /** 204. 409 when a request is already open. */
  requestUpgrade(moduleCode: string | null, note: string | null): Observable<void> {
    return this.http.post<void>(`${this.api}/my-subscription/upgrade-requests`, {
      ...(moduleCode ? { moduleCode } : {}),
      ...(note ? { note } : {}),
    });
  }
}
