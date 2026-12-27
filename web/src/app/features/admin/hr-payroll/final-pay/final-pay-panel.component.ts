import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AlertService } from '../../../../core/feedback/alert.service';
import { SessionStore } from '../../../../core/auth/session.store';
import { HrPayrollService } from '../hr-payroll.service';
import {
  ConfirmFinalPayRequest,
  FinalPayDto,
  FinalPayKind,
  FinalPayLineDto,
  PayComponentDto,
} from '../models/hr-payroll.model';
import { AppDatePipe } from '../../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../../shared/enum-label.pipe';

/** HR's working copy of one suggested line. */
interface DraftLine {
  line: FinalPayLineDto;
  include: boolean;
  payComponentUid: string;
  amount: string;
}

/**
 * G-39 final pay for a leaver, shown on the employee screen once they have left.
 *
 * The system SUGGESTS notice pay, leave encashment and severance (owner ruling 2026-12-23); HR
 * ticks what is owed, may change the amount, picks the pay component it is paid under (which
 * decides its tax treatment) and confirms. Confirmed lines are paid in the leaver's final payroll,
 * which also deducts any loan balance.
 *
 * Permissions = the endpoint codes: view HR.PAYROLL.VIEW; confirm HR.PAYROLL.RUN, plus
 * HR.PAYCOMPONENT.MANAGE to list the pay components to pick from.
 */
@Component({
  selector: 'app-final-pay-panel',
  imports: [EnumLabelPipe, AppDatePipe, DecimalPipe, FormsModule],
  templateUrl: './final-pay-panel.component.html',
})
export class FinalPayPanelComponent {
  private readonly hrService = inject(HrPayrollService);
  private readonly alerts = inject(AlertService);
  private readonly session = inject(SessionStore);

  readonly employeeUid = input.required<string>();
  readonly companyId = input.required<string>();

  readonly noticeServed = signal(false);
  readonly resigned = signal(false);
  readonly misconduct = signal(false);

  readonly data = signal<FinalPayDto | null>(null);
  readonly state = signal<'loading' | 'idle' | 'error'>('loading');
  readonly loadError = signal('');
  readonly drafts = signal<DraftLine[]>([]);
  readonly components = signal<PayComponentDto[]>([]);
  readonly saving = signal(false);
  readonly saveError = signal('');

  readonly canView = computed(() => this.session.hasPermission('HR.PAYROLL.VIEW'));
  readonly canConfirm = computed(
    () => this.session.hasPermission('HR.PAYROLL.RUN') && this.session.hasPermission('HR.PAYCOMPONENT.MANAGE'),
  );
  /** Earning components with a fixed amount — the only kind the server accepts for final pay. */
  readonly earningComponents = computed(() =>
    this.components().filter((c) => c.kind === 'EARNING' && c.basis === 'FIXED' && c.active),
  );

  constructor() {
    effect(() => {
      const uid = this.employeeUid();
      const companyId = this.companyId();
      untracked(() => {
        if (!this.canView() || !uid) return;
        this.load();
        if (this.canConfirm() && companyId) {
          this.hrService.listPayComponents(companyId).subscribe({
            next: (list) => {
              this.components.set(list);
              const d = this.data();
              if (d) this.show(d); // map confirmed lines back to their components
            },
            error: () => this.components.set([]),
          });
        }
      });
    });
  }

  setFlag(flag: 'noticeServed' | 'resigned' | 'misconduct', value: boolean): void {
    this[flag].set(value);
    this.load();
  }

  load(): void {
    this.state.set('loading');
    this.hrService
      .getFinalPay(this.employeeUid(), {
        noticeServed: this.noticeServed(),
        resigned: this.resigned(),
        misconduct: this.misconduct(),
      })
      .subscribe({
        next: (d) => this.show(d),
        error: (err: unknown) => {
          this.loadError.set(this.messageFrom(err, 'Could not work out the final pay.'));
          this.state.set('error');
        },
      });
  }

  updateDraft(kind: FinalPayKind, patch: Partial<Omit<DraftLine, 'line'>>): void {
    this.drafts.update((rows) => rows.map((r) => (r.line.kind === kind ? { ...r, ...patch } : r)));
  }

  confirm(): void {
    const chosen = this.drafts().filter((r) => r.include);
    for (const r of chosen) {
      if (!r.payComponentUid) {
        this.saveError.set(`Pick the pay component for ${r.line.label.toLowerCase()}.`);
        return;
      }
      if (!(Number(r.amount) > 0)) {
        this.saveError.set(`Enter an amount above zero for ${r.line.label.toLowerCase()}.`);
        return;
      }
    }
    const req: ConfirmFinalPayRequest = {
      noticeServed: this.noticeServed(),
      resigned: this.resigned(),
      misconduct: this.misconduct(),
      lines: chosen.map((r) => ({ kind: r.line.kind, payComponentUid: r.payComponentUid, amount: String(r.amount) })),
    };
    this.saving.set(true);
    this.saveError.set('');
    this.hrService.confirmFinalPay(this.employeeUid(), req).subscribe({
      next: (d) => {
        this.saving.set(false);
        this.show(d);
        this.alerts.success(
          'Final pay confirmed',
          chosen.length ? `${chosen.length} line(s) added to the ${d.finalPeriod} payroll` : 'All final-pay lines withdrawn',
        );
      },
      error: (err: unknown) => {
        this.saving.set(false);
        this.saveError.set(this.messageFrom(err, 'Could not confirm the final pay.'));
      },
    });
  }

  private show(d: FinalPayDto): void {
    this.data.set(d);
    this.state.set('idle');
    this.drafts.set(
      d.lines.map((line) => {
        const confirmedUid =
          this.components().find((c) => c.name === line.confirmedPayComponent)?.uid ?? '';
        return {
          line,
          include: line.confirmedAmount !== null,
          payComponentUid: confirmedUid,
          amount: String(line.confirmedAmount ?? line.amount),
        };
      }),
    );
  }

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
