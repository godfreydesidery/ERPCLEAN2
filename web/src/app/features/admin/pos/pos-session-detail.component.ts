import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import {
  CloseSessionRequest,
  PosPayoutRequest,
  PosPayoutType,
  PosSessionDto,
  PosSessionStatus,
  ReconcileSessionRequest,
  XReadDto,
  ZReadDto,
} from './models/pos.model';
import { PosService } from './pos.service';
import { AppDatePipe } from '../../../shared/app-date.pipe';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
/**
 * POS Session detail: header, shift-report panel, payout form, close form, reconcile.
 * Route: /admin/pos/sessions/uid/:uid
 * Gated per action: POS.SESSION.VIEW / OPEN / CLOSE / RECONCILE.
 */
@Component({
  selector: 'app-pos-session-detail',
  imports: [EnumLabelPipe, AppDatePipe, FormsModule, DecimalPipe, RouterLink],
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

  // ── Payout form ────────────────────────────────────────────────────────────
  readonly showPayoutForm = signal(false);
  readonly payoutType = signal<PosPayoutType>('PAID_OUT');
  readonly payoutAmount = signal('');
  readonly payoutReason = signal('');
  readonly paying = signal(false);
  readonly payoutError = signal<string | null>(null);

  // ── Close form ─────────────────────────────────────────────────────────────
  readonly showCloseForm = signal(false);
  readonly countedCash = signal('');
  readonly closeNotes = signal('');
  readonly closing = signal(false);
  readonly closeError = signal<string | null>(null);

  // ── Reconcile ──────────────────────────────────────────────────────────────
  readonly reconciling = signal(false);
  readonly reconcileError = signal<string | null>(null);
  readonly reconcileNotes = signal('');
  readonly showReconcileForm = signal(false);

  // ── Permissions ────────────────────────────────────────────────────────────
  readonly canClose = computed(() => this.session.hasPermission('POS.SESSION.CLOSE'));
  readonly canReconcile = computed(() => this.session.hasPermission('POS.SESSION.RECONCILE'));
  readonly canView = computed(() => this.session.hasPermission('POS.SESSION.VIEW'));

  readonly payoutTypes: PosPayoutType[] = ['PAID_OUT', 'REFUND'];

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

    const request: PosPayoutRequest = { payoutType: this.payoutType(), amount, reason };
    this.paying.set(true);
    this.payoutError.set(null);

    this.posService.recordPayout(this.uid(), request).subscribe({
      next: () => {
        this.paying.set(false);
        this.payoutAmount.set('');
        this.payoutReason.set('');
        this.showPayoutForm.set(false);
        this.alerts.success('Payout recorded', `${request.payoutType} — ${amount}`);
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

  closeSession(): void {
    // type="number" stores a JS number in the signal; coerce before .trim() to avoid crash.
    const counted = String(this.countedCash() ?? '').trim();
    if (!counted || isNaN(+counted) || +counted < 0) { this.closeError.set('Enter a valid counted cash amount.'); return; }

    const request: CloseSessionRequest = { countedCashAmount: counted, notes: this.closeNotes().trim() || undefined };
    this.closing.set(true);
    this.closeError.set(null);

    this.posService.closeSession(this.uid(), request).subscribe({
      next: (updated) => {
        this.closing.set(false);
        this.entity.set(updated);
        this.showCloseForm.set(false);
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
    const request: ReconcileSessionRequest = { notes: this.reconcileNotes().trim() || undefined };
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

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
