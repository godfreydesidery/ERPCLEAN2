import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Subject, switchMap } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import {
  CreateSalesReturnRequest,
  DeliveryDto,
  DeliveryLineDto,
  SalesReturnDto,
} from '../models/sales-orders.model';
import { SalesOrdersService } from './sales-orders.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { UidPickerComponent, UidOption } from '../../../shared/uid-picker/uid-picker.component';
import { todayLocal } from '../../../shared/date.util';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';

/** Per-line entry state for the return form. */
interface ReturnLineEntry {
  line: DeliveryLineDto;
  /**
   * Returnable, in BASE units = qtyDeliveredBase − returnedQtyBase. A return is entered in base
   * units (one broken bottle can come back out of a crate); qtyDelivered is in the delivery line's
   * own unit and must not be mixed with the base counters (SAL-01).
   */
  returnable: number;
  /** User-entered return qty; string for two-way binding, validated on submit */
  qtyInput: string;
  /** ADR-0078: units still with the customer, when the line was delivered with numbers; else []. */
  serials: string[];
  /** The ones coming back. Their count is the quantity returned. */
  picked: string[];
}

type LoadState = 'idle' | 'loading' | 'error';

/**
 * Create a sales return against a delivery.
 * Route: /admin/sales-returns/create?deliveryUid=<uid>
 * Gate: SALES.RETURN.CREATE
 *
 * Shows delivery lines with their delivered qty and the returnable balance
 * (delivered − already returned). User enters returned qty per line (≤ returnable).
 * Submitting creates + confirms the return (backend atomically: stock-in + COGS reversal + credit note).
 */
