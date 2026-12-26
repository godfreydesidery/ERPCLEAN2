import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AlertService } from '../../../../core/feedback/alert.service';
import { ConfirmService } from '../../../../core/feedback/confirm.service';
import { SessionStore } from '../../../../core/auth/session.store';
import { StockTransferDto } from './stock-transfer.model';
import { StockTransferService, TransferLineSerials } from './stock-transfer.service';
import {
  SerialNumbersComponent,
  parseSerials,
  serialsProblem,
} from '../../../../shared/serial-numbers/serial-numbers.component';
import { StockLocationService } from '../locations/stock-location.service';
import { downloadBlob } from '../../reporting/reporting.utils';
import { AppDatePipe } from '../../../../shared/app-date.pipe';

import { EnumLabelPipe } from '../../../../shared/enum-label.pipe';
@Component({
  selector: 'app-stock-transfer-detail',
  imports: [EnumLabelPipe, AppDatePipe, DecimalPipe, RouterLink, SerialNumbersComponent],
  templateUrl: './stock-transfer-detail.component.html',
  styleUrl: './stock-transfer-detail.component.scss',
})
export class StockTransferDetailComponent {
  readonly uid = input.required<string>();

  private readonly transferService = inject(StockTransferService);
  private readonly locationService = inject(StockLocationService);
  private readonly alerts = inject(AlertService);
  private readonly confirmDialog = inject(ConfirmService);
  protected readonly session = inject(SessionStore);

  readonly entity = signal<StockTransferDto | null>(null);
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('loading');

  /** id → "code — name" map loaded once for label resolution. */
  private readonly locationNameMap = signal<Map<string, string>>(new Map());

  readonly actionBusy = signal(false);
  readonly actionError = signal<string | null>(null);

  readonly canCreate = computed(() => this.session.hasPermission('STOCK.TRANSFER.CREATE'));
  readonly canReceive = computed(() => this.session.hasPermission('STOCK.TRANSFER.RECEIVE'));

  // ── Branch gate (STK-05, owner ruling 2026-10-10) ────────────────────────────
  // Dispatch / complete happen at the SOURCE branch and Receive at the DESTINATION branch; root is
  // exempt. The API enforces it — this only stops offering a button that would be refused.
  private readonly activeBranchUid = computed(
    () => this.session.activeBranchUid() ?? this.session.user()?.activeBranchUid ?? null);
  private readonly isRoot = computed(() => this.session.user()?.isRoot === true);

  /** True when the caller may act for `branchUid` from the active branch (unknown → let the API decide). */
  private atBranch(branchUid: string | null | undefined): boolean {
    if (this.isRoot()) return true;
    const active = this.activeBranchUid();
    if (!branchUid || !active) return true;
    return branchUid === active;
  }

  // ── Derived booleans gated by status ─────────────────────────────────────────
  private readonly dispatchable = computed(() => {
    const e = this.entity();
    return this.canCreate() && e?.status === 'DRAFT';
  });
  readonly canDispatch = computed(() => {
    const e = this.entity();
    return this.dispatchable() && e?.transferMode === 'IN_TRANSIT' && this.atBranch(e?.sourceBranchUid);
  });
  readonly canCompleteInstant = computed(() => {
    const e = this.entity();
    return this.dispatchable() && e?.transferMode === 'INSTANT' && this.atBranch(e?.sourceBranchUid);
  });
  readonly canReceiveTransfer = computed(() => {
    const e = this.entity();
    return this.canReceive() && e?.status === 'DISPATCHED' && this.atBranch(e?.destBranchUid);
  });

