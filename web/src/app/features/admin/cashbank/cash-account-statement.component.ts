import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { Company } from '../models/company.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import {
  CashAccountStatementDto,
  CashBankAccountDto,
  CashGlReconciliationDto,
  CashTransactionDto,
} from './models/cashbank.model';
import { CashbankService } from './cashbank.service';
import { formatMoney } from '../../../shared/money.util';
import { ExportFormat } from '../reporting/models/reporting.model';
import { downloadBlob } from '../reporting/reporting.utils';
import { exportErrorMessage, firstOfMonthIso, todayIso } from '../reporting/ledger-export.util';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { LookupFailure, LookupNoticeComponent, lookupFailure } from '../../../shared/lookup-access';
type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/**
 * Cash Account Statement screen. Gated CASH.VIEW.
 * Pick account → current balance + running-balance transaction list
 * + GL reconciliation (book vs linked-GL) indicator.
 *
 * Money coerced as numbers — NEVER call .startsWith/.trim on a money value.
 */
@Component({
  selector: 'app-cash-account-statement',
  imports: [LookupNoticeComponent, AppDatePipe, EnumLabelPipe, FormsModule],
  templateUrl: './cash-account-statement.component.html',
  styleUrl: './cash-account-statement.component.scss',
})
export class CashAccountStatementComponent {
  private readonly cashbankService = inject(CashbankService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  protected readonly session = inject(SessionStore);

  // ── Company context ────────────────────────────────────────────────────────
  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  // ── Account picker ─────────────────────────────────────────────────────────
  readonly accounts = signal<CashBankAccountDto[]>([]);
  /** Why the account list could not be loaded, or null. */
  readonly accountsState = signal<LookupFailure | null>(null);
  readonly selectedAccountUid = signal('');

  // ── Statement data ─────────────────────────────────────────────────────────
  readonly statement = signal<CashAccountStatementDto | null>(null);
  readonly state = signal<LoadState>('idle');

  // ── GL reconciliation ──────────────────────────────────────────────────────
  readonly glRecon = signal<CashGlReconciliationDto | null>(null);
  readonly glReconState = signal<'idle' | 'loading' | 'error'>('idle');

  // ── Permissions ────────────────────────────────────────────────────────────
  readonly canView = computed(() => this.session.hasPermission('CASH.VIEW'));
  /** The export endpoint also requires REPORT.EXPORT server-side — distinct from the view code. */
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));

  // ── Printable statement (export) ───────────────────────────────────────────
  readonly exportFrom = signal(firstOfMonthIso());
  readonly exportTo = signal(todayIso());
  readonly exporting = signal(false);
  readonly exportError = signal<string | null>(null);

  // ── Computed ───────────────────────────────────────────────────────────────

  readonly currentBalance = computed(() => +(this.statement()?.currentBalance ?? 0));

  readonly isEmpty = computed(() => this.state() === 'idle' && this.statement() === null);

  /**
   * Running balance: starts from zero, accumulates IN/OUT chronologically.
   * Returns the same transactions array with a runningBalance per entry.
   */
  readonly txnsWithRunning = computed<Array<CashTransactionDto & { runningBalance: number }>>(() => {
    let running = 0;
    return (this.statement()?.transactions ?? []).map((t) => {
      const amt = +(t.amount ?? 0);
      running += t.direction === 'IN' ? amt : -amt;
      return { ...t, runningBalance: running };
    });
  });

  readonly glDifference = computed(() => +(this.glRecon()?.difference ?? 0));

  readonly glReconciled = computed(() =>
    this.glRecon() !== null && Math.abs(this.glDifference()) < 0.000001,
  );

  constructor() {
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
              this.loadAccounts(list[0].id);
            }
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  private loadAccounts(companyId: string): void {
    this.accountsState.set(null);
    this.cashbankService.listAllAccounts(companyId).subscribe({
      next: (list) => this.accounts.set(list),
      error: (err: unknown) => this.accountsState.set(lookupFailure(err)),
    });
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    this.selectedAccountUid.set('');
    this.statement.set(null);
    this.glRecon.set(null);
    this.state.set('idle');
    if (id) this.loadAccounts(id);
  }

  onAccountChange(uid: string): void {
    this.selectedAccountUid.set(uid);
    this.statement.set(null);
    this.glRecon.set(null);
    if (uid) this.loadStatement(uid);
  }

  private loadStatement(accountUid: string): void {
    this.state.set('loading');
    this.cashbankService.getAccountStatement(accountUid).subscribe({
      next: (data) => {
        this.statement.set(data);
        this.state.set('idle');
        this.loadGlRecon(accountUid);
      },
      error: (err) =>
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
    });
  }

  private loadGlRecon(accountUid: string): void {
    this.glReconState.set('loading');
    this.cashbankService.getGlReconciliation(accountUid).subscribe({
      next: (data) => {
        this.glRecon.set(data);
        this.glReconState.set('idle');
      },
      error: () => this.glReconState.set('error'),
    });
  }

  refresh(): void {
    const uid = this.selectedAccountUid();
    if (uid) this.loadStatement(uid);
  }

  /** Download the account statement for the chosen period (balance b/f + running balance). */
  exportStatement(format: ExportFormat): void {
    const uid = this.selectedAccountUid();
    if (!uid || this.exporting()) return;
    const from = String(this.exportFrom() ?? '').trim();
    const to = String(this.exportTo() ?? '').trim();
    this.exporting.set(true);
    this.exportError.set(null);
    this.cashbankService.exportAccountStatement(uid, from, to, format).subscribe({
      next: (blob) => {
        downloadBlob(blob, `cash-statement_${to || todayIso()}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: (err) => {
        this.exportError.set(exportErrorMessage(err));
        this.exporting.set(false);
      },
    });
  }

  // ── Display helpers ────────────────────────────────────────────────────────

  /** Coerce + format money with thousand separators (shared util). */
  readonly fmtMoney = formatMoney;

}
