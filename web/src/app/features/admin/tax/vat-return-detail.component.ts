import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { SessionStore } from '../../../core/auth/session.store';
import {
  AddVatAdjustmentRequest,
  FileVatReturnRequest,
  RecordTaxPaymentRequest,
  VatAdjustmentDto,
  VatAdjustmentReason,
  VatAdjustmentSign,
  VatGlTieOutDto,
  VatPriorPeriodDto,
  VatReturnDto,
  VatScheduleKind,
  VatTieOutItemKind,
} from './models/tax.model';
import { TaxService } from './tax.service';
import { CashbankService } from '../cashbank/cashbank.service';
import { CashAccountOptionDto } from '../cashbank/models/cashbank.model';
import { formatMoney } from '../../../shared/money.util';
import { ExportFormat } from '../reporting/models/reporting.model';
import { downloadBlob } from '../reporting/reporting.utils';
import { exportErrorMessage } from '../reporting/ledger-export.util';
import { todayLocal } from '../../../shared/date.util';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { WithoutIdsPipe } from '../gl/without-ids.pipe';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';
/**
 * VAT Return detail / face screen (FR-VAT-02/08 / US-VAT-02/03/04).
 *
 * Shows:
 *  - Output VAT by band (STANDARD / ZERO_RATED / EXEMPT)
 *  - Input VAT, adjustments total, opening credit, net VAT
 *  - Clearly labels net > 0 as "Payable to TRA", net < 0 as "Credit carried forward"
 *
 * DRAFT actions:
 *  - Recompute (VAT.RETURN.PREPARE)
 *  - File (VAT.RETURN.FILE) — inline confirm form with filingReference + filingDate
 *
 * Adjustments editor (VAT.ADJUST — DRAFT only):
 *  - Lists adjustment lines
 *  - Add line (reason, sign, amount, narrative)
 *  - Remove line
 *
 * FILED: shows filingRef/date + posted journal link, all read-only.
 *
 * G-20 (read-only, VAT.VIEW like the screen):
 *  - Prior-period documents: documents dated in an already-filed month that this return carries at
 *    their original dates (they are inside the output / input totals)
 *  - Ledger tie-out: output / input VAT vs the VAT control accounts' movement for the period, the
 *    difference and the items that explain it
 */
@Component({
  selector: 'app-vat-return-detail',
  imports: [RequiredFieldsDirective, WithoutIdsPipe, AppDatePipe, EnumLabelPipe, FormsModule, RouterLink],
  templateUrl: './vat-return-detail.component.html',
  styleUrl: './vat-return-detail.component.scss',
})
export class VatReturnDetailComponent implements OnInit {
  /** Bound from route path param /tax/vat-returns/uid/:uid */
  readonly uid = input.required<string>();

  private readonly taxService = inject(TaxService);

