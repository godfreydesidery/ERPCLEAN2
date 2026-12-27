import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import {
  ApprovalRequestDto,
  ApprovalRequestStepDto,
  DecideRequest,
} from './models/approvals.model';
import { ApprovalsService } from './approvals.service';
import { documentTypeLabel, documentTypeRoute } from './document-type.util';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { AppDatePipe } from '../../../shared/app-date.pipe';
type LoadState = 'loading' | 'idle' | 'error';

/**
 * Approval request detail + lifecycle actions.
 * Route: /admin/approvals/requests/uid/:uid
 *
 * Lifecycle actions (state-gated):
 *   APPROVE  — APPROVALS.DECIDE + request PENDING
 *   REJECT   — APPROVALS.DECIDE + request PENDING
 *   RECALL   — APPROVALS.REQUEST.VIEW + request PENDING (submitter or APPROVALS.ADMIN)
 *   CANCEL   — APPROVALS.ADMIN + request non-terminal
 */
@Component({
  selector: 'app-approval-request-detail',
  imports: [AppDatePipe, EnumLabelPipe, FormsModule, RouterLink, DecimalPipe],
  templateUrl: './approval-request-detail.component.html',
  styleUrl: './approval-request-detail.component.scss',
})
export class ApprovalRequestDetailComponent {
  private readonly approvalsService = inject(ApprovalsService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  /** Route input bound via withComponentInputBinding. */
  readonly uid = input.required<string>();

  // ── Entity header ─────────────────────────────────────────────────────────
  readonly request = signal<ApprovalRequestDto | null>(null);
  readonly requestState = signal<LoadState>('loading');

  // ── Approve action ────────────────────────────────────────────────────────
  readonly approveComment = signal('');
  readonly approving = signal(false);
  readonly approveError = signal<string | null>(null);
  readonly showApproveForm = signal(false);

  // ── Reject action ─────────────────────────────────────────────────────────
  readonly rejectComment = signal('');
  readonly rejecting = signal(false);
  readonly rejectError = signal<string | null>(null);
  readonly showRejectForm = signal(false);

  // ── Recall action ─────────────────────────────────────────────────────────
  readonly recalling = signal(false);
  readonly recallError = signal<string | null>(null);

  // ── Cancel action ─────────────────────────────────────────────────────────
  readonly cancelling = signal(false);
  readonly cancelError = signal<string | null>(null);

  // ── Permissions ───────────────────────────────────────────────────────────
  readonly canDecide = computed(() => this.session.hasPermission('APPROVALS.DECIDE'));
  readonly canRecall = computed(() => this.session.hasPermission('APPROVALS.REQUEST.VIEW'));
  readonly canAdmin = computed(() => this.session.hasPermission('APPROVALS.ADMIN'));

  // ── Derived state preconditions ───────────────────────────────────────────
  readonly isPending = computed(() => this.request()?.status === 'PENDING');
  readonly isTerminal = computed(() => {
    const s = this.request()?.status;
    return s === 'APPROVED' || s === 'REJECTED' || s === 'RECALLED' || s === 'CANCELLED';
  });

  readonly canApproveAction = computed(() => this.canDecide() && this.isPending());
  readonly canRejectAction = computed(() => this.canDecide() && this.isPending());
  readonly canRecallAction = computed(() => this.canRecall() && this.isPending());
  readonly canCancelAction = computed(() => this.canAdmin() && !this.isTerminal());

  // ── Document type + link (friendly label; route to the real business document,
  // not the generated-PDF documents log) ────────────────────────────────────────
  readonly docTypeLabel = computed(() => {
    const r = this.request();
    return r ? documentTypeLabel(r.documentType) : '';
  });

  readonly docLink = computed(() => {
    const r = this.request();
    return r ? documentTypeRoute(r.documentType, r.documentUid) : null;
  });

  /**
   * Friendly name for the decision that resolved a step. Each decision now carries its own
   * `decidedByName` from the backend — look up the decision matching the step's resolvedBy
   * rather than guessing against the request-level submitter/resolver. Returns null (never a
   * raw numeric id) if not resolvable.
   */
  stepResolvedByName(step: ApprovalRequestStepDto): string | null {
    if (!step.resolvedBy) return null;
    return step.decisions.find((d) => d.decidedBy === step.resolvedBy)?.decidedByName ?? null;
  }

  constructor() {
    queueMicrotask(() => this.init());
  }

  private init(): void {
    this.loadRequest();
  }

  private loadRequest(): void {
    this.requestState.set('loading');
    this.approvalsService.getRequestByUid(this.uid()).subscribe({
      next: (r) => {
        this.request.set(r);
        this.requestState.set('idle');
      },
      error: () => this.requestState.set('error'),
    });
  }

  private refetch(): void {
    this.approvalsService.getRequestByUid(this.uid()).subscribe({
      next: (r) => this.request.set(r),
      error: () => undefined,
    });
  }

  // ── Approve ───────────────────────────────────────────────────────────────

  toggleApproveForm(): void {
    this.showApproveForm.update((v) => !v);
    this.approveError.set(null);
    this.showRejectForm.set(false);
  }

  approve(): void {
    if (this.approving()) return;
    this.approving.set(true);
    this.approveError.set(null);
    const body: DecideRequest = { action: 'APPROVE', comment: this.approveComment().trim() || null };
    this.approvalsService.approveRequest(this.uid(), body).subscribe({
      next: (updated) => {
        this.request.set(updated);
        this.approving.set(false);
        this.showApproveForm.set(false);
        this.approveComment.set('');
        this.alerts.success('Request approved', updated.requestNumber);
      },
      error: (err) => {
        this.approveError.set(this.messageFrom(err, 'Could not approve the request.'));
        this.approving.set(false);
      },
    });
  }

  // ── Reject ────────────────────────────────────────────────────────────────

  toggleRejectForm(): void {
    this.showRejectForm.update((v) => !v);
    this.rejectError.set(null);
    this.showApproveForm.set(false);
  }

  reject(): void {
    if (this.rejecting()) return;
    this.rejecting.set(true);
    this.rejectError.set(null);
    const body: DecideRequest = { action: 'REJECT', comment: this.rejectComment().trim() || null };
    this.approvalsService.rejectRequest(this.uid(), body).subscribe({
      next: (updated) => {
        this.request.set(updated);
        this.rejecting.set(false);
        this.showRejectForm.set(false);
        this.rejectComment.set('');
        this.alerts.success('Request rejected', updated.requestNumber);
      },
      error: (err) => {
        this.rejectError.set(this.messageFrom(err, 'Could not reject the request.'));
        this.rejecting.set(false);
      },
    });
  }

  // ── Recall ────────────────────────────────────────────────────────────────

  recall(): void {
    if (this.recalling()) return;
    this.recalling.set(true);
    this.recallError.set(null);
    this.approvalsService.recallRequest(this.uid()).subscribe({
      next: (updated) => {
        this.request.set(updated);
        this.recalling.set(false);
        this.alerts.success('Request recalled', updated.requestNumber);
      },
      error: (err) => {
        this.recallError.set(this.messageFrom(err, 'Could not recall the request.'));
        this.recalling.set(false);
      },
    });
  }

  // ── Cancel ────────────────────────────────────────────────────────────────

  cancel(): void {
    if (this.cancelling()) return;
    this.cancelling.set(true);
    this.cancelError.set(null);
    this.approvalsService.cancelRequest(this.uid()).subscribe({
      next: (updated) => {
        this.request.set(updated);
        this.cancelling.set(false);
        this.alerts.success('Request cancelled', updated.requestNumber);
      },
      error: (err) => {
        this.cancelError.set(this.messageFrom(err, 'Could not cancel the request.'));
        this.cancelling.set(false);
      },
    });
  }

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
