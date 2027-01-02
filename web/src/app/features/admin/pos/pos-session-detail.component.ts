import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import {
  CloseCountRequest,
  CloseSessionRequest,
  NAMED_PAYOUTS,
  PosDenominationDto,
  PosPayoutRequest,
  PosSessionDto,
  PosTenderType,
  SessionCountWarningDto,
  ReconcileSessionRequest,
  TipBalanceDto,
  XReadDto,
  ZReadDto,
} from './models/pos.model';
import { PosService } from './pos.service';
import { PosSessionSafeComponent } from './pos-session-safe.component';
import { CASH_DENOMINATIONS } from '../../../shared/cash-denominations';
import { AppDatePipe } from '../../../shared/app-date.pipe';

import { EnumLabelPipe, enumLabel } from '../../../shared/enum-label.pipe';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';

/** Payment types counted beside the cash; blank = not counted. */
const OTHER_TENDERS: readonly { type: PosTenderType; label: string }[] = [
  { type: 'MOBILE_MONEY', label: 'Mobile money' },
  { type: 'CARD', label: 'Card' },
  { type: 'CHEQUE', label: 'Cheque' },
];

/**
 * POS Session detail: header, shift-report panel, payout form, close form, reconcile.
 * Route: /admin/pos/sessions/uid/:uid
 * Gated per action: POS.SESSION.VIEW / OPEN / CLOSE / RECONCILE.
 */
