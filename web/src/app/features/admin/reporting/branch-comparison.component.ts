import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { BarListComponent, BarListRow } from '../../../shared/charts/bar-list.component';
import { CHART_COLORS, toNumber } from '../../../shared/charts/chart-math';
import { firstOfMonthLocal, todayLocal } from '../../../shared/date.util';
import { Company } from '../models/company.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { BranchComparisonDto, BranchPnlColumnDto } from './models/planning.model';
import { ExportFormat } from './models/reporting.model';
import { PlanningReportsService } from './planning-reports.service';
import { downloadBlob } from './reporting.utils';

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/** The metric rows of the side-by-side table, in reading order. */
interface MetricRow {
  key: keyof Pick<
    BranchPnlColumnDto,
    | 'revenue'
    | 'costOfSales'
    | 'grossProfit'
    | 'grossMarginPct'
    | 'operatingExpenses'
    | 'netProfit'
    | 'revenueSharePct'
  >;
  label: string;
  percent?: boolean;
  strong?: boolean;
}

/**
 * Branch Comparison (G-60, PG-12) — the P&L of every branch side by side for a period: revenue,
 * cost of sales, gross margin, operating expenses and net profit, plus a "Company-level" column for
 * postings that carry no branch, and the total. Every figure comes from the general ledger as posted;
 * nothing is shared out between branches.
 *
 * Route: /admin/reporting/branch-comparison. Needs REPORT.PL.VIEW (the endpoint's gate); export
 * additionally REPORT.EXPORT. A branch-limited user sees only their own branches.
 */
@Component({
  selector: 'app-branch-comparison',
  imports: [FormsModule, BarListComponent],
  templateUrl: './branch-comparison.component.html',
  styleUrl: './branch-comparison.component.scss',
})
export class BranchComparisonComponent implements OnInit {
  private readonly planning = inject(PlanningReportsService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  protected readonly session = inject(SessionStore);

  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  readonly fromDate = signal(firstOfMonthLocal());
  readonly toDate = signal(todayLocal());

  readonly report = signal<BranchComparisonDto | null>(null);
  readonly state = signal<LoadState>('idle');
  readonly exporting = signal(false);
  readonly loadError = signal<string | null>(null);

  readonly canView = computed(() => this.session.hasPermission('REPORT.PL.VIEW'));
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.report() === null);

  readonly datesValid = computed(() => {
    const from = String(this.fromDate() ?? '').trim();
    const to = String(this.toDate() ?? '').trim();
    return !!from && !!to && from <= to;
  });

  readonly metrics: MetricRow[] = [
    { key: 'revenue', label: 'Revenue' },
    { key: 'costOfSales', label: 'Cost of sales' },
    { key: 'grossProfit', label: 'Gross profit', strong: true },
    { key: 'grossMarginPct', label: 'Gross margin', percent: true },
    { key: 'operatingExpenses', label: 'Operating expenses' },
    { key: 'netProfit', label: 'Net profit', strong: true },
    { key: 'revenueSharePct', label: 'Share of revenue', percent: true },
  ];

  protected readonly netColor = CHART_COLORS.series2;

  /** Revenue by branch, ranked — the company-level column has no sales, so it is left out. */
  readonly revenueRows = computed<BarListRow[]>(() =>
    (this.report()?.columns ?? [])
      .filter((c) => !c.unallocated)
      .map((c) => ({ key: c.branchUid ?? c.branchName, label: c.branchName, value: toNumber(c.revenue) })),
  );

  /** Net profit by branch, ranked — company-level costs included, so the bars add to the total. */
  readonly netRows = computed<BarListRow[]>(() =>
    [...(this.report()?.columns ?? [])]
      .map((c) => ({
        key: c.branchUid ?? c.branchName,
        label: c.branchName,
        value: toNumber(c.netProfit),
      }))
      .sort((a, b) => b.value - a.value),
  );

  ngOnInit(): void {
    this.organisationService.current().subscribe({
      next: (org) =>
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.companyState.set('idle');
            if (list.length > 0) this.selectedCompanyId.set(list[0].id);
          },
          error: () => this.companyState.set('error'),
        }),
      error: () => this.companyState.set('error'),
    });
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    this.report.set(null);
  }

  run(): void {
    const companyId = this.selectedCompanyId();
    if (!this.canView() || !companyId || !this.datesValid()) return;
    this.state.set('loading');
    this.report.set(null);
    this.loadError.set(null);
    this.planning.branchComparison(companyId, this.from(), this.to()).subscribe({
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
    if (!this.canView() || !this.canExport() || !companyId || !this.datesValid() || this.exporting()) return;
    this.exporting.set(true);
    this.planning.exportBranchComparison(companyId, this.from(), this.to(), format).subscribe({
      next: (blob) => {
        downloadBlob(blob, `branch-comparison_${this.from()}_${this.to()}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: () => this.exporting.set(false),
    });
  }

  /** A cell of the table: money to two places, a percentage, or a dash when there is no value. */
  cell(c: BranchPnlColumnDto, m: MetricRow): string {
    const v = c[m.key];
    if (v === null || v === undefined) return '—';
    const n = toNumber(v);
    const text = n.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
    return m.percent ? `${text} %` : text;
  }

  isNegative(c: BranchPnlColumnDto, m: MetricRow): boolean {
    const v = c[m.key];
    return v !== null && v !== undefined && toNumber(v) < 0;
  }

  private from(): string {
    return String(this.fromDate() ?? '').trim();
  }

  private to(): string {
    return String(this.toDate() ?? '').trim();
  }
}

/** Prefer the server's own sentence: a refusal says what to do. */
function serverMessage(err: unknown): string | null {
  if (err instanceof HttpErrorResponse) {
    const errors = (err.error as { errors?: string[] })?.errors;
    if (errors?.length) return errors[0];
  }
  return null;
}
