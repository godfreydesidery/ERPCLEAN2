import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged, Subject, switchMap } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { Company } from '../models/company.model';
import {
  CreateGoodsReceiptRequest,
  GoodsReceiptLineRequest,
  PurchaseOrderDto,
  PurchaseOrderLineDto,
} from '../models/purchases.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { PurchasesService } from './purchases.service';
import { PurchaseSettingsService } from './settings/purchase-settings.service';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
/** Statuses a goods receipt can be recorded against (comma-separated for the list endpoint). */
const RECEIVABLE_PO_STATUSES = 'ORDERED,PARTIALLY_RECEIVED';

interface ReceiveLineEntry {
  line: PurchaseOrderLineDto;
  /** User-editable received qty — defaults to outstanding. */
  receivedQty: string;
  /** Whether to include this line in the GR. */
  include: boolean;
  /** Whether the batch/serial details section is expanded for this line. */
  batchExpanded: boolean;
  /** Batch / lot number. */
  lotNumber: string;
  /** Manufacture date (YYYY-MM-DD). */
  manufactureDate: string;
  /** Expiry date (YYYY-MM-DD). */
  expiryDate: string;
  /** Raw textarea content — one serial/IMEI per line. */
  serialNumbersRaw: string;
}

/**
 * Goods Receipt create screen.
 * Can be reached from:
 *  - PO detail "Receive Goods" link (query param: poUid)
 *  - GR list "New Receipt" button (PO picker shown)
 *
 * Flow:
 * 1. Load the PO by uid.
 * 2. Load its lines → show only non-fully-received lines, defaulting receivedQty to outstandingQtyInBase.
 * 3. User edits receivedQty per line, unchecks lines they don't want to receive.
 * 4. Submit CreateGoodsReceiptRequest.
 * 5. 409 over-receipt surfaced inline per-line and in the form error.
 */
