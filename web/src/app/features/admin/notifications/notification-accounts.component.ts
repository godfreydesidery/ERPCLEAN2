import { HttpErrorResponse } from '@angular/common/http';
import { DatePipe } from '@angular/common';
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

interface AccountForm {
  uid: string | null;
  /** `channel|provider` */
  provider: string;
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
 * The accounts that emails (later SMS and WhatsApp) are sent through, and whose account each
 * channel uses. Routes: /admin/notification-accounts (the tenant's) and
 * /admin/platform/notification-accounts (route data `platform`: the platform's own).
 */
@Component({
  selector: 'app-notification-accounts',
  imports: [DatePipe, ModalComponent],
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

  readonly testing = signal<NotificationAccountDto | null>(null);
  readonly testTo = signal('');
  readonly testResult = signal<{ accepted: boolean; text: string } | null>(null);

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
            ? 'The mail server accepted it. Check that it arrived, then turn the account on.'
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
      message: 'Nothing more is sent through it, and its saved password is erased. This cannot be undone.',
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
