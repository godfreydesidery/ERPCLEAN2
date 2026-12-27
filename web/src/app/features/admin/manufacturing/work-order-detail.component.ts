import { AppDatePipe } from '../../../shared/app-date.pipe';
import { todayLocal } from '../../../shared/date.util';
import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { SessionStore } from '../../../core/auth/session.store';
import { BranchService } from '../branch/branch.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import {
  AddOperationRequest,
  ApplyCostRequest,
  CloseWorkOrderRequest,
  CompleteWorkOrderRequest,
  IssueComponentLineRequest,
  IssueComponentsRequest,
  ReleaseWorkOrderRequest,
  UpdateWorkOrderRequest,
  WorkOrderComponentDto,
  WorkOrderDto,
  WorkOrderOperationDto,
  WorkOrderStatus,
} from './models/manufacturing.model';
import { ManufacturingService } from './manufacturing.service';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { ReferencePickerComponent } from '../reference-picker/reference-picker.component';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';
type LoadState = 'loading' | 'idle' | 'error';

/**
 * Work Order detail + edit + lifecycle actions.
 * Route: /admin/work-orders/uid/:uid
 *
 * Lifecycle actions:
 *  - release   (PLANNED → RELEASED)        WORKORDER.RELEASE
 *  - issue     (RELEASED | IN_PROGRESS)    WORKORDER.MANAGE
 *  - apply-cost (any WIP state)            WORKORDER.MANAGE
 *  - complete  (IN_PROGRESS → COMPLETED)   WORKORDER.CLOSE
 *  - close     (COMPLETED → CLOSED)        WORKORDER.CLOSE
 *  - cancel    (PLANNED|RELEASED|IN_PROGRESS|COMPLETED) WORKORDER.MANAGE
 */
