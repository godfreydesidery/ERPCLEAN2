import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import {
  CreateDeliveryRequest,
  SalesOrderDto,
  SalesOrderLineDto,
} from '../models/sales-orders.model';
import { SalesOrdersService } from './sales-orders.service';
import {
  SerialNumbersComponent,
  parseSerials,
  serialsProblem,
} from '../../../shared/serial-numbers/serial-numbers.component';
import { baseToUnit, lineFactor } from './line-units';
import {
  ManagerApproval,
  ManagerApprovalDialogComponent,
} from '../../../shared/manager-approval/manager-approval-dialog.component';
import { BatchContextService } from '../stock/batches/batch-context.service';
import { LineBatchesComponent } from '../stock/batches/line-batches.component';
import { BatchPick } from '../stock/batches/stock-batch.model';
import { StockBatchService } from '../stock/batches/stock-batch.service';
import {
  EXPIRED_OVERRIDE_PERMISSION,
  ExpiredPrompt,
  expiredRefusal,
  linesNamedIn,
} from './expired-approval';
import { todayLocal } from '../../../shared/date.util';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';

interface DeliveryLineEntry {
  line: SalesOrderLineDto;
  /** Base units in one of the line's units (1 for a base-unit line) — SAL-01. */
  factor: number;
  /** Open (undelivered) quantity in the line's OWN unit (e.g. Crates), not base units. */
  openQty: number;
  /** User-entered qty string, in the line's unit; validated before submit. */
  qtyInput: string;
  include: boolean;
  /** ADR-0078: IMEI / serial numbers of the units going out, one per line; tracked products only. */
  serialsText: string;
  /** ADR-0083: chosen batches in base units; empty = the server chooses. */
  batches: BatchPick[];
  /** Set while the batch picker is open. */
  pickerProductUid: string | null;
}

type LoadState = 'loading' | 'idle' | 'error';

/**
 * Create Delivery from a Sales Order. Route: /admin/deliveries/create?soUid=<uid>.
 * Loads the SO and its open lines, lets user pick which lines to deliver and at what qty
 * (up to the line's open quantity — supports partial delivery).
 *
 * SAL-01 / LSF-01: quantities here are in each order line's OWN unit (the unit it was ordered
 * and priced in — a Crate of 24 is "1", not "24"); the server converts to base for stock.
 */