  /** Why Dispatch/Receive is not offered here — tells the user which branch to switch to. */
  readonly switchBranchHint = computed(() => {
    const e = this.entity();
    if (!e) return null;
    if (this.dispatchable() && !this.atBranch(e.sourceBranchUid)) {
      const verb = e.transferMode === 'INSTANT' ? 'complete' : 'dispatch';
      return `Switch to ${e.sourceBranchName ?? 'the source branch'} to ${verb} this transfer.`;
    }
    if (this.canReceive() && e.status === 'DISPATCHED' && !this.atBranch(e.destBranchUid)) {
      return `Switch to ${e.destBranchName ?? 'the destination branch'} to receive this transfer.`;
    }
    return null;
  });
  /**
   * G-51 branch stock request: a DRAFT in-transit transfer seen from its DESTINATION branch is the
   * receiving side asking for stock — say who has to act, so it is not mistaken for a stuck transfer.
   */
  readonly requestHint = computed(() => {
    const e = this.entity();
    const active = this.activeBranchUid();
    if (!e || !active || e.status !== 'DRAFT' || e.transferMode !== 'IN_TRANSIT') return null;
    if (e.destBranchUid !== active || e.sourceBranchUid === active) return null;
    return `This is a stock request to ${e.sourceBranchName ?? 'the source branch'}: it waits there `
      + 'for them to review and dispatch, and nothing moves until they do. It can be cancelled while '
      + 'it is a draft.';
  });
  readonly canCancel = computed(() => {
    const e = this.entity();
    return this.canCreate() && e?.status === 'DRAFT';
  });

  // ── Line value totals (Kilimanjaro 2026-09-12 #5) ─────────────────────────

  /**
   * Σ line value, over the lines that HAVE one. Null when the transfer carries no valued line at
   * all, so the foot reads "—" rather than a total of zero for goods nobody has costed.
   */
  readonly totalValue = computed(() => {
    const lines = this.entity()?.lines ?? [];
    const valued = lines.filter((l) => l.valueAmount !== null && l.valueAmount !== undefined);
    if (valued.length === 0) return null;
    return valued.reduce((sum, l) => sum + (+(l.valueAmount ?? 0) || 0), 0);
  });

  /**
   * How many lines could not be valued. A total that silently omits them would understate what is
   * moving, so the screen says so instead — the same rule as the sales-report margin.
   */
  readonly unvaluedLineCount = computed(() =>
    (this.entity()?.lines ?? []).filter((l) => l.valueAmount === null || l.valueAmount === undefined)
      .length);

  // ── Entered (reference) cost, V116 ───────────────────────────────────────────

  /**
   * True when any line carries a cost the user typed at create. Only then does the table grow the
   * Entered columns — and only then are the system columns relabelled "System …", because that is
   * when "Price" on its own would be ambiguous. Same rule as the printed document.
   */
  readonly hasEnteredCost = computed(() =>
    (this.entity()?.lines ?? []).some(
      (l) => l.enteredUnitCost !== null && l.enteredUnitCost !== undefined,
    ));

  /** Σ entered value over the lines that have one; null when none does. */
  readonly totalEnteredValue = computed(() => {
    const entered = (this.entity()?.lines ?? []).filter(
      (l) => l.enteredValue !== null && l.enteredValue !== undefined,
    );
    if (entered.length === 0) return null;
    return entered.reduce((sum, l) => sum + (+(l.enteredValue ?? 0) || 0), 0);
  });

  /** Σ quantity, always answerable — every line has a qty. */
  readonly totalQty = computed(() =>
    (this.entity()?.lines ?? []).reduce((sum, l) => sum + (+l.qtyTransferred || 0), 0));

  // ── Export / print ───────────────────────────────────────────────────────────
  /** The endpoint requires REPORT.EXPORT on top of the view gate, so the buttons follow it. */
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly exporting = signal<'PDF' | 'XLSX' | null>(null);

  /**
   * Downloads the transfer as a document. "Print" is the PDF: browsers open it in a viewer that
   * prints, so a separate print path would only duplicate what the PDF already does — and it would
   * print the screen furniture with it.
   */
  exportAs(format: 'PDF' | 'XLSX'): void {
    const e = this.entity();
    if (!e || this.exporting()) return;
    this.exporting.set(format);
    this.transferService.export(e.uid, format).subscribe({
      next: (blob) => {
        const ext = format === 'PDF' ? 'pdf' : 'xlsx';
        downloadBlob(blob, `stock-transfer-${e.transferNumber ?? e.uid}.${ext}`);
        this.exporting.set(null);
      },
      error: () => {
        this.exporting.set(null);
        this.alerts.error('Could not prepare the download', 'Please try again.');
      },
    });
  }

