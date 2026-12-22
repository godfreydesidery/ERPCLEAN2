import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { debounceTime, distinctUntilChanged, of, Subject, switchMap } from 'rxjs';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { ReportFilterOptionsService } from '../reporting/report-filter-options.service';
import { SessionStore } from '../../../core/auth/session.store';
import { Company } from '../models/company.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { CustomerModel } from '../models/party.model';
import { CustomerService } from '../parties/customer.service';
import { ArAgeingRowDto, ArBalanceDto } from './models/ar.model';
import { ArService } from './ar.service';
import { formatMoney } from '../../../shared/money.util';
import { ExportFormat } from '../reporting/models/reporting.model';
import { downloadBlob } from '../reporting/reporting.utils';
import { exportErrorMessage, todayIso } from '../reporting/ledger-export.util';

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/**
 * AR Ageing — company-wide ageing report across all customers, plus per-customer balance lookup.
 * Gated AR.STATEMENT.VIEW.
 */
@Component({
  selector: 'app-ar-ageing',
  imports: [FormsModule, UidPickerComponent],
  templateUrl: './ar-ageing.component.html',
  styleUrl: './ar-ageing.component.scss',
})
export class ArAgeingComponent {
  private readonly arService = inject(ArService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly customerService = inject(CustomerService);
  private readonly filterOptions = inject(ReportFilterOptionsService);
  protected readonly session = inject(SessionStore);

  // ── Company context ────────────────────────────────────────────────────────
  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  /** S-44: optional branch narrowing — the open items raised at that branch. Empty = company-wide. */
  readonly branchUid = signal('');
  readonly branchOptions = signal<UidOption[]>([]);
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  // ── Ageing data ────────────────────────────────────────────────────────────
  readonly ageingRows = signal<ArAgeingRowDto[]>([]);
  readonly state = signal<LoadState>('idle');

  // ── Balance lookup ─────────────────────────────────────────────────────────
  readonly balanceCustomerQ = signal('');
  readonly balanceCustomerResults = signal<CustomerModel[]>([]);
  readonly selectedBalanceCustomer = signal<{ uid: string; label: string } | null>(null);
  readonly balance = signal<ArBalanceDto | null>(null);
  readonly balanceState = signal<LoadState>('idle');

  // ── Permissions ────────────────────────────────────────────────────────────
  readonly canView = computed(() => this.session.hasPermission('AR.STATEMENT.VIEW'));
  /** The export endpoint also requires REPORT.EXPORT server-side — distinct from the view code. */
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.ageingRows().length === 0);

  // ── Export ─────────────────────────────────────────────────────────────────
  readonly exporting = signal(false);
  readonly exportError = signal<string | null>(null);

  private readonly balanceCustomerSearch$ = new Subject<string>();

  constructor() {
    this.balanceCustomerSearch$
      .pipe(
        debounceTime(300),
        distinctUntilChanged(),
        switchMap((q) => {
          const companyId = this.selectedCompanyId();
          if (!companyId || !q.trim()) { this.balanceCustomerResults.set([]); return []; }
          return this.customerService.list(companyId, q.trim(), 0, 10);
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: ({ rows }) => this.balanceCustomerResults.set(rows.filter((c) => c.status === 'ACTIVE')),
        error: () => this.balanceCustomerResults.set([]),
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
              this.loadBranchOptions(list[0]);
              this.loadAgeing();
            }
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  /** Only the branches the caller may read (the server refuses any other branch filter). */
  private loadBranchOptions(company: Company): void {
    this.filterOptions.branchOptions(of(company)).subscribe((opts) => this.branchOptions.set(opts));
  }

  onBranchChange(uid: string): void {
    this.branchUid.set(uid ?? '');
    this.loadAgeing();
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    this.branchUid.set('');
    this.branchOptions.set([]);
    const company = this.companies().find((c) => c.id === id);
    if (company) this.loadBranchOptions(company);
    this.ageingRows.set([]);
    this.balance.set(null);
    this.selectedBalanceCustomer.set(null);
    this.balanceCustomerQ.set('');
    if (id) this.loadAgeing();
  }

  loadAgeing(): void {
    const companyId = this.selectedCompanyId();
    if (!companyId) return;
    this.state.set('loading');
    this.arService.getAgeing(companyId, this.branchUid() || null).subscribe({
      next: (rows) => { this.ageingRows.set(rows); this.state.set('idle'); },
      error: (err) =>
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
    });
  }

  /** Download the per-customer ageing (buckets per customer + totals) as at today. */
  exportAgeing(format: ExportFormat): void {
    const companyId = this.selectedCompanyId();
    if (!companyId || this.exporting()) return;
    this.exporting.set(true);
    this.exportError.set(null);
    this.arService.exportAgeing(companyId, format, undefined, this.branchUid() || null).subscribe({
      next: (blob) => {
        downloadBlob(blob, `ar-ageing_${todayIso()}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: (err) => {
        this.exportError.set(exportErrorMessage(err));
        this.exporting.set(false);
      },
    });
  }

  // ── Balance lookup ─────────────────────────────────────────────────────────

  onBalanceCustomerChange(q: string): void {
    this.balanceCustomerQ.set(q);
    if (!q.trim()) {
      this.selectedBalanceCustomer.set(null);
      this.balanceCustomerResults.set([]);
      this.balance.set(null);
    } else {
      this.selectedBalanceCustomer.set(null);
      this.balanceCustomerSearch$.next(q);
    }
  }

  selectBalanceCustomer(c: CustomerModel): void {
    this.selectedBalanceCustomer.set({ uid: c.uid, label: `${c.code} — ${c.displayName}` });
    this.balanceCustomerQ.set(`${c.code} — ${c.displayName}`);
    this.balanceCustomerResults.set([]);
    this.loadBalance(c.uid);
  }

  private loadBalance(customerUid: string): void {
    const companyId = this.selectedCompanyId();
    if (!companyId) return;
    this.balanceState.set('loading');
    this.balance.set(null);
    this.arService.getBalance(companyId, customerUid).subscribe({
      next: (b) => { this.balance.set(b); this.balanceState.set('idle'); },
      error: (err) =>
        this.balanceState.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
    });
  }

  // ── Display helpers ────────────────────────────────────────────────────────

  /** Coerce + format money with thousand separators (shared util). */
  readonly fmtMoney = formatMoney;
}
