import { HttpErrorResponse } from '@angular/common/http';
import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { ModalComponent } from '../../../shared/modal/modal.component';
import {
  ChannelMode,
  NotificationAccountDto,
  NotificationAccountStatus,
  NotificationAccountsDto,
  ProviderField,
} from './models/notifications.model';
import { NotificationAccountsService } from './notification-accounts.service';
import { channelText } from './notification-channels';
import { FieldGuide, OTHER, PROVIDER_GUIDES, ProviderGuide } from './provider-guides';

interface AccountForm {
  uid: string | null;
  /** `channel|provider` */
  provider: string;
  /** The chosen ready-made setup, such as Gmail; empty until one is chosen. */
  preset: string;
  /** Fields where "Other" was chosen in the dropdown, so the value is typed. */
  typed: string[];
  name: string;
  priority: number;
  companyOnly: boolean;
  values: Record<string, string>;
  savedSecrets: Record<string, string>;
}

const STATUS_TEXT: Record<NotificationAccountStatus, string> = {
  DRAFT: 'Not tested',
  ACTIVE: 'On',
  INACTIVE: 'Off',
  ARCHIVED: 'Archived',
};

/**
 * The accounts that emails and SMS (later WhatsApp) are sent through, and whose account each
 * channel uses. Routes: /admin/notification-accounts (the tenant's) and
 * /admin/platform/notification-accounts (route data `platform`: the platform's own).
 */
@Component({
  selector: 'app-notification-accounts',
  imports: [DatePipe, DecimalPipe, ModalComponent],
  templateUrl: './notification-accounts.component.html',
})
export class NotificationAccountsComponent implements OnInit {
  private readonly service = inject(NotificationAccountsService);
  private readonly alerts = inject(AlertService);
  private readonly confirmDialog = inject(ConfirmService);
  readonly platform = inject(ActivatedRoute).snapshot.data['platform'] === true;

  protected readonly channelText = channelText;
  protected readonly statusText = STATUS_TEXT;
  readonly modes: ReadonlyArray<{ code: ChannelMode; label: string }> = [
    { code: 'OFF', label: 'Off' },
    { code: 'PLATFORM', label: 'Use the OrbixERP account' },
    { code: 'OWN', label: 'Use our own account' },
  ];

  readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  readonly data = signal<NotificationAccountsDto | null>(null);
  readonly busy = signal(false);

  readonly form = signal<AccountForm | null>(null);
  readonly formError = signal<string | null>(null);
  readonly fields = computed<ProviderField[]>(() => {
    const chosen = this.form()?.provider;
    return this.data()?.providers.find((p) => `${p.channel}|${p.code}` === chosen)?.fields ?? [];
  });

  /** Email, SMS and so on: what this server can send. */
  readonly channels = computed(() => [...new Set((this.data()?.providers ?? []).map((p) => p.channel))]);
  /** The providers of the channel being added. */
  readonly providers = computed(() => {
    const channel = this.form()?.provider.split('|')[0];
    return (this.data()?.providers ?? []).filter((p) => p.channel === channel);
  });

  readonly guide = computed<ProviderGuide | null>(
    () => PROVIDER_GUIDES[this.form()?.provider.split('|')[1] ?? ''] ?? null,
  );
  readonly presetNote = computed(
    () => this.guide()?.presets.find((p) => p.code === this.form()?.preset)?.note ?? null,
  );
  /** 1 is tried first; enough places for every account and one more. */
  readonly orders = computed(() => {
    const last = Math.max(5, (this.data()?.accounts.length ?? 0) + 1, this.form()?.priority ?? 1);
    return Array.from({ length: last }, (_, i) => i + 1);
  });

  readonly testing = signal<NotificationAccountDto | null>(null);
  readonly testTo = signal('');
  readonly testResult = signal<{ accepted: boolean; text: string } | null>(null);

  readonly testBySms = computed(() => this.testing()?.channel === 'SMS');