@Component({
  selector: 'app-sales-return-create',
  imports: [RequiredFieldsDirective, EnumLabelPipe, AppDatePipe, FormsModule, RouterLink, DecimalPipe, UidPickerComponent],
  templateUrl: './sales-return-create.component.html',
  styleUrl: './sales-return-create.component.scss',
})
export class SalesReturnCreateComponent implements OnInit {
  private readonly soService = inject(SalesOrdersService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly alerts = inject(AlertService);
  private readonly router = inject(Router);
  protected readonly session = inject(SessionStore);

  /** Bound from query param ?deliveryUid= via withComponentInputBinding. */
  readonly deliveryUid = input<string>();

  // ── Delivery picker ────────────────────────────────────────────────────────
  readonly deliveries = signal<DeliveryDto[]>([]);
  readonly deliveryOptions = computed<UidOption[]>(() =>
    this.deliveries().map((d) => ({
      uid: d.uid,
      label: d.deliveryNumber ?? d.uid,
      hint: d.status,
    })),
  );

  // ── Delivery lookup ────────────────────────────────────────────────────────
  readonly deliveryUidInput = signal('');
  readonly delivery = signal<DeliveryDto | null>(null);
  readonly deliveryState = signal<LoadState>('idle');
  readonly deliveryError = signal<string | null>(null);

  // ── Return form ────────────────────────────────────────────────────────────
  readonly returnDate = signal(todayLocal());
  readonly reason = signal('');
  readonly lineEntries = signal<ReturnLineEntry[]>([]);
  readonly formError = signal<string | null>(null);
  readonly saving = signal(false);

  // ── Permissions ────────────────────────────────────────────────────────────
  readonly canCreate = computed(() => this.session.hasPermission('SALES.RETURN.CREATE'));

  readonly hasReturnableLines = computed(() =>
    this.lineEntries().some((e) => e.returnable > 0),
  );

  private readonly lookupTrigger$ = new Subject<string>();

  ngOnInit(): void {
    const uid = this.deliveryUid();
    if (uid) {
      this.deliveryUidInput.set(uid);
      this.lookupTrigger$.next(uid);
    }
    this.loadDeliveries();
  }

  private loadDeliveries(): void {
    this.organisationService.current().subscribe({
      next: (org) => {
        this.companyService.list(org.uid).subscribe({
          next: (companies) => {
            if (companies.length > 0) {
              this.soService.listDeliveries(companies[0].id, 0, 200).subscribe({
                next: ({ rows }) => this.deliveries.set(rows),
                error: () => undefined,
              });
            }
          },
          error: () => undefined,
        });
      },
      error: () => undefined,
    });
  }

  constructor() {
    this.lookupTrigger$
      .pipe(
        switchMap((uid) => {
          this.deliveryState.set('loading');
          this.deliveryError.set(null);
          this.delivery.set(null);
          this.lineEntries.set([]);
          return this.soService.getDeliveryByUid(uid);
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: (d) => {
          this.delivery.set(d);
          this.deliveryState.set('idle');
          this.buildLineEntries(d);
        },
        error: (err: unknown) => {
          this.deliveryState.set('error');
          this.deliveryError.set(this.messageFrom(err, 'Could not load delivery.'));
        },
      });
  }

  loadDelivery(): void {
    const uid = this.deliveryUidInput().trim();
    if (!uid) { this.deliveryError.set('Choose a delivery.'); return; }
    this.lookupTrigger$.next(uid);
  }

  private buildLineEntries(d: DeliveryDto): void {
    const entries: ReturnLineEntry[] = d.lines.map((line) => {
      const delivered = +(line.qtyDeliveredBase ?? 0);
      const alreadyReturned = +(line.returnedQtyBase ?? 0);
      const returnable = Math.max(0, delivered - alreadyReturned);
      const serials = (line.serials ?? []).filter((s) => !s.returned).map((s) => s.serialNumber);
      return { line, returnable, qtyInput: '', serials, picked: [] };
    });
    this.lineEntries.set(entries);
  }

  /** Ticks or unticks a unit coming back; the quantity follows the ticks. */
  toggleSerial(index: number, serial: string, back: boolean): void {
    this.lineEntries.update((entries) => entries.map((e, i) => {
      if (i !== index) return e;
      const picked = back ? [...e.picked, serial] : e.picked.filter((s) => s !== serial);
      return { ...e, picked, qtyInput: String(picked.length) };
    }));
  }

  /** Base units in one of the line's units; 1 for a base-unit line. */
  factorOf(line: DeliveryLineDto): number {
    const f = Number(line.factorToBase ?? 1);
    return Number.isFinite(f) && f > 0 ? f : 1;
  }

  // ── Validation helpers ─────────────────────────────────────────────────────

  /** Returns an error string if the qty input for this entry is invalid, else null. */
  lineQtyError(entry: ReturnLineEntry): string | null {
    // ngModel on <input type="number"> coerces the bound value to a JS number at runtime, so
    // qtyInput may be a number despite the string type — coerce before string ops (QA e2e finding).
    const raw = String(entry.qtyInput ?? '').trim();
    if (raw === '' || raw === '0') return null; // blank / zero = skip this line
    const n = +raw;
    if (Number.isNaN(n) || n < 0) return 'Must be a positive number.';
    if (n > entry.returnable) return `Max returnable: ${entry.returnable.toFixed(3)}`;
    return null;
  }

  // ── Submit ─────────────────────────────────────────────────────────────────

  submit(): void {
    if (this.saving()) return;

    const d = this.delivery();
    if (!d) { this.formError.set('Load a delivery first.'); return; }

    const date = this.returnDate().trim();
    if (!date) { this.formError.set('Return date is required.'); return; }

    // Validate all line qty inputs
    const entries = this.lineEntries();
    for (const entry of entries) {
      const err = this.lineQtyError(entry);
      if (err) { this.formError.set(`Line ${entry.line.lineNo}: ${err}`); return; }
    }

    // Collect lines with a non-zero qty
    const returnLines = entries
      .filter((e) => {
        const n = +(String(e.qtyInput ?? '').trim() || '0');
        return n > 0;
      })
      .map((e) => ({
        deliveryLineUid: e.line.uid,
        qtyReturned: String(+(String(e.qtyInput ?? '').trim())),
        ...(e.picked.length > 0 ? { serialNumbers: e.picked } : {}),
      }));

    if (returnLines.length === 0) {
      this.formError.set('Enter a return quantity for at least one line.');
      return;
    }

    const request: CreateSalesReturnRequest = {
      deliveryUid: d.uid,
      returnDate: date,
      reason: this.reason().trim() || undefined,
      lines: returnLines,
    };

    this.saving.set(true);
    this.formError.set(null);

    this.soService.createReturn(request).subscribe({
      next: (ret: SalesReturnDto) => {
        this.saving.set(false);
        this.alerts.success('Return created', ret.returnNumber ?? undefined);
        void this.router.navigate(['/admin/sales-returns/uid', ret.uid]);
      },
      error: (err: unknown) => {
        this.formError.set(this.messageFrom(err, 'Could not create return.'));
        this.saving.set(false);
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
