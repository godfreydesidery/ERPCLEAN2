import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable, Subject, catchError, of, switchMap } from 'rxjs';
import { PageMeta } from '../../../../core/api/api-response.model';
import { SessionStore } from '../../../../core/auth/session.store';
import { AppDatePipe } from '../../../../shared/app-date.pipe';
import { PaginatorComponent } from '../../../../shared/paginator/paginator.component';
import { UidOption, UidPickerComponent } from '../../../../shared/uid-picker/uid-picker.component';
import { ReportFilterOptionsService, fmtMoneyOrDash } from '../../reporting/report-filter-options.service';
import { BatchContextService } from './batch-context.service';
import { GiveBatchComponent } from './give-batch.component';
import { BatchReportRow, BatchReportStatus, BatchReportSummary } from './stock-batch.model';
import { StockBatchService } from './stock-batch.service';
import { EmptyListComponent } from '../../../../shared/empty-list/empty-list.component';

const DEFAULT_SIZE = 20;

/** Batch report. Route: /admin/stock/batches. */
@Component({
  selector: 'app-stock-batch-list',
  imports: [EmptyListComponent, FormsModule, RouterLink, AppDatePipe, PaginatorComponent, UidPickerComponent, GiveBatchComponent],
  templateUrl: './stock-batch-list.component.html',
  styleUrl: './stock-batch-list.component.scss',
})
export class StockBatchListComponent {
  private readonly batchService = inject(StockBatchService);
  private readonly context = inject(BatchContextService);
  private readonly filterOptions = inject(ReportFilterOptionsService);
  protected readonly session = inject(SessionStore);

  readonly companyId = signal('');
  readonly branchOptions = signal<UidOption[]>([]);
  readonly branchUid = signal('');
  readonly productUid = signal('');
  readonly status = signal<BatchReportStatus>('ALL');

  readonly rows = signal<BatchReportRow[]>([]);
  readonly meta = signal<PageMeta>({ page: 0, size: DEFAULT_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('loading');
  readonly summary = signal<BatchReportSummary | null>(null);
  readonly giving = signal(false);

  readonly showValue = computed(() => this.rows().some((r) => r.value !== null));
  readonly canTrace = computed(() => this.session.hasPermission('INVENTORY.BATCH.VIEW'));
  readonly canAssign = computed(() => this.session.hasPermission('STOCK.ADJUST'));

  protected readonly money = fmtMoneyOrDash;

  private readonly load$ = new Subject<number>();

  readonly searchProducts = (q: string): Observable<readonly UidOption[]> =>
    this.context.searchProducts(this.companyId(), q);

  constructor() {
    this.load$
      .pipe(
        switchMap((page) => {
          this.state.set('loading');
          return this.batchService
            .report(
              { branchUid: this.branchUid(), productUid: this.productUid(), status: this.status() },
              page,
              DEFAULT_SIZE,
            )
            .pipe(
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

    this.context.company().subscribe({
      next: (c) => this.companyId.set(c?.id ?? ''),
      error: () => undefined,
    });
    this.filterOptions.branchOptions().subscribe((o) => this.branchOptions.set(o));
    this.load(0);
    this.loadSummary();
  }

  load(page: number): void {
    this.load$.next(page);
  }

  private loadSummary(): void {
    this.batchService.summary().subscribe({
      next: (s) => this.summary.set(s),
      error: () => this.summary.set(null),
    });
  }

  onBranch(uid: string): void {
    this.branchUid.set(uid);
    this.load(0);
  }

  onProduct(uid: string): void {
    this.productUid.set(uid);
    this.load(0);
  }

  onStatus(status: BatchReportStatus): void {
    this.status.set(status);
    this.load(0);
  }

  clearFilters(): void {
    this.branchUid.set('');
    this.productUid.set('');
    this.status.set('ALL');
    this.load(0);
  }

  onBatchSaved(): void {
    this.giving.set(false);
    this.load(0);
    this.loadSummary();
  }
}
