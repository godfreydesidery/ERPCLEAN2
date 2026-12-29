import { DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import {
  CAP_LABELS,
  CapUsage,
  MySubscription,
  SmsCredit,
  SubscriptionInvoice,
  stageLabel,
  stageTagClass,
} from '../platform/subscription.model';
import { BillingEmailFormComponent } from '../platform/billing-email-form.component';
import { SubscriptionInvoiceComponent } from '../platform/subscription-invoice.component';
import { MySubscriptionService } from './my-subscription.service';
import { UPGRADE_SENT_MESSAGE, upgradeErrorMessage } from './upgrade-request';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';

/**
 * Tenant administrator's own subscription (ADR-0075): plan, status, usage against limits, modules
 * included and not, invoices, payments, and a Request upgrade form. Needs COMPANY.MANAGE (route
 * guard == backend). Server error strings are shown as given.
 */
@Component({
  selector: 'app-my-subscription',
  imports: [EnumLabelPipe, AppDatePipe, FormsModule, DecimalPipe, SubscriptionInvoiceComponent, BillingEmailFormComponent],
  templateUrl: './my-subscription.component.html',
  styleUrl: '../platform/tenant-list.component.scss',
})
export class MySubscriptionComponent implements OnInit {
  private readonly service = inject(MySubscriptionService);

  readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  readonly sub = signal<MySubscription | null>(null);
  /** Prepaid SMS; null while loading or when it could not be read. */
  readonly smsCredit = signal<SmsCredit | null>(null);
  readonly smsFailed = signal(false);
  readonly showSms = computed(
    () => (this.sub()?.smsBundles.length ?? 0) > 0 || (this.smsCredit()?.balance ?? 0) !== 0,
  );
  readonly viewedInvoice = signal<SubscriptionInvoice | null>(null);

  readonly saveBillingEmail = (email: string | null): Observable<void> => this.service.setBillingEmail(email);
  readonly fetchPdf = (uid: string): Observable<Blob> => this.service.invoicePdf(uid);

  readonly stageLabel = stageLabel;
  readonly stageTagClass = stageTagClass;
  readonly sentMessage = UPGRADE_SENT_MESSAGE;

  // ── Request upgrade ──
  readonly moduleCode = signal('');
  readonly note = signal('');
  readonly sending = signal(false);
  readonly requestError = signal<string | null>(null);
  readonly requestOk = signal(false);

  readonly hasPlan = computed(() => this.sub()?.planCode != null);
  readonly requestOpen = computed(() => this.sub()?.upgradeRequestOpen === true || this.requestOk());

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.state.set('loading');
    this.service.get().subscribe({
      next: (s) => {
        this.sub.set(s);
        this.state.set('ready');
      },
      error: () => this.state.set('error'),
    });
    this.loadSms();
  }

  loadSms(): void {
    this.smsFailed.set(false);
    this.service.smsCredit().subscribe({
      next: (c) => this.smsCredit.set(c),
      error: () => this.smsFailed.set(true),
    });
  }

  capLabel(c: CapUsage): string {
    return CAP_LABELS[c.resource] ?? c.resource;
  }

  /** "3 of 5", "3 (no limit)". */
  usage(c: CapUsage): string {
    return c.effectiveLimit === null ? `${c.inUse} (no limit)` : `${c.inUse} of ${c.effectiveLimit}`;
  }

  atLimit(c: CapUsage): boolean {
    return c.effectiveLimit !== null && c.inUse >= c.effectiveLimit;
  }

  requestUpgrade(): void {
    if (this.sending() || this.requestOpen()) return;
    this.sending.set(true);
    this.requestError.set(null);
    this.service.requestUpgrade(this.moduleCode() || null, this.note().trim() || null).subscribe({
      next: () => {
        this.sending.set(false);
        this.requestOk.set(true);
      },
      error: (err) => {
        this.sending.set(false);
        this.requestError.set(upgradeErrorMessage(err));
        if ((err as { status?: number })?.status === 409) this.requestOk.set(true);
      },
    });
  }
}
