import { DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged, map, merge, skip, Subject, switchMap } from 'rxjs';
import { PageMeta } from '../../../core/api/api-response.model';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { Company } from '../models/company.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { FiscalPeriodDto } from '../gl/models/gl.model';
import { GlService } from '../gl/gl.service';
import { FixedAssetsService } from './fixed-assets.service';
import type { DepreciationRunPage } from './fixed-assets.service';
import { DepreciationRunDto } from './models/fixed-assets.model';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { formatDate } from '../../../shared/date.util';
const DEFAULT_SIZE = 20;
interface LoadTrigger { page: number }

/**
 * Depreciation Run list screen. Route: /admin/depreciation-runs
 * Company-scoped, paginated. Links to run detail (which includes lines).
 * Links to the preview/post screen via toolbar.
 */
@Component({
  selector: 'app-depreciation-run-list',
  imports: [AppDatePipe, EnumLabelPipe, FormsModule, RouterLink, DecimalPipe, PaginatorComponent],
  templateUrl: './depreciation-run-list.component.html',
  styleUrl: './depreciation-run-list.component.scss',
})
export class DepreciationRunListComponent {
  private readonly faService = inject(FixedAssetsService);
  private readonly glService = inject(GlService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  private readonly periodById = signal<Map<string, FiscalPeriodDto>>(new Map());

  // ── Company context ──────────────────────────────────────────────────────────
  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  // ── List state ───────────────────────────────────────────────────────────────
  readonly rows = signal<DepreciationRunDto[]>([]);
  readonly meta = signal<PageMeta>({ page: 0, size: DEFAULT_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('idle');
  readonly currentPage = signal(0);

  readonly isEmpty = computed(() => this.state() === 'idle' && this.rows().length === 0);
  readonly canDepreciate = computed(() => this.session.hasPermission('FA.DEPRECIATE'));

  private readonly immediateTrigger$ = new Subject<LoadTrigger>();

  constructor() {
    const companyTrigger$ = toObservable(this.selectedCompanyId).pipe(
      skip(1),
      debounceTime(50),
      distinctUntilChanged(),
      map((): LoadTrigger => ({ page: 0 })),
    );

    merge(companyTrigger$, this.immediateTrigger$)
      .pipe(
        switchMap(({ page }) => {
          const companyId = this.selectedCompanyId();
          if (!companyId) return [];
          this.state.set('loading');
          this.currentPage.set(page);
          return this.faService.listRuns(companyId, page, DEFAULT_SIZE);
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: ({ rows, meta }: DepreciationRunPage) => {
          this.rows.set(rows);
          this.meta.set(meta);
          this.state.set('idle');
        },
        error: (err: unknown) =>
          this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
      });

    this.loadCompanies();
  }

  private loadCompanies(): void {
    this.companyState.set('loading');
    this.organisationService.current().subscribe({
      next: (org) => {
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.companyState.set('idle');
            if (list.length > 0) {
              this.selectedCompanyId.set(list[0].id);
              this.load(0);
              this.loadPeriods(list[0].id);
            }
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    if (id) {
      this.load(0);
      this.loadPeriods(id);
    }
  }

  private loadPeriods(companyId: string): void {
    this.glService.listPeriods(companyId).subscribe({
      next: (periods) => {
        this.periodById.set(new Map(periods.map((p) => [p.id, p])));
      },
      error: () => undefined,
    });
  }

  periodLabel(fiscalPeriodId: string): string {
    const p = this.periodById().get(fiscalPeriodId);
    return p ? `Period ${p.periodNo} (${formatDate(p.startDate)})` : '—';
  }

  load(page: number): void {
    if (!this.selectedCompanyId()) return;
    this.immediateTrigger$.next({ page });
  }

  goToPage(page: number): void { this.load(page); }

  prevPage(): void { if (this.currentPage() > 0) this.load(this.currentPage() - 1); }
  nextPage(): void { if (this.meta().hasNext) this.load(this.currentPage() + 1); }
}
