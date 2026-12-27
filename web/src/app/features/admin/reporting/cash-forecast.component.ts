import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { CHART_COLORS, toNumber } from '../../../shared/charts/chart-math';
import { TrendChartComponent, TrendSeries } from '../../../shared/charts/trend-chart.component';
import { UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { Company } from '../models/company.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { CashForecastDto, CashForecastInputDto } from './models/planning.model';
import { ExportFormat } from './models/reporting.model';
import { PlanningReportsService } from './planning-reports.service';
import { downloadBlob } from './reporting.utils';
import { StatementBranchFilterState } from './statement-branch-filter';
import { AppDatePipe } from '../../../shared/app-date.pipe';

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/**
 * Cash Forecast (G-60, PG-14) — an ESTIMATE of cash and bank week by week for the coming weeks:
 * today's balance in the ledger, plus what customers owe by due date, less what is owed to suppliers
 * by due date and payroll, plus active standing orders. Every input is listed beside it, and so is
 * what it leaves out (tax, till sales not yet made, unbilled purchases), so nobody mistakes it for a
 * promise.
 *
 * Route: /admin/reporting/cash-forecast. Needs REPORT.CASHFLOW.VIEW (the endpoint's gate); export
 * additionally REPORT.EXPORT. Optional branch filter (never the company-level slice).
 */
@Component({
  selector: 'app-cash-forecast',
  imports: [AppDatePipe, FormsModule, UidPickerComponent, TrendChartComponent],
  templateUrl: './cash-forecast.component.html',
  styleUrl: './cash-forecast.component.scss',
})
export class CashForecastComponent implements OnInit {
  private readonly planning = inject(PlanningReportsService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  protected readonly session = inject(SessionStore);

  readonly weekChoices = [4, 8, 13, 26];

  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');
  readonly weeks = signal(8);

  /** A forecast takes a branch but not the company-level slice. */
  readonly branch = new StatementBranchFilterState(false);

  readonly report = signal<CashForecastDto | null>(null);
  readonly state = signal<LoadState>('idle');
  readonly exporting = signal(false);
  readonly loadError = signal<string | null>(null);

  readonly canView = computed(() => this.session.hasPermission('REPORT.CASHFLOW.VIEW'));
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.report() === null);

  readonly chartLabels = computed(() =>
    (this.report()?.weekRows ?? []).map((w) => `W${w.weekNo} ${shortDate(w.toDate)}`),
  );

  readonly chartSeries = computed<TrendSeries[]>(() => {
    const rows = this.report()?.weekRows ?? [];
    return [
      {
        key: 'closing',
        name: 'Cash at week end',
        color: CHART_COLORS.series1,
        values: rows.map((w) => toNumber(w.closingBalance)),
        area: true,
      },
    ];
  });

  readonly includedInputs = computed<CashForecastInputDto[]>(() =>
    (this.report()?.inputs ?? []).filter((i) => i.included),
  );

  readonly contextInputs = computed<CashForecastInputDto[]>(() =>
    (this.report()?.inputs ?? []).filter((i) => !i.included),
  );

  /** True when the balance is forecast to go below zero in some week. */
  readonly goesNegative = computed(() => {
    const low = this.report()?.lowestClosing;
    return low !== null && low !== undefined && toNumber(low) < 0;
  });

  ngOnInit(): void {
    this.organisationService.current().subscribe({
      next: (org) =>
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.companyState.set('idle');
            if (list.length > 0) {
              this.selectedCompanyId.set(list[0].id);
              this.branch.loadFor(list[0].uid);
            }
          },
          error: () => this.companyState.set('error'),
        }),
      error: () => this.companyState.set('error'),
    });
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    this.report.set(null);
    this.branch.loadFor(this.companies().find((c) => c.id === id)?.uid);
  }

  onBranchChange(value: string | null): void {
    this.branch.value.set(value ?? '');
    this.report.set(null);
  }

  onWeeksChange(value: number | string): void {
    this.weeks.set(Number(value));
    this.report.set(null);
  }

  run(): void {
    const companyId = this.selectedCompanyId();
    if (!this.canView() || !companyId) return;
    this.state.set('loading');
    this.report.set(null);
    this.loadError.set(null);
    this.planning
      .cashForecast(companyId, this.weeks(), this.branch.filter().branchUid ?? null)
      .subscribe({
        next: (dto) => {
          this.report.set(dto);
          this.state.set('idle');
        },
        error: (err: unknown) => {
          this.loadError.set(serverMessage(err));
          this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error');
        },
      });
  }

  export(format: ExportFormat): void {
    const companyId = this.selectedCompanyId();
    if (!this.canView() || !this.canExport() || !companyId || this.exporting()) return;
    this.exporting.set(true);
    this.planning
      .exportCashForecast(companyId, this.weeks(), format, this.branch.filter().branchUid ?? null)
      .subscribe({
        next: (blob) => {
          const start = this.report()?.startDate ?? 'today';
          downloadBlob(blob, `cash-forecast_${start}_${this.weeks()}w.${format.toLowerCase()}`);
          this.exporting.set(false);
        },
        error: () => this.exporting.set(false),
      });
  }

  money(v: number | string | null | undefined): string {
    if (v === null || v === undefined) return '—';
    return toNumber(v).toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  }

  isNegative(v: number | string | null | undefined): boolean {
    return v !== null && v !== undefined && toNumber(v) < 0;
  }
}

/** "2026-12-29" → "29 Dec". */
function shortDate(iso: string): string {
  const [y, m, d] = iso.split('-').map(Number);
  if (!y || !m || !d) return iso;
  const months = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  return `${d} ${months[m - 1]}`;
}

/** Prefer the server's own sentence: a branch refusal says what to do. */
function serverMessage(err: unknown): string | null {
  if (err instanceof HttpErrorResponse) {
    const errors = (err.error as { errors?: string[] })?.errors;
    if (errors?.length) return errors[0];
  }
  return null;
}