@Component({
  selector: 'app-delivery-create',
  imports: [RequiredFieldsDirective, FormsModule, RouterLink, DecimalPipe, SerialNumbersComponent, LineBatchesComponent, ManagerApprovalDialogComponent],
  templateUrl: './delivery-create.component.html',
  styleUrl: './delivery-create.component.scss',
})
export class DeliveryCreateComponent {
  private readonly soService = inject(SalesOrdersService);
  private readonly alerts = inject(AlertService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  protected readonly session = inject(SessionStore);
  private readonly batchService = inject(StockBatchService);
  private readonly batchContext = inject(BatchContextService);

  readonly allowBatchChoice = signal(false);
  private expiredAction: 'APPROVE' | 'BLOCK' | null = null;
  readonly expiredPrompt = signal<ExpiredPrompt | null>(null);
  protected readonly expiredPermission = EXPIRED_OVERRIDE_PERMISSION;

  readonly soUid = signal('');
  readonly order = signal<SalesOrderDto | null>(null);
  readonly orderState = signal<LoadState>('loading');
  readonly lineEntries = signal<DeliveryLineEntry[]>([]);

  readonly deliveryDate = signal(todayLocal());
  readonly notes = signal('');
  readonly saving = signal(false);
  readonly formError = signal<string | null>(null);

  readonly canCreate = computed(() => this.session.hasPermission('SALES.DELIVERY.CREATE'));

  readonly hasSelected = computed(() => this.lineEntries().some((e) => e.include));

  constructor() {
    const uid = this.route.snapshot.queryParamMap.get('soUid') ?? '';
    this.soUid.set(uid);
    if (uid) {
      this.loadOrder(uid);
    } else {
      this.orderState.set('error');
    }
  }

  private loadOrder(uid: string): void {
    this.orderState.set('loading');
    this.soService.getOrderByUid(uid).subscribe({
      next: (o) => {
        this.order.set(o);
        this.orderState.set('idle');
        this.soService.listOrderLines(uid).subscribe({
          next: (lines) => {
            const openLines = lines.filter((l) => +l.openQtyBase > 0);
            this.lineEntries.set(
              openLines.map((l) => {
                const factor = lineFactor(l);
                const openQty = baseToUnit(l.openQtyBase, factor);
                return {
                  line: l, factor, openQty, qtyInput: String(openQty), include: true, serialsText: '',
                  batches: [], pickerProductUid: null,
                };
              }),
            );
            this.probeBatchRules();
          },
        });
      },
      error: () => this.orderState.set('error'),
    });
  }

  toggleLine(index: number, include: boolean): void {
    this.lineEntries.update((entries) => {
      const copy = [...entries];
      copy[index] = { ...copy[index], include };
      return copy;
    });
  }

  updateQty(index: number, qty: number | string | null): void {
    // type="number" emits a JS number via ngModelChange; coerce so .qtyInput is always a string.
    const qtyStr = qty === null || qty === undefined ? '' : String(qty);
    this.lineEntries.update((entries) => {
      const copy = [...entries];
      copy[index] = { ...copy[index], qtyInput: qtyStr, batches: [], pickerProductUid: null };
      return copy;
    });
  }

  updateSerials(index: number, serialsText: string): void {
    this.lineEntries.update((entries) => entries.map((e, i) => (i === index ? { ...e, serialsText } : e)));
  }

  private patchEntry(index: number, change: Partial<DeliveryLineEntry>): void {
    this.lineEntries.update((entries) => entries.map((e, i) => (i === index ? { ...e, ...change } : e)));
  }

  private productUidOf(entry: DeliveryLineEntry, then: (productUid: string) => void): void {
    const companyId = this.order()?.companyId;
    if (!companyId) return;
    this.batchContext.productUid(companyId, entry.line.productCode, entry.line.productId).subscribe({
      next: (uid) => {
        if (uid) then(uid);
      },
      error: () => undefined,
    });
  }

  /** The company rules travel with the choices of any product, so ask once with the first line. */
  private probeBatchRules(): void {
    const first = this.lineEntries()[0];
    if (!first) return;
    this.productUidOf(first, (productUid) =>
      this.batchService.choices(productUid).subscribe({
        next: (c) => {
          this.allowBatchChoice.set(c.allowChoice);
          this.expiredAction = c.expiredAction;
        },
        error: () => undefined,
      }),
    );
  }

  openBatches(index: number): void {
    this.productUidOf(this.lineEntries()[index], (uid) => this.patchEntry(index, { pickerProductUid: uid }));
  }

  closeBatches(index: number): void {
    this.patchEntry(index, { pickerProductUid: null });
  }

  setBatches(index: number, batches: BatchPick[]): void {
    this.patchEntry(index, { batches, pickerProductUid: null });
  }

  batchSummary(entry: DeliveryLineEntry): string {
    return entry.batches.map((b) => `${b.lotNumber ?? 'No batch'}: ${b.quantity}`).join(', ');
  }

  onExpiredApproved(approval: ManagerApproval): void {
    const prompt = this.expiredPrompt();
    this.expiredPrompt.set(null);
    prompt?.retry(approval.authoriserUid);
  }

  /** Base units being delivered on a line: how many IMEI / serial numbers it needs. */
  unitsOf(entry: DeliveryLineEntry): number {
    return Math.round((Number(entry.qtyInput) || 0) * entry.factor * 1e6) / 1e6;
  }

  submit(expired?: { authoriserUid: string; lineUids: string[] }): void {
    if (this.saving()) return;

    const deliveryDate = this.deliveryDate().trim();
    if (!deliveryDate) { this.formError.set('Delivery date is required.'); return; }

    const selected = this.lineEntries().filter((e) => e.include);
    if (selected.length === 0) { this.formError.set('Select at least one line to deliver.'); return; }

    for (const entry of selected) {
      const qty = Number(entry.qtyInput);
      if (isNaN(qty) || qty <= 0) {
        this.formError.set(`Invalid quantity for ${entry.line.productCode}.`);
        return;
      }
      if (qty > entry.openQty) {
        this.formError.set(
          `Quantity for ${entry.line.productCode} exceeds open balance (${entry.openQty} ${entry.line.unitName}).`,
        );
        return;
      }
      const problem = entry.line.serialTracked
        ? serialsProblem(entry.line.productName, this.unitsOf(entry), parseSerials(entry.serialsText))
        : null;
      if (problem) { this.formError.set(problem); return; }
    }

    this.saving.set(true);
    this.formError.set(null);

    const req: CreateDeliveryRequest = {
      salesOrderUid: this.soUid(),
      deliveryDate,
      notes: this.notes().trim() || undefined,
      lines: selected.map((e) => ({
        salesOrderLineUid: e.line.uid,
        // type="number" may have stored a JS number in qtyInput; coerce so payload is always a string.
        qtyDelivered: String(e.qtyInput ?? ''),
        ...(e.line.serialTracked ? { serialNumbers: parseSerials(e.serialsText) } : {}),
        ...(e.batches.length > 0 ? { batches: e.batches } : {}),
        ...(expired?.lineUids.includes(e.line.uid) ? { expiredAuthorisedByUid: expired.authoriserUid } : {}),
      })),
    };

    this.soService.createDelivery(req).subscribe({
      next: (d) => {
        this.saving.set(false);
        this.alerts.success('Delivery created', d.deliveryNumber ?? 'DRAFT');
        this.router.navigateByUrl(`/admin/deliveries/uid/${d.uid}`);
      },
      error: (err: unknown) => {
        this.formError.set(this.messageFrom(err, 'Could not create delivery.'));
        this.saving.set(false);
        const message = expiredRefusal(err);
        if (!expired && message !== null && this.expiredAction !== 'BLOCK') {
          const lineUids = linesNamedIn(message, selected.map((e) => e.line)).map((l) => l.uid);
          this.expiredPrompt.set({ message, retry: (authoriserUid) => this.submit({ authoriserUid, lineUids }) });
        }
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
