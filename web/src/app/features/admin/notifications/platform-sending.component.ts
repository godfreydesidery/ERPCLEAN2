import { HttpErrorResponse } from '@angular/common/http';
import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { Subscription } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { PlatformSendingDto, TenantSendingDto } from './models/notifications.model';
import { PlatformSendingService } from './platform-sending.service';

/** What a dialog is about: one tenant, or everyone when `tenant` is null. */
interface Dialog {
  kind: 'stop' | 'limit';
  tenant: TenantSendingDto | null;
  text: string;
}

/**
 * Email and SMS usage and limits, for the platform operator: what each tenant sent on a day, its daily
 * limit, and the stop switches. Route: /admin/platform/notification-sending.
 */
@Component({
  selector: 'app-platform-sending',
  imports: [DatePipe, DecimalPipe, ModalComponent],
  templateUrl: './platform-sending.component.html',
})
export class PlatformSendingComponent implements OnInit {
  private readonly service = inject(PlatformSendingService);
  private readonly alerts = inject(AlertService);
  private readonly confirmDialog = inject(ConfirmService);

  readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  readonly data = signal<PlatformSendingDto | null>(null);
  readonly busy = signal(false);
  readonly channel = signal<'EMAIL' | 'SMS'>('EMAIL');
  /** SMS through the platform's account is prepaid (ADR-0090), so it also shows the messages left. */
  readonly sms = computed(() => this.channel() === 'SMS');
  readonly day = signal<string | null>(null);
  readonly search = signal('');
  readonly dialog = signal<Dialog | null>(null);
  readonly dialogError = signal<string | null>(null);

  readonly tenants = computed(() => {
    const wanted = this.search().trim().toLowerCase();
    return (this.data()?.tenants ?? []).filter((t) => t.name.toLowerCase().includes(wanted));
  });
  readonly isToday = computed(() => this.data()?.day === this.data()?.today);

  private loading?: Subscription;

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    if (!this.data()) this.state.set('loading');
    this.loading?.unsubscribe(); // an answer for an earlier choice must not show
    this.loading = this.service.view(this.channel(), this.day()).subscribe({
      next: (data) => {
        this.data.set(data);
        this.state.set('ready');
      },
      error: () => this.state.set('error'),
    });
  }

  chooseChannel(channel: 'EMAIL' | 'SMS'): void {
    this.channel.set(channel);
    this.data.set(null);
    this.load();
  }

  chooseDay(day: string): void {
    this.day.set(day || null);
    this.load();
  }

  nearLimit(t: TenantSendingDto): boolean {
    return this.isToday() && t.platform.used >= t.dailyLimit * 0.8;
  }

  /** "37", or "37 of 450" when the tenant set a limit for its own account. */
  ownText(t: TenantSendingDto): string {
    return t.ownAccountLimit === null ? `${t.own.used}` : `${t.own.used} of ${t.ownAccountLimit}`;
  }

  open(kind: Dialog['kind'], tenant: TenantSendingDto | null): void {
    const limit = tenant ? tenant.ownDailyLimit : this.data()!.defaultDailyLimit;
    this.dialogError.set(null);
    this.dialog.set({ kind, tenant, text: kind === 'limit' ? `${limit ?? ''}` : '' });
  }

  setText(text: string): void {
    this.dialog.update((d) => d && { ...d, text });
  }

  save(): void {
    const d = this.dialog();
    if (!d || this.busy()) return;
    const text = d.text.trim();
    const uid = d.tenant?.organisationUid ?? null;
    if (d.kind === 'stop') {
      if (!text) {
        this.dialogError.set('Say why you are stopping it.');
        return;
      }
      this.send(this.service.stop(this.channel(), uid, true, text), 'Sending stopped');
      return;
    }
    // Only the default of one tenant may be left empty.
    if (!(text === '' && d.tenant) && !/^[1-9]\d{0,5}$/.test(text)) {
      this.dialogError.set('Enter a whole number from 1 to 999999.');
      return;
    }
    this.send(this.service.limit(this.channel(), uid, text === '' ? null : +text), 'Limit saved');
  }

  async resume(tenant: TenantSendingDto | null): Promise<void> {
    if (this.busy()) return;
    const ok = await this.confirmDialog.confirm({
      title: tenant ? `Let ${tenant.name} send again?` : 'Start sending again?',
      message: 'New alerts are sent again. Those held back earlier are not.',
      confirmLabel: 'Start sending',
    });
    if (ok) this.send(this.service.stop(this.channel(), tenant?.organisationUid ?? null, false, null), 'Sending is on again');
  }

  private send(call: ReturnType<PlatformSendingService['stop']>, done: string): void {
    this.busy.set(true);
    this.dialogError.set(null);
    call.subscribe({
      next: () => {
        this.busy.set(false);
        this.dialog.set(null);
        this.alerts.success(done, '');
        this.load();
      },
      error: (err: unknown) => {
        this.busy.set(false);
        const errors = err instanceof HttpErrorResponse ? (err.error as { errors?: string[] } | null)?.errors : null;
        const message = errors?.length ? errors[0] : 'Something went wrong. Please try again.';
        if (this.dialog()) this.dialogError.set(message);
        else this.alerts.error('Could not change it', message);
      },
    });
  }
}
