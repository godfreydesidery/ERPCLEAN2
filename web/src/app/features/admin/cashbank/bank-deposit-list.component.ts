import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { PageMeta } from '../../../core/api/api-response.model';
import { SessionStore } from '../../../core/auth/session.store';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';
import { fmtMoneyOrDash } from '../reporting/report-filter-options.service';
import { CompanyService } from '../company/company.service';
import { Company } from '../models/company.model';
import { OrganisationService } from '../organisation/organisation.service';
import { CashbankService } from './cashbank.service';
import { BankDepositDto } from './models/cashbank.model';
import { EmptyListComponent } from '../../../shared/empty-list/empty-list.component';

const PAGE_SIZE = 20;

/** Cash taken to the bank, one row per slip (ADR-0084 A-10). CASH.VIEW or CASH.DEPOSIT.RECORD. */
@Component({
  selector: 'app-bank-deposit-list',
  imports: [EmptyListComponent, AppDatePipe, FormsModule, PaginatorComponent, RouterLink],
  templateUrl: './bank-deposit-list.component.html',
})
export class BankDepositListComponent {
  private readonly cashbank = inject(CashbankService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly session = inject(SessionStore);

  readonly companies = signal<Company[]>([]);
  readonly companyId = signal('');
  readonly from = signal('');
  readonly to = signal('');
  readonly rows = signal<BankDepositDto[]>([]);
  readonly meta = signal<PageMeta>({ page: 0, size: PAGE_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly state = signal<'loading' | 'idle' | 'error'>('loading');
  readonly canRecord = computed(() => this.session.hasPermission('CASH.DEPOSIT.RECORD'));
  readonly fmtMoney = fmtMoneyOrDash;
  private request = 0;

  constructor() {
    this.organisationService.current().subscribe({
      next: (org) =>
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.companyId.set(list[0]?.id ?? '');
            this.load(0);
          },
          error: () => this.state.set('error'),
        }),
      error: () => this.state.set('error'),
    });
  }

  onCompanyChange(id: string): void {
    this.companyId.set(id);
    this.load(0);
  }

  clearFilters(): void {
    this.from.set('');
    this.to.set('');
    this.load(0);
  }

  load(page: number): void {
    const companyId = this.companyId();
    if (!companyId) {
      this.state.set('idle');
      return;
    }
    const request = ++this.request;
    this.state.set('loading');
    this.cashbank.listDeposits(companyId, { from: this.from(), to: this.to() }, page, PAGE_SIZE).subscribe({
      next: ({ rows, meta }) => {
        if (request !== this.request) return;
        this.rows.set(rows);
        this.meta.set(meta);
        this.state.set('idle');
      },
      error: () => {
        if (request === this.request) this.state.set('error');
      },
    });
  }
}
