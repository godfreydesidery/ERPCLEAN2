import { DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { newIdempotencyKey } from '../../../shared/idempotency-key';
import {
  ManagerApproval,
  ManagerApprovalDialogComponent,
} from '../../../shared/manager-approval/manager-approval-dialog.component';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { serverMessage } from '../../../shared/server-message';
import { PosSafeMoveRequest, PosSessionDto, PosTopUpDto } from './models/pos.model';
import { PosService } from './pos.service';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';

type SafeMove = 'drop' | 'topUp';

/**
 * Cash between the drawer and the till's safe (ADR-0084 A-2, A-3): safe drop, add float, and the
 * list of float added this shift.
 *
 * Each entry has one Idempotency-Key, kept until the server accepts it, so pressing the button again
 * after a lost connection never moves the cash twice. Adding float takes a supervisor: the person
 * signed in when they hold POS.SESSION.RECONCILE, otherwise one who signs in on the spot.
 */
@Component({
  selector: 'app-pos-session-safe',
  imports: [RequiredFieldsDirective, AppDatePipe, DecimalPipe, FormsModule, ManagerApprovalDialogComponent, ModalComponent],
  templateUrl: './pos-session-safe.component.html',
})
export class PosSessionSafeComponent {
  private readonly posService = inject(PosService);
  private readonly alerts = inject(AlertService);
  private readonly session = inject(SessionStore);

  readonly posSession = input.required<PosSessionDto>();
  /** Cash moved: the shift's figures are out of date. */
  readonly moved = output<void>();

  readonly topUps = signal<PosTopUpDto[]>([]);
  readonly topUpsFailed = signal(false);
  readonly topUpTotal = computed(() => this.topUps().reduce((sum, t) => sum + +t.amount, 0));

  readonly move = signal<SafeMove | null>(null);
  readonly amount = signal('');
  readonly note = signal('');
  readonly saving = signal(false);
  readonly formError = signal<string | null>(null);
  readonly approving = signal(false);
  private approval: ManagerApproval | null = null;
  private entryKey: string | null = null;

  readonly hasSafe = computed(() => !!this.posSession().safeAccountName);
  readonly canMove = computed(
    () =>
      this.hasSafe() &&
      this.posSession().status === 'OPEN' &&
      this.session.hasPermission('POS.SESSION.OPEN'),
  );
  readonly visible = computed(() => this.hasSafe() || this.topUps().length > 0);

  private readonly sessionUid = computed(() => this.posSession().uid);

  constructor() {
    effect(() => {
      const uid = this.sessionUid();
      untracked(() => this.loadTopUps(uid));
    });
  }

  private loadTopUps(uid: string): void {
    this.topUpsFailed.set(false);
    this.posService.listTopUps(uid).subscribe({
      next: (rows) => this.topUps.set(rows ?? []),
      error: () => this.topUpsFailed.set(true),
    });
  }

  open(move: SafeMove): void {
    this.move.set(move);
    this.amount.set('');
    this.note.set('');
    this.formError.set(null);
    this.approval = null;
    this.entryKey = newIdempotencyKey('safe');
  }

  close(): void {
    this.move.set(null);
    this.approving.set(false);
    this.approval = null;
    this.entryKey = null;
  }

  submit(): void {
    if (this.saving()) return;
    const amount = String(this.amount() ?? '').trim();
    if (!amount || !(+amount > 0)) {
      this.formError.set('Enter an amount above zero.');
      return;
    }
    this.formError.set(null);
    if (this.move() === 'topUp' && !this.approval && !this.session.hasPermission('POS.SESSION.RECONCILE')) {
      this.approving.set(true);
      return;
    }
    this.send(amount);
  }

  onApproved(approval: ManagerApproval): void {
    this.approval = approval;
    this.approving.set(false);
    this.submit();
  }

  private send(amount: string): void {
    const move = this.move();
    const key = this.entryKey;
    if (!move || !key) return;
    const uid = this.sessionUid();
    const note = this.note().trim();
    const request: PosSafeMoveRequest = {
      amount,
      ...(note ? { note } : {}),
      ...(this.approval ? { authorisedByUid: this.approval.authoriserUid } : {}),
    };
    this.saving.set(true);
    const call =
      move === 'drop'
        ? this.posService.safeDrop(uid, request, key)
        : this.posService.topUp(uid, request, key);
    call.subscribe({
      next: (saved) => {
        this.saving.set(false);
        this.close();
        // A repeat answers with the first entry, so show what the server recorded.
        const recorded = (+(saved?.amount ?? amount)).toLocaleString('en-US', {
          minimumFractionDigits: 2,
          maximumFractionDigits: 2,
        });
        this.alerts.success(move === 'drop' ? 'Cash moved to the safe' : 'Float added', recorded);
        if (move === 'topUp') this.loadTopUps(uid);
        this.moved.emit();
      },
      error: (err: unknown) => {
        this.saving.set(false);
        // Refused: the approval may be the reason, so the next try asks for one again.
        if (err instanceof HttpErrorResponse && err.status >= 400 && err.status < 500) this.approval = null;
        this.formError.set(
          serverMessage(err, 'We could not confirm that this was saved. Press the button again; it will not be recorded twice.'),
        );
      },
    });
  }
}