@Component({
  selector: 'app-goods-receipt-create',
  imports: [EnumLabelPipe, FormsModule, RouterLink],
  templateUrl: './goods-receipt-create.component.html',
  styleUrl: './goods-receipt-create.component.scss',
})
export class GoodsReceiptCreateComponent {
  private readonly purchasesService = inject(PurchasesService);
  private readonly settingsService = inject(PurchaseSettingsService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  // ── Company context (only for PO picker when no poUid in query) ───────────
  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  // ── PO picker (when arriving without a poUid query param) ─────────────────
  readonly poSearchQ = signal('');
  readonly poResults = signal<PurchaseOrderDto[]>([]);
  readonly selectedPoUid = signal<string | null>(null);
  private readonly poSearch$ = new Subject<string>();

  // ── PO load state ─────────────────────────────────────────────────────────
  readonly po = signal<PurchaseOrderDto | null>(null);
  readonly poState = signal<'idle' | 'loading' | 'error'>('idle');

  // ── Over-receipt tolerance (company purchase setting; hint only, backend still enforces it) ──
  readonly receiptTolerancePct = signal<number | null>(null);
  readonly hasTolerance = computed(() => (this.receiptTolerancePct() ?? 0) > 0);

  // ── Lines ──────────────────────────────────────────────────────────────────
  /** Receive entries — only non-fully-received lines. */
  readonly receiveLines = signal<ReceiveLineEntry[]>([]);
  readonly linesState = signal<'idle' | 'loading' | 'error'>('idle');

  // ── Form ───────────────────────────────────────────────────────────────────
  readonly notes = signal('');
  readonly submitting = signal(false);
  readonly formError = signal<string | null>(null);
  /** Per-line error keyed by lineUid — e.g. over-receipt 409. */
  readonly lineErrors = signal<Record<string, string>>({});

  readonly canReceive = computed(() => this.session.hasPermission('PURCHASE.RECEIVE'));

  readonly hasIncludedLines = computed(() =>
    this.receiveLines().some((e) => e.include),
  );

  constructor() {
    // PO search debounce (for PO picker)
    this.poSearch$
      .pipe(
        debounceTime(300),
        distinctUntilChanged(),
        switchMap((q) => {
          const companyId = this.selectedCompanyId();
          if (!companyId || !q.trim()) { this.poResults.set([]); return []; }
          // PUR-11: one call for exactly the receivable statuses. The server now honours the
          // filter (it used to ignore it, so two calls listed every PO — drafts, closed, void —
          // twice).
          return this.purchasesService.listOrders(companyId, q.trim(), RECEIVABLE_PO_STATUSES, 0, 10);
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: ({ rows }) => this.poResults.set(rows),
        error: () => this.poResults.set([]),
      });

    this.loadCompanies();
    this.loadTolerance();
  }

  private loadCompanies(): void {
    this.companyState.set('loading');
    this.organisationService.current().subscribe({
      next: (org) => {
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.companyState.set('idle');
            if (list.length > 0) {
              this.selectedCompanyId.set(list[0].id);
            }
            // After companies loaded, check for poUid query param
            const poUid = this.route.snapshot.queryParamMap.get('poUid');
            if (poUid) {
              this.loadPoByUid(poUid);
            }
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  // ── PO loading ─────────────────────────────────────────────────────────────

  loadPoByUid(uid: string): void {
    this.poState.set('loading');
    this.po.set(null);
    this.receiveLines.set([]);
    this.lineErrors.set({});
    this.formError.set(null);
    this.purchasesService.getOrderByUid(uid).subscribe({
      next: (p) => {
        this.po.set(p);
        this.poState.set('idle');
        this.loadLines(uid);
      },
      error: () => this.poState.set('error'),
    });
  }

  /** Fetches the active company's over-receipt tolerance so the screen can hint at it; failure is
   *  silent (no hint) — this is informational only and must never block receiving. Mirrors
   *  PurchaseOrderDetailComponent.loadSettings(). */
  private loadTolerance(): void {
    const companyUid = this.session.user()?.activeCompanyUid;
    if (!companyUid) return;
    this.settingsService.getByCompany(companyUid).subscribe({
      next: (s) => this.receiptTolerancePct.set(s.receiptTolerancePct),
      error: () => undefined,
    });
  }

  /** Outstanding × (1 + tolerance/100) — a hint shown per line; null when no tolerance is set.
   *  The backend is the source of truth for what it actually accepts. */
  lineMaxQty(entry: ReceiveLineEntry): string | null {
    const pct = this.receiptTolerancePct();
    if (!pct || pct <= 0) return null;
    const outstanding = this.outstandingInLineUnit(entry.line);
    if (!Number.isFinite(outstanding)) return null;
    return Number((outstanding * (1 + pct / 100)).toFixed(3)).toString();
  }

  // ── Unit helpers (PUR-01 / LBO-05 / LUI-02) ────────────────────────────────
  // The server reads receivedQty in the PO LINE's unit (a crate on a crate line) and converts it
  // with the line's own factor. The PO line DTO carries received/outstanding in BASE units, so they
  // must be converted before they are shown under the line-unit header or prefilled.

  /** Base units per one of the line's unit (orderedQtyInBase ÷ orderedQty); 1 when unknown. */
  lineFactor(line: PurchaseOrderLineDto): number {
    const ordered = Number(line.orderedQty);
    const base = Number(line.orderedQtyInBase);
    return ordered > 0 && base > 0 ? base / ordered : 1;
  }

  isPackLine(line: PurchaseOrderLineDto): boolean {
    return Math.abs(this.lineFactor(line) - 1) > 1e-9;
  }

  /** Outstanding in the line's unit. */
  outstandingInLineUnit(line: PurchaseOrderLineDto): number {
    return this.round(Number(line.outstandingQtyInBase) / this.lineFactor(line));
  }

  /** Previously received, in the line's unit. */
  receivedInLineUnit(line: PurchaseOrderLineDto): number {
    return this.round(Number(line.receivedQtyInBase) / this.lineFactor(line));
  }

  /** The entered receive qty in base units — the "= N base units" preview; null when empty. */
  baseQtyPreview(entry: ReceiveLineEntry): number | null {
    const qty = Number(entry.receivedQty);
    if (!entry.receivedQty.trim() || !Number.isFinite(qty) || qty <= 0) return null;
    return this.round(qty * this.lineFactor(entry.line));
  }

  private round(n: number): number {
    return Number(n.toFixed(6));
  }

  private loadLines(poUid: string): void {
    this.linesState.set('loading');
    this.purchasesService.listOrderLines(poUid).subscribe({
      next: (lines) => {
        // Only include non-fully-received lines
        const entries: ReceiveLineEntry[] = lines
          .filter((l) => !l.fullyReceived)
          .map((l) => ({
            line: l,
            // PUR-01: prefill the outstanding in the LINE's unit (crates on a crate line) — the server
            // reads receivedQty in that unit, so prefilling base units was rejected as over-receipt.
            // Kept a string: the downstream receivedQty.trim() crashes on a number.
            receivedQty:
              l.outstandingQtyInBase === null || l.outstandingQtyInBase === undefined
                ? ''
                : String(this.outstandingInLineUnit(l)),
            include: true,
            batchExpanded: false,
            lotNumber: '',
            manufactureDate: '',
            expiryDate: '',
            serialNumbersRaw: '',
          }));
        this.receiveLines.set(entries);
        this.linesState.set('idle');
      },
      error: () => this.linesState.set('error'),
    });
  }

  // ── PO picker ──────────────────────────────────────────────────────────────

  onPoSearchChange(q: string): void {
    this.poSearchQ.set(q);
    this.selectedPoUid.set(null);
    this.po.set(null);
    this.receiveLines.set([]);
    this.poSearch$.next(q);
  }

  selectPo(p: PurchaseOrderDto): void {
    this.selectedPoUid.set(p.uid);
    this.poResults.set([]);
    this.poSearchQ.set((p.orderNumber ?? 'DRAFT') + ' — ' + p.supplierName);
    this.loadPoByUid(p.uid);
  }

  // ── Line editing ───────────────────────────────────────────────────────────

  updateLineQty(index: number, qty: number | string | null): void {
    // ngModel on type="number" emits a number; keep receivedQty a string (the field type +
    // the downstream .trim()/wire contract expect a string).
    const qtyStr = qty === null || qty === undefined ? '' : String(qty);
    this.receiveLines.update((entries) =>
      entries.map((e, i) => (i === index ? { ...e, receivedQty: qtyStr } : e)),
    );
  }

  toggleLineInclude(index: number, include: boolean): void {
    this.receiveLines.update((entries) =>
      entries.map((e, i) => (i === index ? { ...e, include } : e)),
    );
  }

  toggleBatchExpanded(index: number): void {
    this.receiveLines.update((entries) =>
      entries.map((e, i) => (i === index ? { ...e, batchExpanded: !e.batchExpanded } : e)),
    );
  }

  updateLineBatchField(
    index: number,
    field: 'lotNumber' | 'manufactureDate' | 'expiryDate' | 'serialNumbersRaw',
    value: string,
  ): void {
    this.receiveLines.update((entries) =>
      entries.map((e, i) => (i === index ? { ...e, [field]: value } : e)),
    );
  }

  // ── Submit ─────────────────────────────────────────────────────────────────

  submit(): void {
    const p = this.po();
    if (!p) { this.formError.set('No purchase order selected.'); return; }

    const includedLines = this.receiveLines().filter((e) => e.include);
    if (includedLines.length === 0) {
      this.formError.set('Include at least one line to receive.');
      return;
    }

    // Validate quantities
    let valid = true;
    const errors: Record<string, string> = {};
    for (const entry of includedLines) {
      const qty = Number(entry.receivedQty);
      if (!entry.receivedQty.trim() || isNaN(qty) || qty <= 0) {
        errors[entry.line.uid] = 'Quantity must be greater than zero.';
        valid = false;
      }
    }
    this.lineErrors.set(errors);
    if (!valid) { this.formError.set('Fix the errors above before submitting.'); return; }

    this.submitting.set(true);
    this.formError.set(null);

    const lines: GoodsReceiptLineRequest[] = includedLines.map((e) => {
      const req: GoodsReceiptLineRequest = {
        purchaseOrderLineUid: e.line.uid,
        receivedQty: e.receivedQty.trim(),
      };
      if (e.lotNumber.trim()) req.lotNumber = e.lotNumber.trim();
      if (e.manufactureDate.trim()) req.manufactureDate = e.manufactureDate.trim();
      if (e.expiryDate.trim()) req.expiryDate = e.expiryDate.trim();
      const serials = e.serialNumbersRaw
        .split('\n')
        .map((s) => s.trim())
        .filter((s) => s.length > 0);
      if (serials.length > 0) req.serialNumbers = serials;
      return req;
    });

    const request: CreateGoodsReceiptRequest = {
      purchaseOrderUid: p.uid,
      notes: this.notes().trim() || undefined,
      lines,
    };

    this.purchasesService.createReceipt(request).subscribe({
      next: (gr) => {
        this.submitting.set(false);
        this.alerts.success('Goods receipt recorded', gr.receiptNumber);
        this.router.navigate(['/admin/goods-receipts/uid', gr.uid]);
      },
      error: (err) => {
        this.submitting.set(false);
        // Surface the server's actual (user-safe) reason — it distinguishes over-receipt from an
        // already-received/closed PO etc. A blanket "over-receipt" string mislead the storekeeper
        // ("reduce the quantity") when the PO was simply already fully received.
        this.formError.set(this.messageFrom(err, 'Could not create goods receipt.'));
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