  private readonly confirmDialog = inject(ConfirmService);
  private readonly cashbankService = inject(CashbankService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  // ── Return ────────────────────────────────────────────────────────────────
  readonly vatReturn = signal<VatReturnDto | null>(null);
  readonly state = signal<'loading' | 'idle' | 'error'>('loading');

  // ── Adjustments ───────────────────────────────────────────────────────────
  readonly adjustments = signal<VatAdjustmentDto[]>([]);
  readonly adjState = signal<'loading' | 'idle' | 'error'>('idle');
  readonly showAddAdj = signal(false);
  readonly addingAdj = signal(false);
  readonly adjError = signal<string | null>(null);

  // Add adjustment form fields
  readonly adjReason = signal<VatAdjustmentReason>('OTHER');
  readonly adjSign = signal<VatAdjustmentSign>('INCREASE');
  readonly adjAmount = signal('');
  readonly adjNarrative = signal('');

  // Remove loading set
  readonly removingUid = signal<string | null>(null);

  // ── G-20: prior-period documents + ledger tie-out ─────────────────────────
  readonly priorPeriod = signal<VatPriorPeriodDto | null>(null);
  readonly tieOut = signal<VatGlTieOutDto | null>(null);
  readonly insightsError = signal(false);
  readonly priorOutput = computed(() => +(this.priorPeriod()?.outputVat ?? 0));
  readonly priorInput = computed(() => +(this.priorPeriod()?.inputVat ?? 0));

  // ── Recompute ─────────────────────────────────────────────────────────────
  readonly recomputing = signal(false);

  // ── File action ───────────────────────────────────────────────────────────
  readonly showFileForm = signal(false);
  readonly filing = signal(false);
  readonly fileError = signal<string | null>(null);
  readonly fileRef = signal('');
  readonly fileDate = signal(todayLocal());

  // ── Permissions ───────────────────────────────────────────────────────────
  readonly canPrepare = computed(() => this.session.hasPermission('VAT.RETURN.PREPARE'));
  readonly canFile = computed(() => this.session.hasPermission('VAT.RETURN.FILE'));
  readonly canAdjust = computed(() => this.session.hasPermission('VAT.ADJUST'));
  /** The export endpoint requires VAT.VIEW (the route gate) AND REPORT.EXPORT server-side. */
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly exporting = signal(false);

  /** Download the return face (bands + summary boxes) under the company letterhead. */
  exportReturn(format: ExportFormat): void {
    const ret = this.vatReturn();
    if (!ret || this.exporting()) return;
    this.exporting.set(true);
    this.taxService.exportReturn(this.uid(), format).subscribe({
      next: (blob) => {
        downloadBlob(blob, `vat-return_${ret.returnNumber}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: (err) => {
        this.alerts.error('Export failed', exportErrorMessage(err));
        this.exporting.set(false);
      },
    });
  }

  /** RPT-14 / PAR-06: download the sales or purchases schedule (same gates as the return export). */
  exportSchedule(kind: VatScheduleKind, format: ExportFormat): void {
    const ret = this.vatReturn();
    if (!ret || this.exporting()) return;
    this.exporting.set(true);
    this.taxService.exportSchedule(this.uid(), kind, format).subscribe({
      next: (blob) => {
        downloadBlob(blob, `vat-${kind}-schedule_${ret.returnNumber}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: (err) => {
        this.alerts.error('Export failed', exportErrorMessage(err));
        this.exporting.set(false);
      },
    });
  }

  readonly isDraft = computed(() => this.vatReturn()?.status === 'DRAFT');

  // ── Record payment (ACC-07) ───────────────────────────────────────────────
  /** Cumulative amount already paid to TRA. */
  readonly paidAmount = computed(() => +(this.vatReturn()?.paidAmount ?? 0));
  /** Net payable still owed on a FILED return (never negative). */
  readonly outstanding = computed(() => {
    const ret = this.vatReturn();
    if (!ret || ret.status !== 'FILED') return 0;
    return Math.max(0, +(ret.netVat ?? 0) - this.paidAmount());
  });
  /** Paying uses the filing gate, VAT.RETURN.FILE — the act that created the liability. */
  readonly canRecordPayment = computed(() => this.canFile() && this.outstanding() > 0.001);
  readonly showPayForm = signal(false);
  readonly paying = signal(false);
  readonly payError = signal<string | null>(null);
  readonly cashAccounts = signal<CashAccountOptionDto[]>([]);
  readonly payAccountUid = signal('');
  readonly payDate = signal(todayLocal());
  readonly payAmount = signal<string | number>('');
  readonly payRef = signal('');

  openPayForm(): void {
    const ret = this.vatReturn();
    if (!ret) return;
    this.showPayForm.set(true);
    this.payError.set(null);
    this.payAmount.set(this.outstanding());
    this.payRef.set('');
    this.payDate.set(todayLocal());
    if (this.cashAccounts().length === 0) {
      this.cashbankService.listAccountOptions(String(ret.companyId)).subscribe({
        next: (list) => {
          this.cashAccounts.set(list ?? []);
          const preferred = list.find((a) => a.accountType === 'BANK' && a.isDefault)
            ?? list.find((a) => a.isDefault);
          if (preferred && !this.payAccountUid()) this.payAccountUid.set(preferred.uid);
        },
        error: () => this.payError.set('Could not load the cash and bank accounts.'),
      });
    }
  }

  cancelPayForm(): void {
    this.showPayForm.set(false);
    this.payError.set(null);
  }

  submitPayment(): void {
    const account = this.payAccountUid();
    const date = String(this.payDate() ?? '').trim();
    const amt = String(this.payAmount() ?? '').trim();
    if (!account) { this.payError.set('Choose the account the payment was made from.'); return; }
    if (!date) { this.payError.set('Payment date is required.'); return; }
    if (amt && !(+amt > 0)) { this.payError.set('Enter a positive amount, or leave it blank to pay in full.'); return; }

    const request: RecordTaxPaymentRequest = {
      cashBankAccountUid: account,
      paymentDate: date,
      amount: amt || undefined,
      reference: String(this.payRef() ?? '').trim() || undefined,
    };
    this.paying.set(true);
    this.payError.set(null);
    this.taxService.recordReturnPayment(this.uid(), request).subscribe({
      next: (ret) => {
        this.vatReturn.set(ret);
        this.paying.set(false);
        this.showPayForm.set(false);
        this.alerts.success('VAT payment recorded', ret.returnNumber);
      },
      error: (err) => {
        this.payError.set(this.messageFrom(err, 'Could not record the payment.'));
        this.paying.set(false);
      },
    });
  }

  readonly adjReasons: Array<{ value: VatAdjustmentReason; label: string }> = [
    { value: 'BAD_DEBT_RELIEF',        label: 'Bad Debt Relief' },
    { value: 'PRIOR_PERIOD_CORRECTION', label: 'Prior Period Correction' },
    { value: 'CREDIT_NOTE_VAT',        label: 'Credit Note VAT' },
    { value: 'DEBIT_NOTE_VAT',         label: 'Debit Note VAT' },
    { value: 'OTHER',                  label: 'Other' },
  ];

  ngOnInit(): void {
    this.loadReturn();
  }

  loadReturn(): void {
    this.state.set('loading');
    this.taxService.getReturn(this.uid()).subscribe({
      next: (ret) => {
        this.vatReturn.set(ret);
        this.state.set('idle');
        this.loadAdjustments();
        this.loadInsights();
      },
      error: () => this.state.set('error'),
    });
  }

  /** G-20: the prior-period documents and the ledger tie-out — both follow the return's figures. */
  loadInsights(): void {
    this.insightsError.set(false);
    this.taxService.getPriorPeriodDocuments(this.uid()).subscribe({
      next: (p) => this.priorPeriod.set(p),
      error: () => this.insightsError.set(true),
    });
    this.taxService.getGlTieOut(this.uid()).subscribe({
      next: (t) => this.tieOut.set(t),
      error: () => this.insightsError.set(true),
    });
  }

  private loadAdjustments(): void {
    this.adjState.set('loading');
    this.taxService.listAdjustments(this.uid()).subscribe({
      next: (list) => {
        this.adjustments.set(list);
        this.adjState.set('idle');
      },
      error: () => this.adjState.set('error'),
    });
  }

  // ── Recompute ─────────────────────────────────────────────────────────────

  recompute(): void {
    if (!this.isDraft() || !this.canPrepare()) return;
    this.recomputing.set(true);
    this.taxService.recomputeReturn(this.uid()).subscribe({
      next: (ret) => {
        this.vatReturn.set(ret);
        this.recomputing.set(false);
        this.loadInsights();
        this.alerts.success('Recomputed', ret.returnNumber);
      },
      error: (err) => {
        this.recomputing.set(false);
        this.alerts.error('Recompute failed', this.messageFrom(err, 'Could not recompute.'));
      },
    });
  }

  // ── File ─────────────────────────────────────────────────────────────────

  openFileForm(): void {
    this.showFileForm.set(true);
    this.fileError.set(null);
    this.fileRef.set('');
    this.fileDate.set(todayLocal());
  }

  cancelFile(): void {
    this.showFileForm.set(false);
    this.fileError.set(null);
  }

  submitFile(): void {
    const ref = String(this.fileRef() ?? '').trim();
    const date = String(this.fileDate() ?? '').trim();
    if (!ref) { this.fileError.set('Filing reference is required.'); return; }
    if (!date) { this.fileError.set('Filing date is required.'); return; }

    const request: FileVatReturnRequest = { filingReference: ref, filingDate: date };
    this.filing.set(true);
    this.fileError.set(null);

    this.taxService.fileReturn(this.uid(), request).subscribe({
      next: (ret) => {
        this.vatReturn.set(ret);
        this.filing.set(false);
        this.showFileForm.set(false);
        this.loadInsights();
        this.alerts.success('VAT Return filed', ret.returnNumber);
      },
      error: (err) => {
        this.fileError.set(this.messageFrom(err, 'Could not file return.'));
        this.filing.set(false);
      },
    });
  }

  // ── Adjustments ───────────────────────────────────────────────────────────

  openAddAdj(): void {
    this.showAddAdj.set(true);
    this.adjError.set(null);
    this.adjReason.set('OTHER');
    this.adjSign.set('INCREASE');
    this.adjAmount.set('');
    this.adjNarrative.set('');
  }

  cancelAddAdj(): void {
    this.showAddAdj.set(false);
    this.adjError.set(null);
  }

  submitAddAdj(): void {
    const amtStr = String(this.adjAmount() ?? '').trim();
    if (!amtStr || +amtStr <= 0) { this.adjError.set('Enter a positive amount.'); return; }

    const request: AddVatAdjustmentRequest = {
      reason: this.adjReason(),
      sign: this.adjSign(),
      amount: amtStr,
      narrative: String(this.adjNarrative() ?? '').trim() || undefined,
    };

    this.addingAdj.set(true);
    this.adjError.set(null);

    this.taxService.addAdjustment(this.uid(), request).subscribe({
      next: (adj) => {
        this.adjustments.update((list) => [...list, adj]);
        this.addingAdj.set(false);
        this.showAddAdj.set(false);
        this.alerts.success('Adjustment added', this.adjReasonLabel(adj.reason));
        // Reload the return to get updated totals
        this.taxService.getReturn(this.uid()).subscribe({
          next: (ret) => this.vatReturn.set(ret),
          error: () => undefined,
        });
      },
      error: (err) => {
        this.adjError.set(this.messageFrom(err, 'Could not add adjustment.'));
        this.addingAdj.set(false);
      },
    });
  }

  async removeAdj(uid: string): Promise<void> {
    if (!this.isDraft() || !this.canAdjust()) return;
    if (this.removingUid() !== null) return;
    const ok = await this.confirmDialog.confirm({
      title: 'Remove this adjustment?',
      message: 'It is taken off the VAT return and the return totals are recalculated.',
      confirmLabel: 'Remove',
      tone: 'danger',
    });
    if (!ok) return;
    this.removingUid.set(uid);

    this.taxService.removeAdjustment(this.uid(), uid).subscribe({
      next: () => {
        this.adjustments.update((list) => list.filter((a) => a.uid !== uid));
        this.removingUid.set(null);
        this.alerts.success('Adjustment removed', '');
        this.taxService.getReturn(this.uid()).subscribe({
          next: (ret) => this.vatReturn.set(ret),
          error: () => undefined,
        });
      },
      error: (err) => {
        this.removingUid.set(null);
        this.alerts.error('Remove failed', this.messageFrom(err, 'Could not remove adjustment.'));
      },
    });
  }

  // ── Display helpers ────────────────────────────────────────────────────────

  /** Coerce + format money with thousand separators (shared util). */
  readonly fmtMoney = formatMoney;

  /** Same as fmtMoney but renders an em-dash for null/undefined (e.g. purchasesTurnover — out of scope). */
  fmtOrDash(v: number | string | null | undefined): string {
    return v === null || v === undefined ? '—' : formatMoney(v);
  }

  /** Plain-language name of a prior-period document type. */
  docTypeLabel(type: string): string {
    switch (type) {
      case 'INVOICE': return 'Invoice';
      case 'CREDIT_NOTE': return 'Credit note';
      case 'BILL': return 'Supplier bill';
      case 'DEBIT_NOTE': return 'Debit note';
      case 'CASH_EXPENSE': return 'Cash expense';
      default: return type;
    }
  }

  /** Plain-language name of a tie-out item. */
  tieOutKindLabel(kind: VatTieOutItemKind): string {
    switch (kind) {
      case 'PRIOR_PERIOD_ON_RETURN': return 'Earlier-month document on this return';
      case 'ENTERED_AFTER_FILING': return 'Entered after filing (carried on a later return)';
      case 'OTHER_GL_ENTRY': return 'Journal with no VAT document';
      default: return kind;
    }
  }

  /** True when an amount is (numerically) non-zero — for the "ties out" check. */
  nonZero(v: number | string | null | undefined): boolean {
    return Math.abs(+(v ?? 0)) > 0.001;
  }

  adjReasonLabel(reason: VatAdjustmentReason): string {
    return this.adjReasons.find((r) => r.value === reason)?.label ?? reason;
  }

  netVatLabel(): string {
    const ret = this.vatReturn();
    if (!ret) return '';
    const net = +(ret.netVat ?? 0);
    if (net > 0.001) return 'Payable to TRA';
    if (net < -0.001) return 'Credit carried forward';
    return 'Nil';
  }

  netVatClass(): string {
    const ret = this.vatReturn();
    if (!ret) return '';
    const net = +(ret.netVat ?? 0);
    if (net > 0.001) return 'text-danger fw-bold';
    if (net < -0.001) return 'text-success fw-bold';
    return '';
  }

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
