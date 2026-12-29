import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';
import {
  DueTenant,
  SubscriptionInvoice,
  SubscriptionOverview,
  SubscriptionStage,
  UpgradeRequest,
  daysBetween,
  formatMoney,
  localToday,
  stageLabel,
  stageTagClass,
} from './subscription.model';
import { SubscriptionService } from './subscription.service';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';

const STAGE_ORDER: SubscriptionStage[] = ['TRIAL', 'ACTIVE', 'GRACE', 'READ_ONLY', 'SUSPENDED', 'UNRESTRICTED'];

/**
 * Platform console: the subscriptions desk (ADR-0075). Overview figures, tenants due soon (or
 * already lapsing), unpaid one-off and SMS invoices (ADR-0089, ADR-0090) and tenant upgrade requests. Reading needs ORG.CREATE (route guard); handling
 * an upgrade request needs ORG.SUSPEND. Server error strings are shown as given.
 */
@Component({
  selector: 'app-subscriptions-desk',
  imports: [EnumLabelPipe, AppDatePipe, FormsModule, RouterLink],
  templateUrl: './subscriptions-desk.component.html',
  styleUrl: './tenant-list.component.scss',
})
export class SubscriptionsDeskComponent implements OnInit {
  private readonly service = inject(SubscriptionService);
  private readonly session = inject(SessionStore);

  readonly canEdit = computed(() => this.session.hasPermission('ORG.SUSPEND'));
  readonly dayOptions = [7, 14, 30];
  readonly stageLabel = stageLabel;
  readonly stageTagClass = stageTagClass;
  readonly formatMoney = formatMoney;

  readonly overview = signal<SubscriptionOverview | null>(null);
  readonly overviewState = signal<'loading' | 'ready' | 'error'>('loading');
  readonly days = signal(14);
  readonly due = signal<DueTenant[]>([]);
  readonly dueState = signal<'loading' | 'ready' | 'error'>('loading');
  readonly unpaid = signal<SubscriptionInvoice[]>([]);
  readonly unpaidState = signal<'loading' | 'ready' | 'error'>('loading');
  readonly requests = signal<UpgradeRequest[]>([]);
  readonly requestsState = signal<'loading' | 'ready' | 'error'>('loading');
  readonly showHandled = signal(false);
  /** Per-request note typed before Done/Declined, keyed by uid. */
  readonly notes = signal<Record<string, string>>({});
  readonly handlingUid = signal<string | null>(null);
  readonly handleError = signal<string | null>(null);
  readonly handleOk = signal<string | null>(null);

  readonly stageCounts = computed(() => {
    const by = this.overview()?.tenantsByStage ?? {};
    return STAGE_ORDER.filter((s) => (by[s] ?? 0) > 0).map((s) => ({ stage: s, count: by[s] ?? 0 }));
  });

  ngOnInit(): void {
    this.loadOverview();
    this.loadDue();
    this.loadUnpaid();
    this.loadRequests();
  }

  loadOverview(): void {
    this.overviewState.set('loading');
    this.service.overview().subscribe({
      next: (o) => {
        this.overview.set(o);
        this.overviewState.set('ready');
      },
      error: () => this.overviewState.set('error'),
    });
  }

  loadDue(): void {
    this.dueState.set('loading');
    this.service.due(this.days()).subscribe({
      next: (d) => {
        this.due.set(d);
        this.dueState.set('ready');
      },
      error: () => this.dueState.set('error'),
    });
  }

  loadUnpaid(): void {
    this.unpaidState.set('loading');
    this.service.unpaidOneOff().subscribe({
      next: (list) => {
        this.unpaid.set(list);
        this.unpaidState.set('ready');
      },
      error: () => this.unpaidState.set('error'),
    });
  }

  /** "9 days overdue", or empty while it is not overdue. */
  overdue(inv: SubscriptionInvoice): string {
    const days = daysBetween(inv.dueOn, localToday());
    return days <= 0 ? '' : days === 1 ? '1 day overdue' : `${days} days overdue`;
  }

  setDays(value: unknown): void {
    this.days.set(Number(value));
    this.loadDue();
  }

  loadRequests(): void {
    this.requestsState.set('loading');
    this.service.upgradeRequests(!this.showHandled()).subscribe({
      next: (r) => {
        this.requests.set(r);
        this.requestsState.set('ready');
      },
      error: () => this.requestsState.set('error'),
    });
  }

  setShowHandled(on: boolean): void {
    this.showHandled.set(on);
    this.loadRequests();
  }

  noteFor(uid: string): string {
    return this.notes()[uid] ?? '';
  }

  setNote(uid: string, value: string | null): void {
    this.notes.update((n) => ({ ...n, [uid]: value ?? '' }));
  }

  handle(req: UpgradeRequest, status: 'DONE' | 'DECLINED'): void {
    if (this.handlingUid()) return;
    this.handlingUid.set(req.uid);
    this.handleError.set(null);
    this.handleOk.set(null);
    const note = (this.notes()[req.uid] ?? '').trim() || null;
    this.service.handleUpgradeRequest(req.uid, status, note).subscribe({
      next: () => {
        this.handlingUid.set(null);
        this.handleOk.set(`Request from ${req.organisationName} marked ${status === 'DONE' ? 'done' : 'declined'}.`);
        this.loadRequests();
        this.loadOverview();
      },
      error: (err) => {
        this.handlingUid.set(null);
        const errors = (err as { error?: { errors?: string[] } })?.error?.errors;
        this.handleError.set(errors?.length ? errors.join(' ') : 'Could not update the request.');
      },
    });
  }
}
