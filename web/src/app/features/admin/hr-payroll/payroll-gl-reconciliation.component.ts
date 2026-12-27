import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';
import { firstOfMonthLocal, todayLocal } from '../../../shared/date.util';
import { formatMoney } from '../../../shared/money.util';
import { HrPayrollService } from './hr-payroll.service';
import { PayrollGlReconciliationDto } from './models/payroll-gl-reconciliation.model';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden' | 'invalid';

/**
 * Payroll-to-GL reconciliation (G-59). Route: /admin/reports/payroll-gl-reconciliation — gated
 * HR.PAYROLL.VIEW AND GL.VIEW, the same pair as the backend endpoint and the nav entry.
 *
 * For every posted, paid or reversed payroll run with a pay date in the range: what its payroll
 * lines say should be in the GL, account by account, against what its payroll journals carry, with
 * any difference. Below that, each payroll liability account rolled forward over the range.
 * Read-only; the company comes from the session server-side.
 */
@Component({
  selector: 'app-payroll-gl-reconciliation',
  imports: [EnumLabelPipe, AppDatePipe, FormsModule, RouterLink],
  templateUrl: './payroll-gl-reconciliation.component.html',
  styleUrl: './payroll-gl-reconciliation.component.scss',
})
export class PayrollGlReconciliationComponent {
  private readonly hrService = inject(HrPayrollService);
  protected readonly session = inject(SessionStore);

  readonly fromDate = signal(firstOfMonthLocal());
  readonly toDate = signal(todayLocal());

  readonly report = signal<PayrollGlReconciliationDto | null>(null);
  readonly state = signal<LoadState>('idle');
  readonly errorMessage = signal<string | null>(null);

  readonly canView = computed(
    () => this.session.hasPermission('HR.PAYROLL.VIEW') && this.session.hasPermission('GL.VIEW'),
  );
  readonly isEmpty = computed(() => this.state() === 'idle' && this.report() === null);

  readonly fmtMoney = formatMoney;

  run(): void {
    const from = String(this.fromDate() ?? '').trim();
    const to = String(this.toDate() ?? '').trim();
    if (!from || !to) return;

    this.state.set('loading');
    this.report.set(null);
    this.errorMessage.set(null);
    this.hrService.getPayrollGlReconciliation(from, to).subscribe({
      next: (dto) => {
        this.report.set(dto);
        this.state.set('idle');
      },
      error: (err: unknown) => {
        if (err instanceof HttpErrorResponse && err.status === 403) {
          this.state.set('forbidden');
          return;
        }
        if (err instanceof HttpErrorResponse && err.status === 400) {
          const errors = (err.error as { errors?: unknown[] } | null)?.errors;
          const first = errors?.length ? errors[0] : null;
          this.errorMessage.set(typeof first === 'string' ? first : 'Check the dates and try again.');
          this.state.set('invalid');
          return;
        }
        this.state.set('error');
      },
    });
  }

  /** A difference of less than half a cent is rounding, not a break. */
  isOff(v: number | string): boolean {
    return Math.abs(+v) >= 0.005;
  }
}