  /** The platform screen has no company accounts, so it needs the wider right to add one. */
  readonly canAdd = computed(() => !this.platform || this.data()?.canManageTenant === true);

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.state.set('loading');
    this.service.list(this.platform).subscribe({
      next: (data) => {
        this.data.set(data);
        this.state.set('ready');
      },
      error: () => this.state.set('error'),
    });
  }

  // ── Channel choice ─────────────────────────────────────────────────────────

  async choose(channel: string, mode: ChannelMode): Promise<void> {
    if (this.busy()) return;
    const name = channelText(channel);
    if (mode === 'OFF' && !(await this.confirmDialog.confirm({
      title: `Turn ${name} off?`,
      message: `No alert will be sent by ${name} for any of your companies. Alerts still show in the app.`,
      confirmLabel: 'Turn off',
      tone: 'danger',
    }))) {
      this.refreshChoices();
      return;
    }
    this.busy.set(true);
    this.service.chooseChannel(channel, mode).subscribe({
      next: (data) => {
        this.busy.set(false);
        this.data.set(data);
        this.alerts.success('Choice saved', name);
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.refreshChoices();
        this.alerts.error('Could not change it', this.messageFrom(err));
      },
    });
  }

  // ── Daily limit of the tenant's own accounts ───────────────────────────────

  readonly limiting = signal<{ channel: string; text: string } | null>(null);
  readonly limitError = signal<string | null>(null);

  openLimit(channel: string, now: number | null): void {
    this.limitError.set(null);
    this.limiting.set({ channel, text: `${now ?? ''}` });
  }

  setLimitText(text: string): void {
    this.limiting.update((l) => l && { ...l, text });
  }

  saveLimit(): void {
    const l = this.limiting();
    if (!l || this.busy()) return;
    const text = l.text.trim();
    if (text !== '' && !/^[1-9]\d{0,5}$/.test(text)) {
      this.limitError.set('Enter a whole number from 1 to 999999.');
      return;
    }
    this.busy.set(true);
    this.limitError.set(null);
    this.service.limitOwn(l.channel, text === '' ? null : +text).subscribe({
      next: (data) => {
        this.busy.set(false);
        this.limiting.set(null);
        this.data.set(data);
        this.alerts.success('Limit saved', channelText(l.channel));
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.limitError.set(this.messageFrom(err));
      },
    });
  }

  /** New channel objects redraw the radio buttons, so the saved choice shows again. */
  private refreshChoices(): void {
    this.data.update((d) => d && { ...d, channels: d.channels.map((c) => ({ ...c })) });
  }

  // ── Add / edit ─────────────────────────────────────────────────────────────

  openAdd(): void {
    const data = this.data();
    if (!data?.providers.length) return;
    const first = data.providers[0];
    this.formError.set(null);
    this.form.set({
      uid: null,
      provider: `${first.channel}|${first.code}`,
      preset: '',
      typed: [],
      name: '',
      priority: 1,
      companyOnly: !this.platform && !data.canManageTenant,
      values: {},
      savedSecrets: {},
    });
  }

  openEdit(a: NotificationAccountDto): void {
    this.formError.set(null);
    this.form.set({
      uid: a.uid,
      provider: `${a.channel}|${a.provider}`,
      preset: '',
      typed: [],
      name: a.name,
      priority: a.priority,
      companyOnly: a.companyOnly,
      values: { ...a.settings },
      savedSecrets: a.savedSecrets,
    });
  }

  patch(change: Partial<AccountForm>): void {
    this.form.update((f) => f && { ...f, ...change });
  }

  chooseSendBy(channel: string): void {
    const first = this.data()?.providers.find((p) => p.channel === channel);
    if (first) this.chooseProvider(`${first.channel}|${first.code}`);
  }

  chooseProvider(provider: string): void {
    this.patch({ provider, preset: '', typed: [], values: {} });
  }

  /** Fills in the server and port of a well-known provider; what was typed elsewhere stays. */
  choosePreset(code: string): void {
    const preset = this.guide()?.presets.find((p) => p.code === code);
    this.form.update((f) => f && { ...f, preset: code, typed: [], values: { ...f.values, ...preset?.values } });
  }

  fieldGuide(key: string): FieldGuide {
    return this.guide()?.fields[key] ?? {};
  }

  /** What the dropdown of a field shows: a listed value, "Other", or nothing chosen yet. */
  optionOf(form: AccountForm, key: string): string {
    const value = this.valueOf(form, key);
    const listed = this.fieldGuide(key).options?.some((o) => o.value === value) ?? false;
    if (form.typed.includes(key) || (value !== '' && !listed)) return OTHER;
    return value;
  }

  chooseOption(key: string, value: string): void {
    this.form.update((f) => f && {
      ...f,
      typed: value === OTHER ? [...f.typed, key] : f.typed.filter((k) => k !== key),
      values: { ...f.values, [key]: value === OTHER ? '' : value },
    });
  }

  valueOf(form: AccountForm, key: string): string {
    return key in form.values ? form.values[key] : '';
  }

  setValue(key: string, value: string): void {
    this.form.update((f) => f && { ...f, values: { ...f.values, [key]: value } });
  }

  save(): void {
    const form = this.form();
    if (!form || this.busy()) return;
    const missing = this.fields().find((f) => f.required && !form.values[f.key]?.trim() && !form.savedSecrets[f.key]);
    if (!form.name.trim() || missing) {
      this.formError.set(`Enter the ${form.name.trim() ? missing!.label.toLowerCase() : 'account name'}.`);
      return;
    }
    const [channel, provider] = form.provider.split('|');
    const pick = (secret: boolean): Record<string, string> =>
      Object.fromEntries(
        this.fields()
          .filter((f) => f.secret === secret && !!form.values[f.key])
          .map((f) => [f.key, form.values[f.key]]),
      );
    this.busy.set(true);
    this.formError.set(null);
    this.service
      .save(this.platform, form.uid, {
        channel,
        provider,
        name: form.name.trim(),
        priority: form.priority,
        companyOnly: form.companyOnly,
        settings: pick(false),
        secrets: pick(true),
      })
      .subscribe({
        next: (saved) => {
          this.busy.set(false);
          this.form.set(null);
          this.put(saved);
          this.alerts.success('Account saved', saved.status === 'DRAFT' ? 'Send a test, then turn it on.' : saved.name);
        },
        error: (err: unknown) => {
          this.busy.set(false);
          this.formError.set(this.messageFrom(err));
        },
      });
  }

  // ── Test ───────────────────────────────────────────────────────────────────

  openTest(a: NotificationAccountDto): void {
    this.testTo.set('');
    this.testResult.set(null);
    this.testing.set(a);
  }

  sendTest(): void {
    const account = this.testing();
    if (!account || this.busy()) return;
    if (!this.testTo().trim()) {
      this.testResult.set({ accepted: false, text: 'Enter where to send the test.' });
      return;
    }
    this.busy.set(true);
    this.testResult.set(null);
    this.service.test(this.platform, account.uid, this.testTo().trim()).subscribe({
      next: (r) => {
        this.busy.set(false);
        this.put(r.account);
        this.testResult.set({
          accepted: r.accepted,
          text: r.accepted
            ? 'It was accepted. Check that it arrived, then turn the account on.'
            : (r.error ?? 'It could not be sent.'),
        });
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.testResult.set({ accepted: false, text: this.messageFrom(err) });
      },
    });
  }

  // ── On / off / archive ─────────────────────────────────────────────────────

  async setStatus(a: NotificationAccountDto, status: NotificationAccountStatus): Promise<void> {
    if (this.busy()) return;
    if (status === 'ARCHIVED' && !(await this.confirmDialog.confirm({
      title: `Archive ${a.name}?`,
      message: 'Nothing more is sent through it, and its saved passwords and keys are erased. This cannot be undone.',
      confirmLabel: 'Archive',
      tone: 'danger',
    }))) return;
    this.busy.set(true);
    this.service.setStatus(this.platform, a.uid, status).subscribe({
      next: (saved) => {
        this.busy.set(false);
        this.put(saved);
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.alerts.error('Could not change the account', this.messageFrom(err));
      },
    });
  }

  private put(saved: NotificationAccountDto): void {
    this.data.update((d) => {
      if (!d) return d;
      const others = d.accounts.filter((a) => a.uid !== saved.uid);
      const accounts = saved.status === 'ARCHIVED' ? others : [...others, saved];
      return { ...d, accounts: accounts.sort((x, y) => x.priority - y.priority || x.name.localeCompare(y.name)) };
    });
  }

  private messageFrom(err: unknown): string {
    const errors = err instanceof HttpErrorResponse ? (err.error as { errors?: string[] } | null)?.errors : null;
    return errors?.length ? errors[0] : 'Something went wrong. Please try again.';
  }
}
