import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Subject, catchError, of, switchMap } from 'rxjs';
import { PageMeta } from '../../../../core/api/api-response.model';
import { SessionStore } from '../../../../core/auth/session.store';
import { AppDatePipe } from '../../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../../shared/enum-label.pipe';
import { PaginatorComponent } from '../../../../shared/paginator/paginator.component';
import { fmtMoneyOrDash } from '../../reporting/report-filter-options.service';
import {
  WRITE_OFF_REASONS,
  WriteOffDto,
  WriteOffFilter,
  WriteOffSummaryRow,
  reasonLabel,
} from './write-off.model';
import { WriteOffService } from './write-off.service';
import { EmptyListComponent } from '../../../../shared/empty-list/empty-list.component';

const DEFAULT_SIZE = 20;

/**
 * Stock write-offs. Route: /admin/stock/write-offs. Someone with only STOCK.WRITEOFF.CREATE gets their
 * own documents from the server, and no summary by reason.
 */
@Component({
  selector: 'app-write-off-list',
  imports: [EmptyListComponent, FormsModule, RouterLink, AppDatePipe, EnumLabelPipe, PaginatorComponent],
  templateUrl: './write-off-list.component.html',
})
export class WriteOffListComponent {
  private readonly writeOffs = inject(WriteOffService);
  private readonly session = inject(SessionStore);

  readonly filter = signal<WriteOffFilter>({ status: '', reason: '', from: '', to: '' });
  readonly rows = signal<WriteOffDto[]>([]);
  readonly meta = signal<PageMeta>({ page: 0, size: DEFAULT_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('loading');
  readonly summary = signal<WriteOffSummaryRow[]>([]);

  readonly canCreate = computed(() => this.session.hasPermission('STOCK.WRITEOFF.CREATE'));
  readonly showValue = computed(() => this.rows().some((r) => r.totalValue !== null));

  protected readonly reasons = WRITE_OFF_REASONS;
  protected readonly reasonLabel = reasonLabel;
  protected readonly money = fmtMoneyOrDash;

  private readonly load$ = new Subject<number>();

  constructor() {
    this.load$
      .pipe(
        switchMap((page) => {
          this.state.set('loading');
          return this.writeOffs.list(this.filter(), page, DEFAULT_SIZE).pipe(
            catchError((err: unknown) => {
              this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error');
              return of(null);
            }),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((result) => {
        if (!result) return;
        this.rows.set(result.rows);
        this.meta.set(result.meta);
        this.state.set('idle');
      });
    this.load(0);
    this.loadSummary();
  }

  load(page: number): void {
    this.load$.next(page);
  }

  setFilter(change: Partial<WriteOffFilter>): void {
    this.filter.update((f) => ({ ...f, ...change }));
    this.load(0);
    if ('from' in change || 'to' in change) this.loadSummary();
  }

  private loadSummary(): void {
    if (!this.session.hasPermission('INVENTORY.EXPIRY.VIEW')) return;
    const { from, to } = this.filter();
    this.writeOffs.summary(from, to).subscribe({
      next: (rows) => this.summary.set(rows),
      error: () => this.summary.set([]),
    });
  }
}
