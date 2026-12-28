import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, switchMap } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertRecipientOptionsDto, NotificationTypeDto, SaveAlertSettingsRequest } from './models/notifications.model';
import { NotificationsService } from './notifications.service';

import { ModalComponent } from '../../../shared/modal/modal.component';
import { NgTemplateOutlet } from '@angular/common';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { channelCodes, channelText } from './notification-channels';
/**
 * Admin: notification type catalogue — list, per-company on/off, and
 * per alert: send by email or SMS, to whom, and whether users may mute it.
 * Route: /admin/notification-types
 */
@Component({
  selector: 'app-notification-types',
  imports: [EnumLabelPipe, NgTemplateOutlet, ModalComponent],
  templateUrl: './notification-types.component.html',
  styleUrl: './notification-types.component.scss',
})
export class NotificationTypesComponent {
  protected readonly channelText = channelText;
  private readonly svc = inject(NotificationsService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  readonly rows = signal<NotificationTypeDto[]>([]);
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('idle');
  readonly isEmpty = computed(() => this.state() === 'idle' && this.rows().length === 0);

  /** typeKey → busy flag for toggle action */
  readonly busyKey = signal<string | null>(null);

  readonly canAdmin = computed(() => this.session.hasPermission('NOTIFICATION.ADMIN'));

  private readonly loadTrigger$ = new Subject<void>();

  constructor() {
    this.loadTrigger$
      .pipe(
        switchMap(() => {
          this.state.set('loading');
          return this.svc.listTypes();
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: (rows) => {
          this.rows.set(rows);
          this.state.set('idle');
        },
        error: (err: unknown) =>
          this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
      });

    queueMicrotask(() => this.loadTrigger$.next());
  }

  toggleEnabled(row: NotificationTypeDto): void {
    if (this.busyKey() !== null) return;
    this.busyKey.set(row.typeKey);
    const newEnabled = !row.companyEnabled;
    this.svc.setTypeState(row.typeKey, { enabled: newEnabled }).subscribe({
      next: (updated) => {
        this.busyKey.set(null);
        this.rows.update((rows) =>
          rows.map((r) => r.typeKey === row.typeKey ? updated : r),
        );
        this.alerts.success(
          newEnabled ? 'Type enabled' : 'Type disabled',
          row.displayName,
        );
      },
      error: (err: unknown) => {
        this.busyKey.set(null);
        this.alerts.error(
          'Could not update type state',
          this.messageFrom(err, 'Unknown error'),
        );
      },
    });
  }

  // ── Settings pop-up ────────────────────────────────────────────────────────

  readonly editing = signal<NotificationTypeDto | null>(null);
  readonly options = signal<AlertRecipientOptionsDto | null>(null);
  readonly form = signal<SaveAlertSettingsRequest>({ email: false, required: false, emailRoleUids: [], emailUserUids: [],
    sms: false, smsRoleUids: [], smsUserUids: [] });
  readonly toEveryone = signal(true);
  readonly saving = signal(false);
  readonly formError = signal<string | null>(null);

  openSettings(row: NotificationTypeDto): void {
    this.form.set({
      email: this.sendsEmail(row),
      required: row.required,
      emailRoleUids: [...row.emailRoleUids],
      emailUserUids: [...row.emailUserUids],
      sms: this.sendsSms(row),
      smsRoleUids: [...row.smsRoleUids],
      smsUserUids: [...row.smsUserUids],
    });
    this.toEveryone.set(row.emailRoleUids.length + row.emailUserUids.length === 0);
    this.formError.set(null);
    this.options.set(null);
    this.editing.set(row);
    if (!row.emailAvailable) return;
    this.svc.recipientOptions(row.typeKey).subscribe({
      next: (options) => {
        if (this.editing() === row) this.options.set(options);
      },
      error: (err: unknown) =>
        this.formError.set(this.messageFrom(err, 'Could not load who can get this alert.')),
    });
  }

  sendsEmail(row: NotificationTypeDto): boolean {
    return row.emailAvailable && channelCodes(row.defaultChannels).includes('EMAIL');
  }

  sendsSms(row: NotificationTypeDto): boolean {
    return row.emailAvailable && channelCodes(row.defaultChannels).includes('SMS');
  }

  /** What the Channels column says; an alert that cannot leave the app yet shows only the app. */
  sentBy(row: NotificationTypeDto): string {
    return channelText(['IN_APP', this.sendsEmail(row) ? 'EMAIL' : '', this.sendsSms(row) ? 'SMS' : ''].join(','));
  }

  patch(change: Partial<SaveAlertSettingsRequest>): void {
    this.form.update((f) => ({ ...f, ...change }));
  }

  toggleRecipient(list: 'emailRoleUids' | 'emailUserUids' | 'smsRoleUids' | 'smsUserUids', uid: string): void {
    const now = this.form()[list];
    this.patch({ [list]: now.includes(uid) ? now.filter((u) => u !== uid) : [...now, uid] });
  }

  saveSettings(): void {
    const row = this.editing();
    if (!row || this.saving()) return;
    const form = this.form();
    const chosen = form.email && !this.toEveryone();
    if (chosen && form.emailRoleUids.length + form.emailUserUids.length === 0) {
      this.formError.set('Choose at least one role or person for the email, or send it to everyone.');
      return;
    }
    if (form.sms && form.smsRoleUids.length + form.smsUserUids.length === 0) {
      this.formError.set('Choose at least one role or person for the SMS.');
      return;
    }
    this.saving.set(true);
    this.formError.set(null);
    this.svc
      .saveTypeSettings(row.typeKey, {
        email: form.email,
        required: form.required,
        emailRoleUids: chosen ? form.emailRoleUids : [],
        emailUserUids: chosen ? form.emailUserUids : [],
        sms: form.sms,
        smsRoleUids: form.sms ? form.smsRoleUids : [],
        smsUserUids: form.sms ? form.smsUserUids : [],
      })
      .subscribe({
        next: (updated) => {
          this.saving.set(false);
          this.editing.set(null);
          this.rows.update((rows) => rows.map((r) => (r.typeKey === updated.typeKey ? updated : r)));
          this.alerts.success('Settings saved', updated.displayName);
        },
        error: (err: unknown) => {
          this.saving.set(false);
          this.formError.set(this.messageFrom(err, 'Could not save the settings.'));
        },
      });
  }

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
