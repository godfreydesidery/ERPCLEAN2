import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { debounceTime, distinctUntilChanged, map, merge, skip, Subject, switchMap } from 'rxjs';
import { PageMeta } from '../../../core/api/api-response.model';
import { SessionStore } from '../../../core/auth/session.store';
import { NotificationDeliveryDto } from './models/notifications.model';
import { NotificationsService, DeliveryLogPage } from './notifications.service';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';

import { AppDatePipe } from '../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { UserNamesService } from '../user/user-names.service';
import { EmptyListComponent } from '../../../shared/empty-list/empty-list.component';
const DEFAULT_SIZE = 20;

interface LoadTrigger { page: number }

/**
 * Admin: notification delivery log — paginated audit trail with channel/outcome filters.
 * Route: /admin/notification-deliveries
 */
@Component({
  selector: 'app-notification-delivery-log',
  imports: [EmptyListComponent, AppDatePipe, EnumLabelPipe, FormsModule, PaginatorComponent],
  templateUrl: './notification-delivery-log.component.html',
  styleUrl: './notification-delivery-log.component.scss',
})
export class NotificationDeliveryLogComponent {
  private readonly svc = inject(NotificationsService);
  protected readonly session = inject(SessionStore);

  // ── List state ───────────────────────────────────────────────────────────────
  readonly rows = signal<NotificationDeliveryDto[]>([]);
  readonly meta = signal<PageMeta>({ page: 0, size: DEFAULT_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('idle');
  readonly currentPage = signal(0);
  /** User id to name; the log carries the id only (W19). */
  readonly userNames = toSignal(inject(UserNamesService).byId(), { initialValue: new Map<string, string>() });

  // ── Filters ──────────────────────────────────────────────────────────────────
  readonly filterChannel = signal('');
  readonly filterOutcome = signal('');

  readonly isEmpty = computed(() => this.state() === 'idle' && this.rows().length === 0);
  readonly canAdmin = computed(() => this.session.hasPermission('NOTIFICATION.ADMIN'));

  private readonly immediateTrigger$ = new Subject<LoadTrigger>();

  constructor() {
    const channelTrigger$ = toObservable(this.filterChannel).pipe(
      skip(1),
      debounceTime(300),
      distinctUntilChanged(),
      map((): LoadTrigger => ({ page: 0 })),
    );
    const outcomeTrigger$ = toObservable(this.filterOutcome).pipe(
      skip(1),
      debounceTime(300),
      distinctUntilChanged(),
      map((): LoadTrigger => ({ page: 0 })),
    );

    merge(channelTrigger$, outcomeTrigger$, this.immediateTrigger$)
      .pipe(
        switchMap(({ page }) => {
          this.state.set('loading');
          this.currentPage.set(page);
          const ch = this.filterChannel().trim().toUpperCase() || undefined;
          const oc = this.filterOutcome().trim().toUpperCase() || undefined;
          return this.svc.listDeliveries(ch, oc, page, DEFAULT_SIZE);
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: ({ rows, meta }: DeliveryLogPage) => {
          this.rows.set(rows);
          this.meta.set(meta);
          this.state.set('idle');
        },
        error: (err: unknown) =>
          this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
      });

    queueMicrotask(() => this.load(0));
  }

  load(page: number): void {
    this.immediateTrigger$.next({ page });
  }

  goToPage(page: number): void { this.load(page); }

  prevPage(): void { if (this.currentPage() > 0) this.load(this.currentPage() - 1); }
  nextPage(): void { if (this.meta().hasNext) this.load(this.currentPage() + 1); }

}
