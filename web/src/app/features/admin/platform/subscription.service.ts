import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../../environments/environment';
import {
  BillingEmail,
  DueTenant,
  IssueOneOffInvoiceRequest,
  IssueSmsInvoiceRequest,
  PaymentMethod,
  PlanCatalogue,
  PriceChange,
  SubscriptionInvoice,
  SubscriptionOverview,
  SubscriptionPrice,
  UpgradeRequest,
  RecordPaymentRequest,
  SavePaymentMethodRequest,
  SaveSmsBundleRequest,
  SaveSubscriptionRequest,
  SmsBundle,
  SmsCredit,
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

  /** Only a payment on a one-off or SMS invoice can be cancelled. */
  cancelPayment(orgUid: string, paymentUid: string, reason: string): Observable<TenantSubscription> {
    return this.http.post<TenantSubscription>(
      `${this.api}/organisations/uid/${orgUid}/subscription/payments/uid/${paymentUid}/cancel`,
      { reason },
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

  /** An invoice with your own lines, such as setup, training or devices. */
  issueOneOffInvoice(orgUid: string, request: IssueOneOffInvoiceRequest): Observable<SubscriptionInvoice> {
    return this.http.post<SubscriptionInvoice>(
      `${this.api}/organisations/uid/${orgUid}/subscription/one-off-invoices`,
      request,
    );
  }

  /** Every tenant's unpaid one-off and SMS invoices, longest overdue first. */
  unpaidOneOff(): Observable<SubscriptionInvoice[]> {
    return this.http.get<SubscriptionInvoice[]>(`${this.api}/subscription-invoices/unpaid-one-off`);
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

  invoicePdf(uid: string): Observable<Blob> {
    return this.http.get(`${this.api}/subscription-invoices/uid/${uid}/pdf`, { responseType: 'blob' });
  }

  // ── Emails and payment details (ADR-0089) ──

  /** 202: it is sent in the background; billingEmails() shows the result. */
  emailInvoice(uid: string): Observable<void> {
    return this.http.post<void>(`${this.api}/subscription-invoices/uid/${uid}/emails`, null);
  }

  emailPayment(orgUid: string, paymentUid: string): Observable<void> {
    return this.http.post<void>(
      `${this.api}/organisations/uid/${orgUid}/subscription/payments/uid/${paymentUid}/emails`,
      null,
    );
  }

  billingEmails(orgUid: string): Observable<BillingEmail[]> {
    return this.http.get<BillingEmail[]>(`${this.api}/organisations/uid/${orgUid}/subscription/emails`);
  }

  setBillingEmail(orgUid: string, billingEmail: string | null): Observable<void> {
    return this.http.put<void>(`${this.api}/organisations/uid/${orgUid}/subscription/billing-email`, {
      billingEmail,
    });
  }

  paymentMethods(): Observable<PaymentMethod[]> {
    return this.http.get<PaymentMethod[]>(`${this.api}/subscription-payment-methods`);
  }

  /** Adds when uid is null, otherwise changes that one. */
  savePaymentMethod(uid: string | null, request: SavePaymentMethodRequest): Observable<PaymentMethod> {
    const url = `${this.api}/subscription-payment-methods`;
    return uid
      ? this.http.put<PaymentMethod>(`${url}/uid/${uid}`, request)
      : this.http.post<PaymentMethod>(url, request);
  }

  // ── Prepaid SMS (ADR-0090) ──

  /** On sale or not, smallest first. */
  smsBundles(): Observable<SmsBundle[]> {
    return this.http.get<SmsBundle[]>(`${this.api}/subscription-sms-bundles`);
  }

  /** Adds when uid is null, otherwise changes that one. */
  saveSmsBundle(uid: string | null, request: SaveSmsBundleRequest): Observable<SmsBundle> {
    const url = `${this.api}/subscription-sms-bundles`;
    return uid
      ? this.http.put<SmsBundle>(`${url}/uid/${uid}`, request)
      : this.http.post<SmsBundle>(url, request);
  }

  issueSmsInvoice(orgUid: string, request: IssueSmsInvoiceRequest): Observable<SubscriptionInvoice> {
    return this.http.post<SubscriptionInvoice>(
      `${this.api}/organisations/uid/${orgUid}/subscription/sms-invoices`,
      request,
    );
  }

  smsCredit(orgUid: string): Observable<SmsCredit> {
    return this.http.get<SmsCredit>(this.smsCreditUrl(orgUid));
  }

  /** A number below zero takes messages away. */
  adjustSmsCredit(orgUid: string, messages: number, reason: string): Observable<SmsCredit> {
    return this.http.post<SmsCredit>(`${this.smsCreditUrl(orgUid)}/adjustments`, { messages, reason });
  }

  private smsCreditUrl(orgUid: string): string {
    return `${this.api}/platform/notification-sending/SMS/tenants/uid/${orgUid}/credit`;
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
