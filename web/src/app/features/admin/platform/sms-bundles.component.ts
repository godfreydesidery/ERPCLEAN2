import { DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { SaveSmsBundleRequest, SmsBundle, hasTwoDecimals, serverMessage, toNumber } from './subscription.model';
import { SubscriptionService } from './subscription.service';

const CURRENCIES = ['TZS', 'USD', 'KES', 'UGX', 'EUR'];

interface BundleForm {
  name: string;
  messages: number | null;
  price: number | null;
  currencyCode: string;
  active: boolean;
}

/**
 * Platform console: the prepaid SMS bundles on sale (ADR-0090). Reading needs ORG.CREATE (route
 * guard); changing needs ORG.SUSPEND. A bundle is never deleted, only taken off sale.
 */
@Component({
  selector: 'app-sms-bundles',
  imports: [DecimalPipe, FormsModule, RouterLink, ModalComponent],
  templateUrl: './sms-bundles.component.html',
  styleUrl: './tenant-list.component.scss',
})
export class SmsBundlesComponent implements OnInit {
  private readonly service = inject(SubscriptionService);
  private readonly session = inject(SessionStore);

  readonly canEdit = computed(() => this.session.hasPermission('ORG.SUSPEND'));
  readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  readonly bundles = signal<SmsBundle[]>([]);

  /** Null = the form is closed; '' = adding a new one. */
  readonly editing = signal<string | null>(null);
  readonly form = signal<BundleForm>({ name: '', messages: null, price: null, currencyCode: 'TZS', active: true });
  readonly submitted = signal(false);
  readonly saving = signal(false);
  readonly saveError = signal<string | null>(null);
  readonly savedText = signal<string | null>(null);

  readonly toNumber = toNumber;
  /** The usual currencies, plus the saved one when it is another. */
  readonly currencies = computed(() => {
    const own = this.form().currencyCode;
    return CURRENCIES.includes(own) ? CURRENCIES : [...CURRENCIES, own];
  });
  readonly nameOk = computed(() => this.form().name.trim() !== '');
  readonly messagesOk = computed(() => {
    const n = this.form().messages;
    return n !== null && Number.isInteger(n) && n >= 1 && n <= 10_000_000;
  });
  readonly priceOk = computed(() => {
    const p = this.form().price;
    return p !== null && p >= 0.01 && p <= 10_000_000_000 && hasTwoDecimals(p);
  });
  readonly errors = computed(() => {
    const errs: string[] = [];
    if (!this.nameOk()) errs.push('Enter a name for the bundle.');
    if (!this.messagesOk()) errs.push('Enter the number of messages, a whole number from 1 to 10,000,000.');
    if (!this.priceOk()) errs.push('Enter a price of more than 0, with at most 2 decimals.');
    return errs;
  });

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.state.set('loading');
    this.service.smsBundles().subscribe({
      next: (list) => {
        this.bundles.set(list);
        this.state.set('ready');
      },
      error: () => this.state.set('error'),
    });
  }

  patch(change: Partial<BundleForm>): void {
    this.form.update((f) => ({ ...f, ...change }));
  }

  add(): void {
    this.open('', { name: '', messages: null, price: null, currencyCode: 'TZS', active: true });
  }

  edit(b: SmsBundle): void {
    this.open(b.uid, {
      name: b.name, messages: b.messages, price: b.price, currencyCode: b.currencyCode, active: b.active,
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
    // errors() is empty, so messages and price are filled in.
    const request = { ...f, name: f.name.trim() } as SaveSmsBundleRequest;
    this.saving.set(true);
    this.service.saveSmsBundle(uid || null, request).subscribe({
      next: (saved) => {
        this.saving.set(false);
        this.close();
        this.savedText.set(`${saved.name} saved.`);
        this.load();
      },
      error: (err) => {
        this.saving.set(false);
        this.saveError.set(serverMessage(err, 'Could not save the bundle.'));
      },
    });
  }

  private open(uid: string, form: BundleForm): void {
    this.form.set(form);
    this.submitted.set(false);
    this.saveError.set(null);
    this.savedText.set(null);
    this.editing.set(uid);
  }
}
