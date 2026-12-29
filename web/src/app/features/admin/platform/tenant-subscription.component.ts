import { Component, OnInit, WritableSignal, computed, inject, input, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable, forkJoin } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import {
  BILLING_CYCLES,
  BillingCycle,
  CAP_LABELS,
  CapResource,
  PlanCatalogue,
  PlanCode,
  PlanDefinition,
  RecordPaymentRequest,
  SaveSubscriptionRequest,
  SubscriptionInvoice,
  SubscriptionPayment,
  TenantSubscription,
  addCycle,
  localToday,
  stageLabel,
  stageTagClass,
  toNumber,
} from './subscription.model';
import { SubscriptionService } from './subscription.service';
import { SubscriptionInvoiceComponent } from './subscription-invoice.component';
import { BillingEmailFormComponent } from './billing-email-form.component';
import { BillingEmailsComponent } from './billing-emails.component';
import { OneOffInvoiceFormComponent } from './one-off-invoice-form.component';
import { SmsCreditComponent } from './sms-credit.component';
import { SmsInvoiceFormComponent } from './sms-invoice-form.component';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';

const CAP_ORDER: CapResource[] = ['USERS', 'BRANCHES', 'TILLS', 'COMPANIES', 'PRODUCTS'];

/**
 * Platform console: one tenant's subscription (ADR-0069). Reading needs ORG.CREATE (the route
 * guard); assigning a plan and recording a payment need ORG.SUSPEND. Server error strings are
 * shown as given.
 */
@Component({
  selector: 'app-tenant-subscription',
  imports: [EnumLabelPipe, AppDatePipe, FormsModule, DecimalPipe, RouterLink, SubscriptionInvoiceComponent,
    BillingEmailFormComponent, BillingEmailsComponent, OneOffInvoiceFormComponent, SmsInvoiceFormComponent,
    SmsCreditComponent, ModalComponent],
  templateUrl: './tenant-subscription.component.html',
  styleUrl: './tenant-list.component.scss',
})
export class TenantSubscriptionComponent implements OnInit {
  private readonly service = inject(SubscriptionService);
  private readonly session = inject(SessionStore);

  /** The organisation uid from the route (:uid). */
  readonly uid = input.required<string>();

  readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  readonly subscription = signal<TenantSubscription | null>(null);
  readonly catalogue = signal<PlanCatalogue>({ plans: [], addOns: [] });
  readonly canEdit = computed(() => this.session.hasPermission('ORG.SUSPEND'));

  readonly cycles = BILLING_CYCLES;
  readonly capLabels = CAP_LABELS;
  readonly toNumber = toNumber;
  readonly stageLabel = stageLabel;
  readonly stageTagClass = stageTagClass;

  // ── Plan form ──
  readonly planCode = signal<PlanCode | ''>('');
  readonly addOnRestaurant = signal(false);
  readonly addOnOrbixHq = signal(false);
  /** ADR-0074: sold only on top of OrbixHQ, so it is cleared and disabled while OrbixHQ is off. */
  readonly addOnMobilePos = signal(false);
  readonly billingCycle = signal<BillingCycle>('MONTHLY');
  readonly trialEndsOn = signal('');
  readonly paidUntil = signal('');
  readonly graceDays = signal<number | null>(7);
  readonly readOnlyDays = signal<number | null>(7);
  readonly notes = signal('');
  readonly overrides: Record<CapResource, WritableSignal<number | null>> = {
    USERS: signal<number | null>(null),
    BRANCHES: signal<number | null>(null),
    TILLS: signal<number | null>(null),
    COMPANIES: signal<number | null>(null),
    PRODUCTS: signal<number | null>(null),
  };
  /** Negotiated price per period excluding VAT (replaces the price list). Both or neither. */
  readonly contractAmount = signal<number | null>(null);
  readonly contractCurrency = signal('');
  readonly planSubmitted = signal(false);
  readonly saving = signal(false);
  readonly saveError = signal<string | null>(null);
  readonly saveOk = signal(false);

