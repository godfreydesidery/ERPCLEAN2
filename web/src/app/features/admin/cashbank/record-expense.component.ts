import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { todayLocal } from '../../../shared/date.util';
import { INVALID_AMOUNT_MESSAGE, formatMoney, normaliseAmount } from '../../../shared/money.util';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';
import { CompanyService } from '../company/company.service';
import { Company } from '../models/company.model';
import { OrganisationService } from '../organisation/organisation.service';
import { CashbankService } from './cashbank.service';
import {
  CashAccountOptionDto,
  ExpenseDto,
  ExpenseKind,
  ExpenseKindDto,
  RecordExpenseRequest,
} from './models/cashbank.model';

/**
 * Record expense (ADR-0093): what for, how much, from which account, when. The server picks the
 * ledger account. Gated CASH.ENTRY.RECORD; without CASH.VIEW the list
 * holds only what the person recorded.
 *
 * Repeat only fills the form in: nothing is recorded until a person presses the button.
 */
@Component({
  selector: 'app-record-expense',
  imports: [AppDatePipe, FormsModule, RouterLink, RequiredFieldsDirective],
  templateUrl: './record-expense.component.html',
})
export class RecordExpenseComponent {
  private readonly cashbank = inject(CashbankService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  readonly companies = signal<Company[]>([]);
  readonly companyUid = signal('');
  readonly kinds = signal<ExpenseKindDto[]>([]);
  readonly accounts = signal<CashAccountOptionDto[]>([]);
  readonly expenses = signal<ExpenseDto[]>([]);
  readonly loadFailed = signal(false);
  readonly listFailed = signal(false);

  readonly kind = signal<ExpenseKind | ''>('');
  readonly amount = signal('');
  readonly paidOn = signal(todayLocal());
  readonly accountUid = signal('');
  readonly note = signal('');
  readonly vatAmount = signal('');
  /** Set while the form holds a copy of an earlier expense. */
  readonly repeating = signal(false);

  readonly saving = signal(false);
  readonly formError = signal<string | null>(null);
  readonly today = todayLocal();

  readonly canRecord = computed(() => this.session.hasPermission('CASH.ENTRY.RECORD'));
  readonly canView = computed(() => this.session.hasPermission('CASH.VIEW'));

  readonly fmtMoney = formatMoney;

  constructor() {
    if (!this.canRecord()) return;
    this.cashbank.expenseKinds().subscribe({
      next: (k) => this.kinds.set(k),
      error: () => this.loadFailed.set(true),
    });
    this.organisationService.current().subscribe({
      next: (org) =>
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            if (list.length > 0) this.onCompanyChange(list[0].uid);
          },
          error: () => this.loadFailed.set(true),
        }),
      error: () => this.loadFailed.set(true),
    });
  }

  private company(): Company | undefined {
    return this.companies().find((c) => c.uid === this.companyUid());
  }

  onCompanyChange(uid: string): void {
    this.companyUid.set(uid);
    this.accountUid.set('');
    this.accounts.set([]);
    const company = this.company();
    if (!company) return;
    this.cashbank.listAccountOptions(company.id).subscribe({
      next: (list) => {
        this.accounts.set(list);
        // This branch's cash first: that is where a shop pays from.
        const usual =
          list.find((a) => a.accountType === 'CASH' && a.inCurrentBranch) ??
          list.find((a) => a.isDefault);
        if (usual) this.accountUid.set(usual.uid);
      },
      error: () => this.loadFailed.set(true),
    });
    this.loadExpenses();
  }

  private loadExpenses(): void {
    const company = this.company();
    if (!company) return;
    this.listFailed.set(false);
    this.cashbank.recentExpenses(company.id).subscribe({
      next: (rows) => this.expenses.set(rows),
      error: () => this.listFailed.set(true),
    });
  }

  repeat(e: ExpenseDto): void {
    if (!e.kind) return;
    this.kind.set(e.kind);
    this.amount.set(String(+e.amount));
    this.note.set(e.note ?? '');
    this.vatAmount.set('');
    this.paidOn.set(todayLocal());
    if (this.accounts().some((a) => a.uid === e.cashBankAccountUid)) {
      this.accountUid.set(e.cashBankAccountUid);
    }
    this.formError.set(null);
    this.repeating.set(true);
    document.getElementById('expAmount')?.focus();
  }

  submit(): void {
    if (this.saving()) return;
    const amount = normaliseAmount(this.amount());
    const vat = normaliseAmount(this.vatAmount());
    const kind = this.kind();
    if (!kind) { this.formError.set('Choose what the money was for.'); return; }
    if (amount === null || vat === null) { this.formError.set(INVALID_AMOUNT_MESSAGE); return; }
    if (!(+amount > 0)) { this.formError.set('Enter how much was paid.'); return; }
    if (vat && +vat >= +amount) { this.formError.set('The VAT must be less than the amount paid.'); return; }
    if (!this.accountUid()) { this.formError.set('Choose where the money was paid from.'); return; }
    if (!this.paidOn()) { this.formError.set('Enter the date it was paid.'); return; }

    const request: RecordExpenseRequest = {
      companyUid: this.companyUid(),
      kind,
      amount,
      paidOn: this.paidOn(),
      cashBankAccountUid: this.accountUid(),
      note: this.note().trim() || undefined,
      vatAmount: vat && +vat > 0 ? vat : undefined,
    };
    this.saving.set(true);
    this.formError.set(null);
    this.cashbank.recordExpense(request).subscribe({
      next: (e) => {
        this.saving.set(false);
        this.alerts.success('Expense recorded', `${e.what}, ${e.currency} ${formatMoney(e.amount)}`);
        this.kind.set('');
        this.amount.set('');
        this.note.set('');
        this.vatAmount.set('');
        this.repeating.set(false);
        this.loadExpenses();
      },
      error: (err: unknown) => {
        this.saving.set(false);
        const errors = err instanceof HttpErrorResponse
          ? (err.error as { errors?: string[] } | null)?.errors : null;
        this.formError.set(errors?.[0] ?? 'Could not record the expense.');
      },
    });
  }
}
