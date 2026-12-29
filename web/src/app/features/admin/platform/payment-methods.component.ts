import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { PaymentMethod, PaymentMethodKind, SavePaymentMethodRequest, serverMessage } from './subscription.model';
import { SubscriptionService } from './subscription.service';

const BANKS = ['CRDB Bank', 'NMB Bank', 'NBC Bank', 'Stanbic Bank', 'Exim Bank', 'Equity Bank', 'Absa Bank'];
const MOBILE = ['M-Pesa', 'Mixx by Yas', 'Airtel Money', 'HaloPesa'];
const CURRENCIES = ['TZS', 'USD', 'KES', 'UGX', 'EUR'];

const blank = (): SavePaymentMethodRequest => ({
  kind: 'BANK',
  providerName: '',
  accountName: '',
  accountNo: '',
  bankBranch: '',
  swiftBic: '',
  currencyCode: '',
  instructions: '',
  sortOrder: 1,
  active: true,
});

/**
 * Platform console: the bank and mobile money details tenants pay into (ADR-0089). They appear on
 * unpaid subscription invoices, the PDF and the email. Reading needs ORG.CREATE (route guard);
 * changing needs ORG.SUSPEND. One is never deleted, only hidden from invoices.
 */
@Component({
  selector: 'app-payment-methods',
  imports: [FormsModule, RouterLink, ModalComponent],
  templateUrl: './payment-methods.component.html',
  styleUrl: './tenant-list.component.scss',
})
export class PaymentMethodsComponent implements OnInit {
  private readonly service = inject(SubscriptionService);
  private readonly session = inject(SessionStore);

  readonly canEdit = computed(() => this.session.hasPermission('ORG.SUSPEND'));
  readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  readonly methods = signal<PaymentMethod[]>([]);

  /** Null = the form is closed; '' = adding a new one. */
  readonly editing = signal<string | null>(null);
  readonly form = signal<SavePaymentMethodRequest>(blank());
  readonly submitted = signal(false);
  readonly saving = signal(false);
  readonly saveError = signal<string | null>(null);
  readonly savedText = signal<string | null>(null);

  readonly isBank = computed(() => this.form().kind === 'BANK');
  readonly providers = computed(() => (this.isBank() ? BANKS : MOBILE));
  /** The usual currencies, plus the saved one when it is another. */
  readonly currencies = computed(() => {
    const own = this.form().currencyCode;
    return own && !CURRENCIES.includes(own) ? [...CURRENCIES, own] : CURRENCIES;
  });
  readonly errors = computed(() => {
    const f = this.form();
    const errs: string[] = [];
    if (!f.providerName.trim()) errs.push(this.isBank() ? 'Enter the bank.' : 'Enter the mobile money service.');
    if (!f.accountName.trim()) errs.push('Enter the account name.');
    if (!f.accountNo.trim()) errs.push(this.isBank() ? 'Enter the account number.' : 'Enter the phone or pay number.');
    if (this.isBank() && f.swiftBic?.trim() && !/^([A-Za-z0-9]{8}|[A-Za-z0-9]{11})$/.test(f.swiftBic.trim())) {
      errs.push('A SWIFT code has 8 or 11 letters and digits.');
    }
    if (!Number.isInteger(f.sortOrder) || f.sortOrder < 0 || f.sortOrder > 999) {
      errs.push('The position must be a whole number from 0 to 999.');
    }
    return errs;
  });

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.state.set('loading');
    this.service.paymentMethods().subscribe({
      next: (list) => {
        this.methods.set(list);
        this.state.set('ready');
      },
      error: () => this.state.set('error'),
    });
  }

  kindLabel(kind: PaymentMethodKind): string {
    return kind === 'BANK' ? 'Bank' : 'Mobile money';
  }

  patch(change: Partial<SavePaymentMethodRequest>): void {
    this.form.update((f) => ({ ...f, ...change }));
  }

  add(): void {
    const last = Math.max(0, ...this.methods().map((m) => m.sortOrder));
    this.open('', { ...blank(), sortOrder: Math.min(999, last + 1) });
  }

  edit(m: PaymentMethod): void {
    this.open(m.uid, {
      kind: m.kind,
      providerName: m.providerName,
      accountName: m.accountName,
      accountNo: m.accountNo,
      bankBranch: m.bankBranch ?? '',
      swiftBic: m.swiftBic ?? '',
      currencyCode: m.currencyCode ?? '',
      instructions: m.instructions ?? '',
      sortOrder: m.sortOrder,
      active: m.active,
    });
  }

  close(): void {
    this.editing.set(null);
  }

  save(): void {
    const uid = this.editing();
    this.submitted.set(true);
    this.saveError.set(null);
    if (uid === null || this.saving() || this.errors().length > 0) return;
    const f = this.form();
    const trim = (s: string | null): string | null => s?.trim() || null;
    const request: SavePaymentMethodRequest = {
      ...f,
      providerName: f.providerName.trim(),
      accountName: f.accountName.trim(),
      accountNo: f.accountNo.trim(),
      bankBranch: this.isBank() ? trim(f.bankBranch) : null,
      swiftBic: this.isBank() ? trim(f.swiftBic) : null,
      currencyCode: trim(f.currencyCode),
      instructions: trim(f.instructions),
    };
    this.saving.set(true);
    this.service.savePaymentMethod(uid || null, request).subscribe({
      next: (saved) => {
        this.saving.set(false);
        this.close();
        this.savedText.set(`${saved.providerName} saved.`);
        this.load();
      },
      error: (err) => {
        this.saving.set(false);
        this.saveError.set(serverMessage(err, 'Could not save the payment details.'));
      },
    });
  }

  private open(uid: string, form: SavePaymentMethodRequest): void {
    this.form.set(form);
    this.submitted.set(false);
    this.saveError.set(null);
    this.savedText.set(null);
    this.editing.set(uid);
  }
}
