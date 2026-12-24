import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { todayLocal } from '../../../shared/date.util';
import { UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { Company } from '../models/company.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { ExportFormat } from './models/reporting.model';
import { PlanningReportsService } from './planning-reports.service';
import { downloadBlob } from './reporting.utils';
import { StatementBranchFilterState } from './statement-branch-filter';

interface PackSection {
  title: string;
  detail: string;
  /** Permission codes the section needs beyond the pack's own; empty = always in the pack. */
  needs: string[];
}

/**
 * Management Accounts Pack (G-60, PF-14) — one download for a month: P&L with the prior month and
 * the year to date, the balance sheet, branch results, the cash forecast, debtors and creditors
 * ageing and the top products. Nothing is stored; the pack is assembled from the same statements as
 * the screens when it is downloaded.
 *
 * Route: /admin/reporting/management-pack. Needs REPORT.PL.VIEW, REPORT.BS.VIEW and REPORT.EXPORT
 * (the endpoint's gate). A section whose own screen the user cannot open is left out of the file,
 * and the file says so; the list below shows the same before downloading.
 */
@Component({
  selector: 'app-management-pack',
  imports: [FormsModule, UidPickerComponent],
  templateUrl: './management-pack.component.html',
})
export class ManagementPackComponent implements OnInit {
  private readonly planning = inject(PlanningReportsService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  protected readonly session = inject(SessionStore);

  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  /** YYYY-MM; defaults to last month — the month a pack is usually made for. */
  readonly month = signal(lastMonth());
  readonly maxMonth = todayLocal().slice(0, 7);
  readonly branch = new StatementBranchFilterState(false);

  readonly exporting = signal<ExportFormat | null>(null);
  readonly error = signal<string | null>(null);

  readonly canDownload = computed(
    () =>
      this.session.hasPermission('REPORT.PL.VIEW') &&
      this.session.hasPermission('REPORT.BS.VIEW') &&
      this.session.hasPermission('REPORT.EXPORT'),
  );

  readonly monthValid = computed(() => {
    const m = String(this.month() ?? '').trim();
    return /^\d{4}-\d{2}$/.test(m) && m <= this.maxMonth;
  });

  readonly sections: PackSection[] = [
    { title: 'Profit and loss', detail: 'The month, the month before and the year to date.', needs: [] },
    { title: 'Balance sheet', detail: 'At the month end, against the month before.', needs: [] },
    { title: 'Branches', detail: 'Each branch’s profit and loss for the month, ranked by revenue.', needs: [] },
    {
      title: 'Cash forecast',
      detail: 'Eight weeks from today — an estimate, with its inputs.',
      needs: ['REPORT.CASHFLOW.VIEW'],
    },
    {
      title: 'Debtors and creditors ageing',
      detail: 'Open invoices and bills today, by days past due.',
      needs: ['AR.VIEW', 'AP.VIEW'],
    },
    {
      title: 'Top products',
      detail: 'The month’s ten best sellers by net sales, with profit.',
      needs: ['SALES.INVOICE.VIEW', 'INVENTORY.VALUATION.VIEW'],
    },
  ];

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
    this.branch.loadFor(this.companies().find((c) => c.id === id)?.uid);
  }

  onBranchChange(value: string | null): void {
    this.branch.value.set(value ?? '');
  }

  included(s: PackSection): boolean {
    return s.needs.every((code) => this.session.hasPermission(code));
  }

  download(format: ExportFormat): void {
    const companyId = this.selectedCompanyId();
    if (!this.canDownload() || !companyId || !this.monthValid() || this.exporting()) return;
    const [year, month] = this.month().split('-').map(Number);
    this.exporting.set(format);
    this.error.set(null);
    this.planning
      .exportManagementPack(companyId, year, month, format, this.branch.filter().branchUid ?? null)
      .subscribe({
        next: (blob) => {
          downloadBlob(blob, `management-accounts_${this.month()}.${format.toLowerCase()}`);
          this.exporting.set(null);
        },
        error: (err: unknown) => {
          this.error.set(
            serverMessage(err) ?? 'Could not make the management pack. Please try again.',
          );
          this.exporting.set(null);
        },
      });
  }
}

/** Last month as YYYY-MM in the business zone. */
function lastMonth(): string {
  const [y, m] = todayLocal().split('-').map(Number);
  const year = m === 1 ? y - 1 : y;
  const month = m === 1 ? 12 : m - 1;
  return `${year}-${String(month).padStart(2, '0')}`;
}

/**
 * Prefer the server's own sentence. A blob request's error body is itself a Blob, so it cannot be
 * read synchronously; a plain object body (tests, proxies) still yields its first message.
 */
function serverMessage(err: unknown): string | null {
  if (err instanceof HttpErrorResponse) {
    const errors = (err.error as { errors?: string[] } | null)?.errors;
    if (Array.isArray(errors) && errors.length) return errors[0];
    if (err.status === 403) return "You don't have permission to download this pack.";
  }
  return null;
}