@Component({
  selector: 'app-work-order-detail',
  imports: [RequiredFieldsDirective, ReferencePickerComponent, EnumLabelPipe, AppDatePipe, FormsModule, RouterLink, DecimalPipe, UidPickerComponent],
  templateUrl: './work-order-detail.component.html',
  styleUrl: './work-order-detail.component.scss',
})
export class WorkOrderDetailComponent {
  private readonly mfgService = inject(ManufacturingService);
  private readonly branchService = inject(BranchService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly alerts = inject(AlertService);
  private readonly confirmDialog = inject(ConfirmService);
  protected readonly session = inject(SessionStore);

  // ── Picker options ────────────────────────────────────────────────────────
  readonly branchOptions = signal<UidOption[]>([]);
  /** True when the branch list could not be loaded (non-fatal; branch field shows a notice). */
  readonly branchesUnavailable = signal(false);
  /** Operation options for the "Apply Cost" action (derived from the loaded WO). */
  readonly operationOptions = computed<UidOption[]>(() => {
    const ops = this.wo()?.operations ?? [];
    return ops.map((op) => ({ uid: op.uid, label: op.description, hint: `Seq ${op.seqNo}` }));
  });

  /** Route input bound via withComponentInputBinding. */
  readonly uid = input.required<string>();

  // ── Entity state ─────────────────────────────────────────────────────────
  readonly wo = signal<WorkOrderDto | null>(null);
  readonly woState = signal<LoadState>('loading');

  // ── Edit form ─────────────────────────────────────────────────────────────
  readonly fPlannedQty = signal('');
  readonly fBomUid = signal('');
  readonly fBranchUid = signal('');
  readonly fPlannedDate = signal('');
  readonly fNotes = signal('');
  readonly saving = signal(false);
  readonly saveError = signal<string | null>(null);

  // ── Release action ────────────────────────────────────────────────────────
  readonly releaseBomUid = signal('');
  readonly releasing = signal(false);
  readonly releaseError = signal<string | null>(null);

  // ── Issue components action ───────────────────────────────────────────────
  readonly issuePostingDate = signal(todayLocal());
  readonly issuing = signal(false);
  readonly issuingLines = signal(false);
  readonly issueError = signal<string | null>(null);
  /** Map componentUid → supervisor-entered actual qty, pre-filled with the remaining planned qty. */
  readonly lineQtys = signal<Record<string, string>>({});

  // ── Apply cost action ─────────────────────────────────────────────────────
  readonly costLabourAmount = signal('');
  readonly costOverheadAmount = signal('');
  readonly costOperationUid = signal('');
  readonly costPostingDate = signal(todayLocal());
  readonly applyingCost = signal(false);
  readonly applyCostError = signal<string | null>(null);

  // ── Complete action ───────────────────────────────────────────────────────
  readonly completeGoodQty = signal('');
  readonly completeScrapQty = signal('');
  readonly completeAllowOverRun = signal(false);
  readonly completePostingDate = signal(todayLocal());
  readonly completing = signal(false);
  readonly completeError = signal<string | null>(null);

  // ── Close action ─────────────────────────────────────────────────────────
  readonly closePostingDate = signal(todayLocal());
  readonly closing = signal(false);
  readonly closeError = signal<string | null>(null);

  // ── Cancel action ─────────────────────────────────────────────────────────
  readonly cancelReason = signal('');
  readonly cancelling = signal(false);
  readonly cancelError = signal<string | null>(null);

  // ── Add operation child ───────────────────────────────────────────────────
  readonly opSeqNo = signal('');
  readonly opDescription = signal('');
  readonly opWorkCentre = signal('');
  readonly opLabourAmount = signal('');
  readonly opOverheadAmount = signal('');
  readonly addingOp = signal(false);
  readonly addOpError = signal<string | null>(null);

  // ── Remove operation busy state ───────────────────────────────────────────
  readonly removingOpUid = signal<string | null>(null);

  // ── Permissions ───────────────────────────────────────────────────────────
  readonly canManage = computed(() => this.session.hasPermission('WORKORDER.MANAGE'));
  readonly canRelease = computed(() => this.session.hasPermission('WORKORDER.RELEASE'));
  readonly canClose = computed(() => this.session.hasPermission('WORKORDER.CLOSE'));
  /**
   * Gates the "open the bill of materials" signpost shown when no component lines exist.
   * Both /admin/boms and /admin/boms/uid/:uid are guarded by BOM.VIEW, so without it the
   * link would only lead to a blocked route — show plain guidance instead.
   */
  readonly canViewBom = computed(() => this.session.hasPermission('BOM.VIEW'));

  // ── Status helpers ────────────────────────────────────────────────────────
  readonly canEdit = computed(() => {
    const s = this.wo()?.status;
    return s === 'PLANNED' && this.canManage();
  });
  readonly canReleaseAction = computed(() => {
    return this.wo()?.status === 'PLANNED' && this.canRelease();
  });
  readonly canIssue = computed(() => {
    const s = this.wo()?.status;
    return (s === 'RELEASED' || s === 'IN_PROGRESS') && this.canManage();
  });
  readonly canApplyCost = computed(() => {
    const s = this.wo()?.status;
    return (s === 'RELEASED' || s === 'IN_PROGRESS') && this.canManage();
  });
  readonly canComplete = computed(() => {
    return this.wo()?.status === 'IN_PROGRESS' && this.canClose();
  });
  readonly canCloseAction = computed(() => {
    return this.wo()?.status === 'COMPLETED' && this.canClose();
  });
  readonly canCancel = computed(() => {
    const s = this.wo()?.status;
    return (
      (s === 'PLANNED' || s === 'RELEASED' || s === 'IN_PROGRESS' || s === 'COMPLETED') &&
      this.canManage()
    );
  });
  readonly canAddOp = computed(() => {
    return this.canManage();
  });

  // Expose global String constructor for use in templates.
  protected readonly String = String;

  constructor() {
    queueMicrotask(() => this.init());
  }

  private init(): void {
    this.load();
  }

  load(): void {
    this.woState.set('loading');
    this.mfgService.getByUid(this.uid()).subscribe({
      next: (w) => {
        this.wo.set(w);
        this.woState.set('idle');
        this.patchForm(w);
        this.initLineQtys(w);
        this.loadBranchOptions(w);
      },
      error: () => this.woState.set('error'),
    });
  }

  private loadBranchOptions(w: WorkOrderDto): void {
    // WorkOrderDto.companyId is the numeric id. BranchService.list needs companyUid.
    // Resolve: load all companies for the current org and match by id.
    this.branchesUnavailable.set(false);
    this.organisationService.current().subscribe({
      next: (org) => {
        this.companyService.list(org.uid).subscribe({
          next: (companies) => {
            const company = companies.find((c) => c.id === w.companyId);
            if (!company) return;
            this.branchService.list(company.uid).subscribe({
              next: (branches) => {
                this.branchOptions.set(
                  branches.filter((b) => b.status === 'ACTIVE').map((b) => ({ uid: b.uid, label: b.name, hint: b.code })),
                );
              },
              error: () => { this.branchOptions.set([]); this.branchesUnavailable.set(true); },
            });
          },
          error: () => { this.branchesUnavailable.set(true); },
        });
      },
      error: () => { this.branchesUnavailable.set(true); },
    });
  }

  private patchForm(w: WorkOrderDto): void {
    this.fPlannedQty.set(w.plannedQty ?? '');
    this.fBomUid.set(w.bomUid ?? '');
    this.fBranchUid.set(w.branchId ?? '');
    this.fPlannedDate.set(w.plannedDate ?? '');
    this.fNotes.set(w.notes ?? '');
  }

  /** Pre-fill each un-fully-issued component line's actual-qty input with (plannedQty − issuedQty). */
  private initLineQtys(w: WorkOrderDto): void {
    const qtys: Record<string, string> = {};
    for (const comp of w.components) {
      if (comp.status === 'ISSUED') continue;
      const remaining = Number(comp.plannedQty) - Number(comp.issuedQty);
      qtys[comp.uid] = remaining > 0 ? String(Number(remaining.toFixed(6))) : '';
    }
    this.lineQtys.set(qtys);
  }

  onLineQtyChange(componentUid: string, val: unknown): void {
    this.lineQtys.update((m) => ({
      ...m,
      [componentUid]: val === null || val === undefined ? '' : String(val),
    }));
  }

  // ── Save (update) ─────────────────────────────────────────────────────────

  save(): void {
    const plannedQty = this.fPlannedQty().trim();
    if (!plannedQty || isNaN(Number(plannedQty)) || Number(plannedQty) <= 0) {
      this.saveError.set('Planned quantity must be a positive number.');
      return;
    }
    this.saving.set(true);
    this.saveError.set(null);

    const request: UpdateWorkOrderRequest = {
      plannedQty,
      bomUid: this.fBomUid().trim() || undefined,
      branchUid: this.fBranchUid().trim() || undefined,
      plannedDate: this.fPlannedDate().trim() || undefined,
      notes: this.fNotes().trim() || undefined,
    };

    this.mfgService.update(this.uid(), request).subscribe({
      next: (updated) => {
        this.wo.set(updated);
        this.saving.set(false);
        this.alerts.success('Work order saved', updated.woNumber);
        this.patchForm(updated);
      },
      error: (err: unknown) => {
        this.saveError.set(this.messageFrom(err, 'Could not save work order.'));
        this.saving.set(false);
      },
    });
  }

  // ── Release ───────────────────────────────────────────────────────────────

  async release(): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: 'Release this work order?',
      message: 'Releasing opens the order for component issue and production.',
      confirmLabel: 'Release',
      tone: 'primary',
    });
    if (!ok) return;
    this.releasing.set(true);
    this.releaseError.set(null);
    const bomUid = this.releaseBomUid().trim();
    const request: ReleaseWorkOrderRequest | undefined = bomUid ? { bomUid } : undefined;
    this.mfgService.release(this.uid(), request).subscribe({
      next: (updated) => {
        this.wo.set(updated);
        this.releasing.set(false);
        this.alerts.success('Work order released', updated.woNumber);
      },
      error: (err: unknown) => {
        this.releaseError.set(this.messageFrom(err, 'Could not release work order.'));
        this.releasing.set(false);
      },
    });
  }

  // ── Issue components ───────────────────────────────────────────────────────

  async issueComponents(): Promise<void> {
    const postingDate = this.issuePostingDate().trim();
    if (!postingDate) {
      this.issueError.set('Posting date is required.');
      return;
    }
    const ok = await this.confirmDialog.confirm({
      title: 'Issue all components?',
      message: 'It issues the full planned component quantities from stock to this work order and posts the stock movements.',
      confirmLabel: 'Issue components',
      tone: 'danger',
    });
    if (!ok) return;
    this.issuing.set(true);
    this.issueError.set(null);
    const request: IssueComponentsRequest = { full: true, postingDate };
    this.mfgService.issueComponents(this.uid(), request).subscribe({
      next: (updated) => {
        this.wo.set(updated);
        this.initLineQtys(updated);
        this.issuing.set(false);
        this.alerts.success('Components issued', updated.woNumber);
      },
      error: (err: unknown) => {
        this.issueError.set(this.messageFrom(err, 'Could not issue components.'));
        this.issuing.set(false);
      },
    });
  }

  /**
   * Issue only the per-line quantities the supervisor entered (may be less or more
   * than the planned recipe amount). Blank inputs are skipped; a non-positive or
   * non-numeric entry blocks the whole submission with a friendly inline error.
   */
  async issueEnteredQuantities(): Promise<void> {
    const postingDate = this.issuePostingDate().trim();
    if (!postingDate) {
      this.issueError.set('Posting date is required.');
      return;
    }
    const qtys = this.lineQtys();
    const components = this.wo()?.components ?? [];
    const lines: IssueComponentLineRequest[] = [];
    for (const comp of components) {
      const raw = qtys[comp.uid];
      if (raw === undefined || raw === null) continue;
      const trimmed = String(raw).trim();
      if (trimmed === '') continue;
      if (isNaN(Number(trimmed)) || Number(trimmed) <= 0) {
        this.issueError.set(
          `Actual qty for ${comp.componentProductCode} must be a positive number.`,
        );
        return;
      }
      lines.push({ componentUid: comp.uid, qty: trimmed });
    }
    if (lines.length === 0) {
      this.issueError.set('Enter at least one actual quantity to issue.');
      return;
    }

    const ok = await this.confirmDialog.confirm({
      title: 'Issue the entered quantities?',
      message: 'It issues the quantities you entered from stock to this work order and posts the stock movements.',
      confirmLabel: 'Issue quantities',
      tone: 'danger',
    });
    if (!ok) return;
    this.issuingLines.set(true);
    this.issueError.set(null);
    const request: IssueComponentsRequest = { postingDate, lines };
    this.mfgService.issueComponents(this.uid(), request).subscribe({
      next: (updated) => {
        this.wo.set(updated);
        this.initLineQtys(updated);
        this.issuingLines.set(false);
        this.alerts.success('Components issued', updated.woNumber);
      },
      error: (err: unknown) => {
        this.issueError.set(this.messageFrom(err, 'Could not issue components.'));
        this.issuingLines.set(false);
      },
    });
  }

  // ── Apply cost ─────────────────────────────────────────────────────────────

  async applyCost(): Promise<void> {
    const postingDate = this.costPostingDate().trim();
    if (!postingDate) {
      this.applyCostError.set('Posting date is required.');
      return;
    }
    const labour = this.costLabourAmount().trim();
    const overhead = this.costOverheadAmount().trim();
    if ((!labour || Number(labour) <= 0) && (!overhead || Number(overhead) <= 0)) {
      this.applyCostError.set('At least one of labour or overhead amount must be positive.');
      return;
    }
    const ok = await this.confirmDialog.confirm({
      title: 'Apply this cost?',
      message: 'The labour and overhead amounts are posted to the work order’s cost.',
      confirmLabel: 'Apply cost',
      tone: 'danger',
    });
    if (!ok) return;
    this.applyingCost.set(true);
    this.applyCostError.set(null);
    const request: ApplyCostRequest = {
      labourAmount: labour || undefined,
      overheadAmount: overhead || undefined,
      operationUid: this.costOperationUid().trim() || undefined,
      postingDate,
    };
    this.mfgService.applyCost(this.uid(), request).subscribe({
      next: (updated) => {
        this.wo.set(updated);
        this.applyingCost.set(false);
        this.alerts.success('Cost applied', updated.woNumber);
      },
      error: (err: unknown) => {
        this.applyCostError.set(this.messageFrom(err, 'Could not apply cost.'));
        this.applyingCost.set(false);
      },
    });
  }

  // ── Complete ──────────────────────────────────────────────────────────────

  async complete(): Promise<void> {
    const goodQty = this.completeGoodQty().trim();
    const postingDate = this.completePostingDate().trim();
    if (!goodQty || isNaN(Number(goodQty)) || Number(goodQty) <= 0) {
      this.completeError.set('Good quantity must be a positive number.');
      return;
    }
    if (!postingDate) {
      this.completeError.set('Posting date is required.');
      return;
    }
    const ok = await this.confirmDialog.confirm({
      title: 'Complete this work order?',
      message: 'It receives the finished goods into stock and posts the production.',
      confirmLabel: 'Complete order',
      tone: 'danger',
    });
    if (!ok) return;
    this.completing.set(true);
    this.completeError.set(null);
    const request: CompleteWorkOrderRequest = {
      goodQty,
      scrapQty: this.completeScrapQty().trim() || undefined,
      allowOverRun: this.completeAllowOverRun(),
      postingDate,
    };
    this.mfgService.complete(this.uid(), request).subscribe({
      next: (updated) => {
        this.wo.set(updated);
        this.completing.set(false);
        this.alerts.success('Work order completed', updated.woNumber);
      },
      error: (err: unknown) => {
        this.completeError.set(this.messageFrom(err, 'Could not complete work order.'));
        this.completing.set(false);
      },
    });
  }

  // ── Close ─────────────────────────────────────────────────────────────────

  async closeOrder(): Promise<void> {
    const postingDate = this.closePostingDate().trim();
    if (!postingDate) {
      this.closeError.set('Posting date is required.');
      return;
    }
    const ok = await this.confirmDialog.confirm({
      title: 'Close this work order?',
      message: 'Closing finalises the order’s cost. No further issues or completions are possible.',
      confirmLabel: 'Close order',
      tone: 'danger',
    });
    if (!ok) return;
    this.closing.set(true);
    this.closeError.set(null);
    const request: CloseWorkOrderRequest = { postingDate };
    this.mfgService.close(this.uid(), request).subscribe({
      next: (updated) => {
        this.wo.set(updated);
        this.closing.set(false);
        this.alerts.success('Work order closed', updated.woNumber);
      },
      error: (err: unknown) => {
        this.closeError.set(this.messageFrom(err, 'Could not close work order.'));
        this.closing.set(false);
      },
    });
  }

  // ── Cancel ────────────────────────────────────────────────────────────────

  async cancelOrder(): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: 'Cancel this work order?',
      message: 'The work order is cancelled and cannot be resumed.',
      confirmLabel: 'Cancel order',
      tone: 'danger',
    });
    if (!ok) return;
    this.cancelling.set(true);
    this.cancelError.set(null);
    const reason = this.cancelReason().trim() || undefined;
    this.mfgService.cancel(this.uid(), reason).subscribe({
      next: (updated) => {
        this.wo.set(updated);
        this.cancelling.set(false);
        this.alerts.success('Work order cancelled', updated.woNumber);
      },
      error: (err: unknown) => {
        this.cancelError.set(this.messageFrom(err, 'Could not cancel work order.'));
        this.cancelling.set(false);
      },
    });
  }

  // ── Add operation ─────────────────────────────────────────────────────────

  addOperation(): void {
    const seqNo = this.opSeqNo().trim();
    const description = this.opDescription().trim();
    if (!seqNo || isNaN(Number(seqNo)) || Number(seqNo) < 1) {
      this.addOpError.set('Sequence number must be a positive integer.');
      return;
    }
    if (!description) {
      this.addOpError.set('Description is required.');
      return;
    }
    this.addingOp.set(true);
    this.addOpError.set(null);
    const request: AddOperationRequest = {
      seqNo,
      description,
      workCentre: this.opWorkCentre().trim() || undefined,
      labourAmount: this.opLabourAmount().trim() || undefined,
      overheadAmount: this.opOverheadAmount().trim() || undefined,
    };
    this.mfgService.addOperation(this.uid(), request).subscribe({
      next: (op) => {
        this.wo.update((w) => (w ? { ...w, operations: [...w.operations, op] } : w));
        this.addingOp.set(false);
        this.opSeqNo.set('');
        this.opDescription.set('');
        this.opWorkCentre.set('');
        this.opLabourAmount.set('');
        this.opOverheadAmount.set('');
        this.addOpError.set(null);
        this.alerts.success('Operation added');
      },
      error: (err: unknown) => {
        this.addOpError.set(this.messageFrom(err, 'Could not add operation.'));
        this.addingOp.set(false);
      },
    });
  }

  // ── Remove operation ──────────────────────────────────────────────────────

  async removeOperation(op: WorkOrderOperationDto): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: `Remove operation ${op.seqNo}?`,
      message: 'The operation is removed from this work order.',
      confirmLabel: 'Remove operation',
      tone: 'danger',
    });
    if (!ok) return;
    if (this.removingOpUid() !== null) return;
    this.removingOpUid.set(op.uid);
    this.mfgService.removeOperation(this.uid(), op.uid).subscribe({
      next: () => {
        this.wo.update((w) =>
          w ? { ...w, operations: w.operations.filter((o) => o.uid !== op.uid) } : w,
        );
        this.removingOpUid.set(null);
        this.alerts.success('Operation removed');
      },
      error: (err: unknown) => {
        this.removingOpUid.set(null);
        this.saveError.set(this.messageFrom(err, 'Could not remove operation.'));
      },
    });
  }

  // ── Display helpers ───────────────────────────────────────────────────────

  trackByUid(_: number, item: WorkOrderComponentDto | WorkOrderOperationDto): string {
    return item.uid;
  }

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
