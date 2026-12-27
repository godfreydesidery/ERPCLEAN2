import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AlertService } from '../../../core/feedback/alert.service';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { todayLocal } from '../../../shared/date.util';
import { LookupFailure, LookupNoticeComponent, lookupFailure } from '../../../shared/lookup-access';
import { serverMessage } from '../../../shared/server-message';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { CompanyService } from '../company/company.service';
import { Company } from '../models/company.model';
import { OrganisationService } from '../organisation/organisation.service';
import { fmtMoneyOrDash } from '../reporting/report-filter-options.service';
import { CashbankService } from './cashbank.service';
import { CashAccountOptionDto, OpenDepositSessionDto, RecordBankDepositRequest } from './models/cashbank.model';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';

/**
 * Records cash taken to the bank (ADR-0084 A-10): tick the closed shifts it came from and the amount
 * fills in. CASH.DEPOSIT.RECORD.
 *
 * What a shift adds depends on where the cash is taken from: the drawer's cash account holds what was
 * counted at close, a safe holds what was dropped into it. The amount stays editable, and once typed
 * it is left alone.
 */
@Component({
  selector: 'app-record-deposit',
  imports: [RequiredFieldsDirective, AppDatePipe, FormsModule, LookupNoticeComponent, RouterLink, UidPickerComponent],
  templateUrl: './record-deposit.component.html',
})
export class RecordDepositComponent {
  private readonly cashbank = inject(CashbankService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly alerts = inject(AlertService);
  private readonly router = inject(Router);

  readonly companies = signal<Company[]>([]);
  readonly companyId = signal('');
  readonly accounts = signal<CashAccountOptionDto[]>([]);
  readonly accountsState = signal<'idle' | LookupFailure>('idle');
  readonly sessions = signal<OpenDepositSessionDto[]>([]);
  readonly sessionsState = signal<'loading' | 'idle' | 'error'>('loading');
  readonly chosen = signal<ReadonlySet<string>>(new Set());

  readonly depositDate = signal(todayLocal());
  readonly slipNumber = signal('');
  readonly fromAccountUid = signal('');
  readonly bankAccountUid = signal('');
  readonly typedAmount = signal<string | null>(null);
  readonly note = signal('');
  readonly saving = signal(false);
  readonly formError = signal<string | null>(null);
  readonly fmtMoney = fmtMoneyOrDash;

  readonly cashOptions = computed(() => this.optionsOf('CASH'));
  readonly bankOptions = computed(() => this.optionsOf('BANK'));

  private readonly chosenSessions = computed(() => this.sessions().filter((s) => this.chosen().has(s.uid)));
  readonly countedTotal = computed(() => this.total((s) => s.countedCashAmount));
  readonly safeTotal = computed(() => this.total((s) => s.safeDropTotal));
  private readonly suggested = computed(() => {
    const from = this.accounts().find((a) => a.uid === this.fromAccountUid());
    const fromSafe = !!from && !from.isDefault && this.safeTotal() > 0;
    return fromSafe ? this.safeTotal() : this.countedTotal();
  });
  readonly amount = computed(() => this.typedAmount() ?? (this.suggested() > 0 ? String(this.suggested()) : ''));

  constructor() {
    this.organisationService.current().subscribe({
      next: (org) =>
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            if (list[0]) this.onCompanyChange(list[0].id);
            else this.sessionsState.set('idle');
          },
          error: () => this.sessionsState.set('error'),
        }),
      error: () => this.sessionsState.set('error'),
    });
  }

  /** Rounded to the 4 decimals money is kept in, so adding fractions cannot leave a longer tail. */
  private total(of: (s: OpenDepositSessionDto) => number | string | null): number {
    return +this.chosenSessions().reduce((t, s) => t + +(of(s) ?? 0), 0).toFixed(4);
  }

  private optionsOf(type: 'CASH' | 'BANK'): UidOption[] {
    return this.accounts()
      .filter((a) => a.accountType === type)
      .map((a) => ({ uid: a.uid, label: a.name, hint: a.code }));
  }

  onCompanyChange(companyId: string): void {
    this.companyId.set(companyId);
    this.accounts.set([]);
    this.accountsState.set('idle');
    this.sessions.set([]);
    this.chosen.set(new Set());
    this.fromAccountUid.set('');
    this.bankAccountUid.set('');
    this.typedAmount.set(null);
    this.sessionsState.set('loading');
    this.cashbank.listAccountOptions(companyId).subscribe({
      next: (list) => {
        if (companyId !== this.companyId()) return;
        this.accounts.set(list);
        this.fromAccountUid.set(this.onlyOne(this.cashOptions()));
        this.bankAccountUid.set(this.onlyOne(this.bankOptions()));
      },
      error: (err: unknown) => this.accountsState.set(lookupFailure(err)),
    });
    this.cashbank.listOpenDepositSessions(companyId).subscribe({
      next: (rows) => {
        if (companyId !== this.companyId()) return;
        this.sessions.set(rows);
        this.sessionsState.set('idle');
      },
      error: () => this.sessionsState.set('error'),
    });
  }

  private onlyOne(options: UidOption[]): string {
    return options.length === 1 ? options[0].uid : '';
  }

  toggle(uid: string): void {
    this.chosen.update((set) => {
      const next = new Set(set);
      if (!next.delete(uid)) next.add(uid);
      return next;
    });
    // The shifts decide the amount again.
    this.typedAmount.set(null);
  }

  /** An emptied box goes back to the amount worked out from the shifts. */
  setAmount(value: string | number | null): void {
    this.typedAmount.set(value === null || value === '' ? null : String(value));
  }

  submit(): void {
    if (this.saving()) return;
    const slip = this.slipNumber().trim();
    const amount = this.amount();
    const problem = !this.depositDate()
      ? 'Choose the date.'
      : !slip
        ? 'Enter the slip number.'
        : !this.fromAccountUid()
          ? 'Choose where the cash came from.'
          : !this.bankAccountUid()
            ? 'Choose the bank account.'
            : !(+amount > 0)
              ? 'Enter an amount above zero.'
              : null;
    this.formError.set(problem);
    if (problem) return;

    const note = this.note().trim();
    const request: RecordBankDepositRequest = {
      depositDate: this.depositDate(),
      slipNumber: slip,
      fromAccountUid: this.fromAccountUid(),
      bankAccountUid: this.bankAccountUid(),
      amount,
      ...(note ? { note } : {}),
      sessionUids: this.chosenSessions().map((s) => s.uid),
    };
    this.saving.set(true);
    this.cashbank.recordDeposit(request).subscribe({
      next: (deposit) => {
        this.saving.set(false);
        this.alerts.success('Bank deposit saved', deposit.depositNumber);
        void this.router.navigate(['/admin/cash/deposits/uid', deposit.uid]);
      },
      error: (err: unknown) => {
        this.saving.set(false);
        this.formError.set(serverMessage(err, 'Could not save the deposit. Please try again.'));
      },
    });
  }
}