  // ── Payment form ──
  readonly payAmount = signal<number | null>(null);
  readonly payCurrency = signal('TZS');
  readonly payPaidOn = signal(localToday());
  readonly payPaidUntil = signal('');
  readonly payReference = signal('');
  readonly payNote = signal('');
  readonly paySubmitted = signal(false);
  readonly paying = signal(false);
  readonly payError = signal<string | null>(null);
  readonly payOk = signal(false);
  /** Set while the payment is against an invoice (amount and currency come from it). */
  readonly payInvoice = signal<SubscriptionInvoice | null>(null);
  /** A one-off invoice takes part payments; an SMS invoice does not. Neither needs a plan. */
  readonly payingOneOff = computed(() => this.payInvoice()?.kind === 'ONE_OFF');
  readonly payingSms = computed(() => this.payInvoice()?.kind === 'SMS');
  readonly canPay = computed(() => this.subscription()?.assigned === true || this.payingOneOff() || this.payingSms());
  /** True once the operator is asked to confirm moving paid-until earlier. */
  readonly earlierPending = signal(false);

  // ── Emails (ADR-0089) ──
  readonly emailing = signal(false);
  readonly emailOk = signal<string | null>(null);
  readonly emailError = signal<string | null>(null);
  readonly saveBillingEmail = (email: string | null): Observable<void> =>
    this.service.setBillingEmail(this.uid(), email);
  readonly fetchPdf = (uid: string): Observable<Blob> => this.service.invoicePdf(uid);

  // ── Invoices ──
  readonly viewedInvoice = signal<SubscriptionInvoice | null>(null);
  readonly issuePeriodEnd = signal('');
  readonly issuing = signal(false);
  readonly invoiceError = signal<string | null>(null);
  readonly invoiceOk = signal<string | null>(null);
  readonly voidTarget = signal<SubscriptionInvoice | null>(null);
  readonly voidReason = signal('');
  readonly voidSubmitted = signal(false);
  readonly voiding = signal(false);
  readonly showOneOff = signal(false);
  readonly showSmsInvoice = signal(false);

  // ── Cancel a payment on a one-off or SMS invoice ──
  readonly cancelPayTarget = signal<SubscriptionPayment | null>(null);
  readonly cancelPayReason = signal('');
  readonly cancelPaySubmitted = signal(false);
  readonly cancellingPay = signal(false);
  readonly cancelPayError = signal<string | null>(null);
  readonly cancelPayOk = signal(false);
  /** Messages taken back with the payment; null when it is not for an SMS invoice. */
  readonly cancelPayMessages = computed(() => {
    const no = this.cancelPayTarget()?.invoiceNo;
    return this.subscription()?.invoices.find((i) => i.invoiceNo === no)?.smsMessages ?? null;
  });

  /** The catalogue entry for the plan chosen in the form (not yet saved), if any. */
  readonly selectedPlan = computed<PlanDefinition | null>(
    () => this.catalogue().plans.find((p) => p.code === this.planCode()) ?? null,
  );

  /** One row per cap: the selected plan's limit beside the override box and the in-use count. */
  readonly capRows = computed(() => {
    const plan = this.selectedPlan();
    const sub = this.subscription();
    return CAP_ORDER.map((resource) => ({
      resource,
      label: CAP_LABELS[resource],
      planLimit: plan ? this.limitOf(plan, resource) : (sub?.caps.find((c) => c.resource === resource)?.planLimit ?? null),
      inUse: sub?.caps.find((c) => c.resource === resource)?.inUse ?? 0,
    }));
  });

  readonly planErrors = computed(() => {
    const errors: string[] = [];
    if (!this.planCode()) errors.push('Choose a plan.');
    if (!this.validDays(this.graceDays())) errors.push('Grace days must be a whole number from 0 to 365.');
    if (!this.validDays(this.readOnlyDays())) errors.push('Read-only days must be a whole number from 0 to 365.');
    for (const r of CAP_ORDER) {
      const v = this.overrides[r]();
      if (v !== null && (!Number.isInteger(v) || v < 0)) {
        errors.push(`${CAP_LABELS[r]} override must be a whole number, 0 or more.`);
      }
    }
    const amt = this.contractAmount();
    const cur = this.contractCurrency().trim();
    if ((amt === null) !== (cur === '')) {
      errors.push('Enter both the contract amount and its currency, or leave both empty.');
    } else if (amt !== null && !(amt > 0)) {
      errors.push('The contract amount must be more than 0.');
    }
    return errors;
  });