@Component({
  selector: 'app-pos-session-detail',
  imports: [RequiredFieldsDirective, EnumLabelPipe, AppDatePipe, FormsModule, DecimalPipe, PosSessionSafeComponent, RouterLink],
  templateUrl: './pos-session-detail.component.html',
  styleUrl: './pos-session-detail.component.scss',
})
export class PosSessionDetailComponent {
  private readonly posService = inject(PosService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  readonly uid = input.required<string>();

  // ── Entity ─────────────────────────────────────────────────────────────────
  readonly entity = signal<PosSessionDto | null>(null);
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('loading');

  // ── Shift report ───────────────────────────────────────────────────────────
  // X-read is a mid-shift snapshot the server refuses (409) once the session is RECONCILED;
  // Z-read is the final report and exists only then. Loading the wrong one is the whole defect:
  // the page used to always ask for X-read, so a reconciled shift rendered an error and the
  // manager concluded the till had been zeroed. Ask for the one that matches the status.
  readonly xRead = signal<XReadDto | null>(null);
  readonly zRead = signal<ZReadDto | null>(null);
  readonly reportState = signal<'idle' | 'loading' | 'error'>('idle');
  readonly reportKind = computed<'X' | 'Z'>(() => (this.entity()?.status === 'RECONCILED' ? 'Z' : 'X'));

  /**
   * An X-read is a mid-shift snapshot: shown only while the shift is running (X) or once it is
   * reconciled (Z). A CLOSED shift is neither, so the "Live" panel is hidden rather than
   * presenting a stale snapshot as live.
   */
  readonly showShiftReport = computed(() => this.entity()?.status !== 'CLOSED');

  // ── Tips not paid out yet (ADR-0085 A-5) ───────────────────────────────────
  readonly tips = signal<TipBalanceDto[]>([]);
  readonly tipsTotal = computed(() => this.tips().reduce((sum, t) => sum + +t.unpaid, 0));
  readonly tipsFailed = signal(false);

  // ── Payout form ────────────────────────────────────────────────────────────
  readonly showPayoutForm = signal(false);
  readonly payoutAmount = signal('');
  readonly payoutReason = signal('');
  readonly paying = signal(false);
  readonly payoutError = signal<string | null>(null);

  // ── Close form ─────────────────────────────────────────────────────────────
  readonly showCloseForm = signal(false);
  readonly countedCash = signal('');
  readonly closeNotes = signal('');
  readonly otherTenders = OTHER_TENDERS;
  readonly otherCounts = signal<Partial<Record<PosTenderType, string>>>({});
  readonly denominations = CASH_DENOMINATIONS;
  readonly denominationQty = signal<Readonly<Record<number, string | undefined>>>({});
  /** The company asks for a note and coin count (ADR-0084 A-5), so the cash total is worked out from it. */
  readonly mustCountNotes = computed(() => !!this.entity()?.countByDenomination);
  readonly chosenCountNotes = signal(false);
  readonly countingNotes = computed(() => this.mustCountNotes() || this.chosenCountNotes());
  readonly notesTotal = computed(() =>
    CASH_DENOMINATIONS.reduce((sum, value) => sum + value * (+(this.denominationQty()[value] ?? '') || 0), 0),
  );
  readonly closing = signal(false);
  readonly closeError = signal<string | null>(null);
  /** ADR-0092: what looks wrong in the count just typed; pressing close again closes anyway. */
  readonly countWarnings = signal<SessionCountWarningDto[]>([]);
  /** The count those warnings were about. A changed count is checked again. */
  private warnedCount = '';

  // ── Reconcile ──────────────────────────────────────────────────────────────
  readonly reconciling = signal(false);
  readonly reconcileError = signal<string | null>(null);
  readonly reconcileNotes = signal('');
  readonly varianceReason = signal('');
  /** Above the company's limit a reason is required; below it, a difference may still be explained. */
  readonly reasonRequired = computed(() => !!this.entity()?.needsVarianceReason);
  readonly showVarianceReason = computed(
    () => this.reasonRequired() || +(this.entity()?.varianceAmount ?? 0) !== 0,
  );
  readonly showReconcileForm = signal(false);

  // ── Permissions ────────────────────────────────────────────────────────────
  readonly canClose = computed(() => this.session.hasPermission('POS.SESSION.CLOSE'));
  readonly canReconcile = computed(() => this.session.hasPermission('POS.SESSION.RECONCILE'));
  readonly canView = computed(() => this.session.hasPermission('POS.SESSION.VIEW'));

  /** Counted against the system, per payment type. The system side is hidden from a blind counter. */
  readonly countRows = computed(() =>
    (this.entity()?.counts ?? []).map((c) => {
      const system = c.systemAmount ?? null;
      return {
        tenderType: c.tenderType,
        counted: +c.amount,
        system: system === null ? null : +system,
        difference: system === null ? null : +c.amount - +system,
        denominations: c.denominations ?? [],
      };
    }),
  );
  readonly showSystemCounts = computed(() => this.countRows().some((r) => r.system !== null));
  readonly notesCounted = computed(() => this.countRows().flatMap((r) => r.denominations));

  constructor() {
    queueMicrotask(() => this.init());
  }

  private init(): void {
    const uid = this.uid();
    this.state.set('loading');
    this.posService.getSessionByUid(uid).subscribe({
      next: (s) => {
        this.entity.set(s);
        this.state.set('idle');
        this.loadReport(uid);
        if (s.status === 'OPEN') this.loadTips(uid);
        else this.tips.set([]);
      },
      error: (err: unknown) =>
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
    });
  }

  /** Loads the report the session's status allows — Z-read once RECONCILED, X-read before that. */
  loadReport(uid: string): void {
    if (!this.showShiftReport()) return;
    this.reportState.set('loading');
    if (this.reportKind() === 'Z') {
      this.posService.zRead(uid).subscribe({
        next: (z) => { this.zRead.set(z); this.reportState.set('idle'); },
        error: () => this.reportState.set('error'),
      });
      return;
    }
    this.posService.xRead(uid).subscribe({
      next: (x) => { this.xRead.set(x); this.reportState.set('idle'); },
      error: () => this.reportState.set('error'),
    });
  }

  /** A shop without a restaurant has no tips: refused or unknown to the server shows nothing. */
  private loadTips(uid: string): void {
    this.tipsFailed.set(false);
    this.posService.tipBalances(uid).subscribe({
      next: (rows) => this.tips.set(rows.filter((t) => +t.unpaid !== 0)),
      error: (err: unknown) => {
        this.tips.set([]);
        const absent = err instanceof HttpErrorResponse && (err.status === 403 || err.status === 404);
        this.tipsFailed.set(!absent);
      },
    });
  }

  refresh(): void { this.init(); }

  // ── Payout ─────────────────────────────────────────────────────────────────

  togglePayoutForm(): void {
    this.showPayoutForm.update((v) => !v);
    this.payoutError.set(null);
  }

  recordPayout(): void {
    // type="number" stores a JS number in the signal; coerce before .trim() to avoid crash.
    const amount = String(this.payoutAmount() ?? '').trim();
    const reason = this.payoutReason().trim();

    if (!amount || isNaN(+amount) || +amount <= 0) { this.payoutError.set('Enter a valid positive amount.'); return; }
    if (!reason) { this.payoutError.set('Reason is required.'); return; }

    const request: PosPayoutRequest = { payoutType: 'PAID_OUT', amount, reason };
    this.paying.set(true);
    this.payoutError.set(null);

    this.posService.recordPayout(this.uid(), request).subscribe({
      next: () => {
        this.paying.set(false);
        this.payoutAmount.set('');
        this.payoutReason.set('');
        this.showPayoutForm.set(false);
        this.alerts.success('Payout recorded', amount);
        this.loadReport(this.uid());
      },
      error: (err: unknown) => {
        this.payoutError.set(this.messageFrom(err, 'Could not record payout.'));
        this.paying.set(false);
      },
    });
  }

  // ── Close ──────────────────────────────────────────────────────────────────

  toggleCloseForm(): void {
    this.showCloseForm.update((v) => !v);
    this.closeError.set(null);
  }

  setDenominationQty(value: number, quantity: string | number | null): void {
    this.denominationQty.update((q) => ({ ...q, [value]: String(quantity ?? '') }));
  }

  setOtherCount(type: PosTenderType, amount: string | number | null): void {
    this.otherCounts.update((c) => ({ ...c, [type]: String(amount ?? '') }));
  }

  /** The typed note and coin rows, or null when none is typed or one is not a whole number. */
  private countedNotes(): PosDenominationDto[] | null {
    const typed = CASH_DENOMINATIONS
      .map((value) => ({ value, text: (this.denominationQty()[value] ?? '').trim() }))
      .filter((r) => r.text !== '')
      .map((r) => ({ value: r.value, quantity: +r.text }));
    if (typed.length === 0 || typed.some((r) => !Number.isInteger(r.quantity) || r.quantity < 0)) return null;
    // An empty drawer is still a count: keep the zero rows only when there is nothing else.
    const present = typed.filter((r) => r.quantity > 0);
    return present.length > 0 ? present : typed;
  }

  closeSession(): void {
    let counted: string;
    let notes: PosDenominationDto[] | null = null;
    if (this.countingNotes()) {
      notes = this.countedNotes();
      if (!notes) { this.closeError.set('Count the notes and coins: enter whole numbers.'); return; }
      counted = String(this.notesTotal());
    } else {
      // type="number" stores a JS number in the signal; coerce before .trim() to avoid crash.
      counted = String(this.countedCash() ?? '').trim();
      if (!counted || isNaN(+counted) || +counted < 0) { this.closeError.set('Enter a valid counted cash amount.'); return; }
    }

    const counts: CloseCountRequest[] = [
      { tenderType: 'CASH', amount: counted, ...(notes ? { denominations: notes } : {}) },
    ];
    for (const { type, label } of OTHER_TENDERS) {
      const amount = (this.otherCounts()[type] ?? '').trim();
      if (!amount) continue;
      if (!(+amount >= 0)) { this.closeError.set(`Enter a valid ${label.toLowerCase()} amount, or leave it blank.`); return; }
      counts.push({ tenderType: type, amount });
    }

    const request: CloseSessionRequest = {
      countedCashAmount: counted,
      notes: this.closeNotes().trim() || undefined,
      counts,
    };
    this.closing.set(true);
    this.closeError.set(null);

    const key = JSON.stringify([request.countedCashAmount, counts]);
    if (this.countWarnings().length > 0 && this.warnedCount === key) {
      this.sendClose(request);
      return;
    }
    this.countWarnings.set([]);
    this.posService.checkCount(this.uid(), request).subscribe({
      next: (warnings) => {
        if (!warnings?.length) {
          this.sendClose(request);
          return;
        }
        this.warnedCount = key;
        this.countWarnings.set(warnings);
        this.closing.set(false);
      },
      // The check is a help, not a gate: when it fails the close itself says what is wrong.
      error: () => this.sendClose(request),
    });
  }

  private sendClose(request: CloseSessionRequest): void {
    this.posService.closeSession(this.uid(), request).subscribe({
      next: (updated) => {
        this.closing.set(false);
        this.entity.set(updated);
        this.showCloseForm.set(false);
        this.countWarnings.set([]);
        this.alerts.success('Session closed', updated.sessionNumber ?? undefined);
      },
      error: (err: unknown) => {
        this.closeError.set(this.messageFrom(err, 'Could not close session.'));
        this.closing.set(false);
      },
    });
  }

  // ── Reconcile ──────────────────────────────────────────────────────────────

  toggleReconcileForm(): void {
    this.showReconcileForm.update((v) => !v);
    this.reconcileError.set(null);
  }

  reconcile(): void {
    const notes = this.reconcileNotes().trim();
    const reason = this.varianceReason().trim();
    // The server takes the notes as the reason too, so either one will do.
    if (this.reasonRequired() && !reason && !notes) {
      this.reconcileError.set('Give a reason for the cash difference.');
      return;
    }
    const request: ReconcileSessionRequest = {
      notes: notes || undefined,
      ...(reason ? { varianceReason: reason } : {}),
    };
    this.reconciling.set(true);
    this.reconcileError.set(null);

    this.posService.reconcileSession(this.uid(), request).subscribe({
      next: (z) => {
        this.reconciling.set(false);
        this.zRead.set(z);
        this.reportState.set('idle');
        this.showReconcileForm.set(false);
        this.alerts.success('Session reconciled');
        // Refresh entity to get updated status — that flips the panel to the Z-read figures.
        this.posService.getSessionByUid(this.uid()).subscribe({ next: (s) => this.entity.set(s) });
      },
      error: (err: unknown) => {
        this.reconcileError.set(this.messageFrom(err, 'Could not reconcile session.'));
        this.reconciling.set(false);
      },
    });
  }

  // ── Display helpers ────────────────────────────────────────────────────────

  /** Payouts without the safe drops, which have their own line; together they are the cash paid out. */
  otherPayouts(read: XReadDto | ZReadDto): number {
    return +read.totalPayoutsNetAmount - +(read.safeDropTotal ?? 0);
  }

  /** Tips the guests left in this shift, e.g. "Tips (Mobile money)"; they are not sales. */
  tipsTaken(read: XReadDto | ZReadDto): { label: string; amount: number }[] {
    return (read.tips ?? [])
      .filter((t) => +t.amount !== 0)
      .map((t) => ({ label: `Tips (${enumLabel(t.tenderType)})`, amount: +t.amount }));
  }

  /** The payouts with a plain name of their own; they are part of the payouts total. */
  namedPayouts(read: XReadDto | ZReadDto): { label: string; amount: number }[] {
    return (read.payoutSubtotals ?? [])
      .filter((p) => NAMED_PAYOUTS[p.payoutType] && +p.amount !== 0)
      .map((p) => ({ label: NAMED_PAYOUTS[p.payoutType], amount: +p.amount }));
  }

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
