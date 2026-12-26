import { Component, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { fmtMoneyOrDash } from '../reporting/report-filter-options.service';
import { CashbankService } from './cashbank.service';
import { BankDepositDto } from './models/cashbank.model';

/** One bank deposit and the shifts it came from (ADR-0084 A-10). */
@Component({
  selector: 'app-bank-deposit-detail',
  imports: [AppDatePipe, RouterLink],
  templateUrl: './bank-deposit-detail.component.html',
})
export class BankDepositDetailComponent {
  private readonly cashbank = inject(CashbankService);

  readonly uid = input.required<string>();
  readonly deposit = signal<BankDepositDto | null>(null);
  readonly failed = signal(false);
  readonly fmtMoney = fmtMoneyOrDash;

  constructor() {
    effect((onCleanup) => {
      const sub = this.cashbank.getDeposit(this.uid()).subscribe({
        next: (d) => this.deposit.set(d),
        error: () => this.failed.set(true),
      });
      onCleanup(() => sub.unsubscribe());
    });
  }
}