  readonly payErrors = computed(() => {
    const errors: string[] = [];
    const amount = this.payAmount();
    const inv = this.payInvoice();
    if (amount === null || !(amount >= 0)) errors.push('Enter the amount paid.');
    else if (inv && this.payingOneOff()) {
      if (amount === 0) errors.push('Enter an amount of more than 0.');
      if (amount > inv.balance) errors.push('The payment cannot be more than the balance of the invoice.');
    } else if (inv && this.payingSms() && amount !== inv.balance) {
      errors.push('An SMS invoice must be paid in full. Enter exactly the invoice total.');
    }
    if (!this.payCurrency().trim()) errors.push('Enter the currency.');
    if (!this.payPaidOn()) errors.push('Enter the date paid.');
    if (!this.payInvoice() && !this.payPaidUntil()) errors.push('Enter the new paid-until date.');
    if (this.payPaidOn() > localToday()) errors.push('The date paid cannot be in the future.');
    return errors;
  });

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.state.set('loading');
    forkJoin({ sub: this.service.get(this.uid()), cat: this.service.catalogue() }).subscribe({
      next: ({ sub, cat }) => {
        this.catalogue.set(cat);
        this.apply(sub);
        this.state.set('ready');
      },
      error: () => this.state.set('error'),
    });
  }

  /** Turning the OrbixHQ app off turns Mobile POS off with it (ADR-0074). */
  setOrbixHq(on: boolean): void {
    this.addOnOrbixHq.set(on);
    if (!on) {
      this.addOnMobilePos.set(false);
    }
  }

  /** Fills both forms from the server's view of the subscription. */
  private apply(sub: TenantSubscription): void {
    this.subscription.set(sub);
    this.viewedInvoice.update((v) => (v ? (sub.invoices.find((i) => i.uid === v.uid) ?? null) : null));
    this.planCode.set(sub.planCode ?? '');
    this.addOnRestaurant.set(sub.addOnRestaurant);
    this.addOnOrbixHq.set(sub.addOnOrbixHq);
    this.addOnMobilePos.set(sub.addOnMobilePos ?? false);
    this.billingCycle.set(sub.billingCycle ?? 'MONTHLY');
    this.trialEndsOn.set(sub.trialEndsOn ?? '');
    this.paidUntil.set(sub.paidUntil ?? '');
    this.graceDays.set(sub.assigned ? sub.graceDays : 7);
    this.readOnlyDays.set(sub.assigned ? sub.readOnlyDays : 7);
    this.notes.set(sub.notes ?? '');
    this.contractAmount.set(sub.contractAmount ?? null);
    this.contractCurrency.set(sub.contractCurrency ?? '');
    for (const r of CAP_ORDER) {
      this.overrides[r].set(sub.caps.find((c) => c.resource === r)?.override ?? null);
    }
    this.prefillPayment();
  }

  /** Resets the payment form: paid on today, new paid-until = current paid-until (or today) + one cycle. */
  prefillPayment(): void {
    const sub = this.subscription();
    const today = localToday();
    this.payPaidOn.set(today);
    this.payPaidUntil.set(addCycle(sub?.paidUntil || today, sub?.billingCycle ?? null) ?? '');
    this.payAmount.set(null);
    this.payReference.set('');
    this.payNote.set('');
    this.paySubmitted.set(false);
    this.payInvoice.set(null);
    this.earlierPending.set(false);
  }

  /** Starts a payment against an invoice: amount and currency pre-filled from it, paid-until implied. */
  payAgainstInvoice(inv: SubscriptionInvoice): void {
    this.prefillPayment();
    this.payInvoice.set(inv);
    this.payAmount.set(inv.kind === 'SUBSCRIPTION' ? inv.total : inv.balance);
    this.payCurrency.set(inv.currencyCode);
    this.payPaidUntil.set('');
    this.payOk.set(false);
    this.payError.set(null);
  }

  /** Back to a payment without an invoice. */
  clearPayInvoice(): void {
    this.prefillPayment();
  }

  /** True when the typed paid-until is before the current one (needs explicit confirmation). */
  movesPaidUntilEarlier(): boolean {
    const current = this.subscription()?.paidUntil;
    const next = this.payPaidUntil();
    return !this.payInvoice() && !!current && !!next && next < current;
  }

  buildSaveRequest(): SaveSubscriptionRequest {
    const opt = (s: string): string | null => s.trim() || null;
    return {
      planCode: this.planCode() as PlanCode,
      addOnRestaurant: this.addOnRestaurant(),
      addOnOrbixHq: this.addOnOrbixHq(),
      addOnMobilePos: this.addOnOrbixHq() && this.addOnMobilePos(),
      billingCycle: this.billingCycle(),
      trialEndsOn: this.trialEndsOn() || null,
      paidUntil: this.paidUntil() || null,
      graceDays: this.graceDays() ?? 7,
      readOnlyDays: this.readOnlyDays() ?? 7,
      maxUsersOverride: this.overrides.USERS(),
      maxBranchesOverride: this.overrides.BRANCHES(),
      maxTillsOverride: this.overrides.TILLS(),
      maxCompaniesOverride: this.overrides.COMPANIES(),
      maxProductsOverride: this.overrides.PRODUCTS(),
      contractAmount: this.contractAmount(),
      contractCurrency: this.contractAmount() === null ? null : this.contractCurrency().trim().toUpperCase(),
      notes: opt(this.notes()),
    };
  }

  save(): void {
    this.planSubmitted.set(true);
    this.saveError.set(null);
    this.saveOk.set(false);
    if (this.saving() || this.planErrors().length > 0) return;
    this.saving.set(true);
    this.service.save(this.uid(), this.buildSaveRequest()).subscribe({
      next: (sub) => {
        this.saving.set(false);
        this.planSubmitted.set(false);
        this.apply(sub);
        this.saveOk.set(true);
      },
      error: (err) => {
        this.saving.set(false);
        this.saveError.set(this.messageFrom(err, 'Could not save the subscription.'));
      },
    });
  }

  buildPaymentRequest(allowEarlier = false): RecordPaymentRequest {
    const opt = (s: string): string | null => s.trim() || null;
    const inv = this.payInvoice();
    return {
      amount: this.payAmount() ?? 0,
      currencyCode: this.payCurrency().trim().toUpperCase(),
      paidOn: this.payPaidOn(),
      paidUntil: inv ? null : this.payPaidUntil(),
      reference: opt(this.payReference()),
      note: opt(this.payNote()),
      ...(inv ? { invoiceUid: inv.uid } : {}),
      ...(allowEarlier ? { allowEarlierPaidUntil: true } : {}),
    };
  }

  /** Submit. Moving paid-until earlier first asks for confirmation (see confirmEarlierPayment). */
  recordPayment(allowEarlier = false): void {
    this.paySubmitted.set(true);
    this.payError.set(null);
    this.payOk.set(false);
    if (this.paying() || !this.canPay() || this.payErrors().length > 0) return;
    if (!allowEarlier && this.movesPaidUntilEarlier()) {
      this.earlierPending.set(true);
      return;
    }
    this.earlierPending.set(false);
    this.paying.set(true);
    this.service.recordPayment(this.uid(), this.buildPaymentRequest(allowEarlier)).subscribe({
      next: (sub) => {
        this.paying.set(false);
        this.apply(sub);
        this.payOk.set(true);
      },
      error: (err) => {
        this.paying.set(false);
        this.payError.set(this.messageFrom(err, 'Could not record the payment.'));
      },
    });
  }

  confirmEarlierPayment(): void {
    this.recordPayment(true);
  }

  cancelEarlierPayment(): void {
    this.earlierPending.set(false);
  }

  /** Re-reads the subscription (invoices included) after an invoice action. */
  private refresh(): void {
    this.service.get(this.uid()).subscribe({
      next: (sub) => {
        const keepPay = this.payInvoice();
        this.apply(sub);
        // Keep an in-progress invoice payment only if that invoice is still open.
        const still = keepPay && sub.invoices.find((i) => i.uid === keepPay.uid && i.status === 'OPEN');
        if (still) this.payAgainstInvoice(still);
      },
    });
  }

  issueInvoice(): void {
    const sub = this.subscription();
    this.invoiceError.set(null);
    this.invoiceOk.set(null);
    const custom = sub?.billingCycle === 'CUSTOM';
    if (this.issuing() || !sub?.assigned) return;
    if (custom && !this.issuePeriodEnd()) {
      this.invoiceError.set('Enter the period end date for a custom billing cycle.');
      return;
    }
    this.issuing.set(true);
    this.service.issueInvoice(this.uid(), custom ? this.issuePeriodEnd() : undefined).subscribe({
      next: (inv) => {
        this.issuing.set(false);
        this.invoiceOk.set(`Invoice ${inv.invoiceNo} issued.`);
        this.refresh();
      },
      error: (err) => {
        this.issuing.set(false);
        this.invoiceError.set(this.messageFrom(err, 'Could not issue the invoice.'));
      },
    });
  }

  /** A one-off or SMS invoice was issued from its pop-up. */
  extraIssued(inv: SubscriptionInvoice): void {
    this.showOneOff.set(false);
    this.showSmsInvoice.set(false);
    this.invoiceError.set(null);
    this.invoiceOk.set(`Invoice ${inv.invoiceNo} issued.`);
    this.refresh();
  }

  /** Voiding would hide money received, so the payments are cancelled first. */
  hasPayments(inv: SubscriptionInvoice): boolean {
    return inv.kind !== 'SUBSCRIPTION' && inv.amountPaid > 0;
  }

  startCancelPayment(p: SubscriptionPayment): void {
    this.cancelPayTarget.set(p);
    this.cancelPayReason.set('');
    this.cancelPaySubmitted.set(false);
    this.cancelPayError.set(null);
    this.cancelPayOk.set(false);
  }

  confirmCancelPayment(): void {
    const p = this.cancelPayTarget();
    this.cancelPaySubmitted.set(true);
    this.cancelPayError.set(null);
    const reason = this.cancelPayReason().trim();
    if (!p || !reason || this.cancellingPay()) return;
    this.cancellingPay.set(true);
    this.service.cancelPayment(this.uid(), p.uid, reason).subscribe({
      next: (sub) => {
        this.cancellingPay.set(false);
        this.cancelPayTarget.set(null);
        this.cancelPayOk.set(true);
        this.apply(sub);
      },
      error: (err) => {
        this.cancellingPay.set(false);
        this.cancelPayError.set(this.messageFrom(err, 'Could not cancel the payment.'));
      },
    });
  }

  emailInvoice(inv: SubscriptionInvoice): void {
    this.sendEmail(this.service.emailInvoice(inv.uid), `Invoice ${inv.invoiceNo}`);
  }

  emailPayment(p: SubscriptionPayment): void {
    this.sendEmail(this.service.emailPayment(this.uid(), p.uid), 'The payment confirmation');
  }

  private sendEmail(call: Observable<void>, what: string): void {
    if (this.emailing()) return;
    this.emailing.set(true);
    this.emailOk.set(null);
    this.emailError.set(null);
    call.subscribe({
      next: () => {
        this.emailing.set(false);
        this.emailOk.set(`${what} is being sent. Press Refresh under Invoice and payment emails to see the result.`);
      },
      error: (err) => {
        this.emailing.set(false);
        this.emailError.set(this.messageFrom(err, 'Could not send the email.'));
      },
    });
  }

  viewInvoice(inv: SubscriptionInvoice): void {
    this.viewedInvoice.set(inv);
  }

  startVoid(inv: SubscriptionInvoice): void {
    this.voidTarget.set(inv);
    this.voidReason.set('');
    this.voidSubmitted.set(false);
    this.invoiceError.set(null);
  }

  cancelVoid(): void {
    this.voidTarget.set(null);
  }

  confirmVoid(): void {
    const inv = this.voidTarget();
    this.voidSubmitted.set(true);
    const reason = this.voidReason().trim();
    if (!inv || !reason || this.voiding()) return;
    this.voiding.set(true);
    this.service.voidInvoice(inv.uid, reason).subscribe({
      next: () => {
        this.voiding.set(false);
        this.voidTarget.set(null);
        if (this.viewedInvoice()?.uid === inv.uid) this.viewedInvoice.set(null);
        if (this.payInvoice()?.uid === inv.uid) this.prefillPayment();
        this.invoiceOk.set(`Invoice ${inv.invoiceNo} voided.`);
        this.refresh();
      },
      error: (err) => {
        this.voiding.set(false);
        this.invoiceError.set(this.messageFrom(err, 'Could not void the invoice.'));
      },
    });
  }

  private limitOf(plan: PlanDefinition, r: CapResource): number | null {
    switch (r) {
      case 'USERS': return plan.maxUsers;
      case 'BRANCHES': return plan.maxBranches;
      case 'TILLS': return plan.maxTills;
      case 'COMPANIES': return plan.maxCompanies;
      default: return plan.maxProducts ?? null;
    }
  }

  private validDays(v: number | null): boolean {
    return v !== null && Number.isInteger(v) && v >= 0 && v <= 365;
  }

  private messageFrom(err: unknown, fallback: string): string {
    const errors = (err as { error?: { errors?: string[] } })?.error?.errors;
    return errors?.length ? errors.join(' ') : fallback;
  }
}