  constructor() {
    queueMicrotask(() => this.init());
  }

  private init(): void {
    const uid = this.uid();
    if (!uid) return;
    this.state.set('loading');
    this.transferService.getByUid(uid).subscribe({
      next: (t) => {
        this.entity.set(t);
        this.state.set('idle');
        this.loadLocationNames();
      },
      error: (err) =>
        this.state.set(
          err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error',
        ),
    });
  }

  private loadLocationNames(): void {
    this.locationService.list(0, 500).subscribe({
      next: ({ rows }) => {
        const map = new Map<string, string>();
        for (const loc of rows) map.set(loc.id, `${loc.code} — ${loc.name}`);
        this.locationNameMap.set(map);
      },
      error: () => undefined, // non-fatal — label falls back
    });
  }

  locationLabel(locationId: string): string {
    return this.locationNameMap().get(locationId) ?? locationId.slice(0, 8) + '…';
  }

  // ── IMEI / serial numbers leaving (ADR-0078) ───────────────────────────────

  /** Raw entry per line uid, one number per line. */
  readonly serialsText = signal<Record<string, string | undefined>>({});

  setSerials(lineUid: string, text: string): void {
    this.serialsText.update((m) => ({ ...m, [lineUid]: text }));
  }

  /** The numbers to send, or null after telling the user what is missing. */
  private leavingSerials(): TransferLineSerials[] | null {
    const result: TransferLineSerials[] = [];
    for (const line of this.entity()?.lines ?? []) {
      if (!line.serialTracked) continue;
      const serials = parseSerials(this.serialsText()[line.uid]);
      const problem = serialsProblem(line.productName, +line.qtyTransferredBase, serials);
      if (problem) { this.actionError.set(problem); return null; }
      result.push({ lineUid: line.uid, serialNumbers: serials });
    }
    return result;
  }

  dispatch(): void {
    const serials = this.leavingSerials();
    if (!serials) return;
    this.runAction(() => this.transferService.dispatch(this.uid(), serials), 'dispatched');
  }

  async completeInstant(): Promise<void> {
    const serials = this.leavingSerials();
    if (!serials) return;
    const ok = await this.confirmDialog.confirm({
      title: 'Complete this transfer now?',
      message: 'Stock moves immediately from the source to the destination.',
      confirmLabel: 'Complete transfer',
      tone: 'danger',
    });
    if (!ok) return;
    this.runAction(() => this.transferService.completeInstant(this.uid(), serials), 'completed');
  }

  receive(): void {
    this.runAction(() => this.transferService.receive(this.uid()), 'received');
  }

  cancel(): void {
    if (this.actionBusy()) return;
    this.actionBusy.set(true);
    this.actionError.set(null);
    this.transferService.cancel(this.uid()).subscribe({
      next: () => {
        this.actionBusy.set(false);
        this.alerts.success('Transfer cancelled');
        // Reload to reflect CANCELLED status
        this.init();
      },
      error: (err: unknown) => {
        this.actionError.set(this.messageFrom(err, 'Could not cancel transfer.'));
        this.actionBusy.set(false);
      },
    });
  }

  private runAction(
    call: () => ReturnType<typeof this.transferService.dispatch>,
    verb: string,
  ): void {
    if (this.actionBusy()) return;
    this.actionBusy.set(true);
    this.actionError.set(null);
    call().subscribe({
      next: (updated) => {
        this.entity.set(updated);
        this.actionBusy.set(false);
        this.alerts.success(`Transfer ${verb}`);
      },
      error: (err: unknown) => {
        this.actionError.set(this.messageFrom(err, `Could not perform action.`));
        this.actionBusy.set(false);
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
