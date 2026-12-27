import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged, Subject, switchMap } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { SessionStore } from '../../../core/auth/session.store';
import { blobErrorMessage } from '../../../core/api/blob-error';
import { ProductModel } from '../models/product.model';
import {
  AddInvoiceLineRequest,
  AddPaymentRequest,
  FiscalReceiptDto,
  SalesInvoiceDto,
  SalesInvoiceLineDto,
  SalesInvoicePaymentDto,
  SoldSerialDto,
  TenderType,
  UpdateInvoiceLineRequest,
  VoidInvoiceRequest,
} from '../models/sales.model';
import { UnitOfMeasureDto } from '../models/product.model';
import { ProductService } from '../products/product.service';
import { DocumentsService } from '../documents/documents.service';
import { SalesService } from './sales.service';
import { INVALID_AMOUNT_MESSAGE, normaliseAmount, parseAmount } from '../../../shared/money.util';
import {
  ManagerApproval,
  ManagerApprovalDialogComponent,
} from '../../../shared/manager-approval/manager-approval-dialog.component';
import { DISCOUNT_OVERRIDE_PERMISSION, DiscountPolicyService } from './discount-policy.service';
import {
  SerialNumbersComponent,
  parseSerials,
  serialsProblem,
} from '../../../shared/serial-numbers/serial-numbers.component';
import { AppDatePipe } from '../../../shared/app-date.pipe';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { BranchStockComponent } from '../stock/branch-stock.component';
import { BatchContextService } from '../stock/batches/batch-context.service';
import { LineBatchTagsComponent } from '../stock/batches/line-batch-tags.component';
import { LineBatchesComponent } from '../stock/batches/line-batches.component';
import { BatchPick } from '../stock/batches/stock-batch.model';
import { StockBatchService } from '../stock/batches/stock-batch.service';
import {
  EXPIRED_OVERRIDE_PERMISSION,
  ExpiredPrompt,
  expiredRefusal,
  linesNamedIn,
} from './expired-approval';
import { concat, last } from 'rxjs';
import { formatMoney } from '../../../shared/money.util';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';
type LoadState = 'loading' | 'idle' | 'error';

/**
 * Sales invoice detail + actions screen. Route: /admin/sales-invoices/uid/:uid.
 * Header shows status + number + customer/agent + totals.
 * Lines panel: add/remove lines (DRAFT only, SALES.INVOICE.CREATE) — the add-line form takes an
 * optional stated unit price, which prices the line when the catalogue cannot (no price list covers
 * the product in this company), exactly as the quotation and sales-order screens do; override a line's unit
 * price (DRAFT only, SALES.INVOICE.OVERRIDE, FR-SALES-08/BR-SALES-09) — a price >10x or <0.1x
 * the line's list price asks for confirmation before applying (soft fat-finger guard, never
 * a hard block: any positive price is allowed once confirmed); shows a rounding note when
 * requestedQuantity differs from the billed quantity (weighed-goods scale-step rounding).
 * Payments panel: add/remove payments (DRAFT only, SALES.INVOICE.SETTLE).
 * Finalize button: DRAFT + lines exist (SALES.INVOICE.CREATE).
 * Void button: any non-void status (SALES.INVOICE.VOID).
 *
 * All amounts displayed from server DTO fields — do NOT compute client-side.
 */
@Component({
  selector: 'app-sales-invoice-detail',
  imports: [RequiredFieldsDirective, EnumLabelPipe, AppDatePipe, FormsModule, RouterLink, ManagerApprovalDialogComponent, BranchStockComponent, SerialNumbersComponent, LineBatchTagsComponent, LineBatchesComponent],
  templateUrl: './sales-invoice-detail.component.html',
  styleUrl: './sales-invoice-detail.component.scss',
})
export class SalesInvoiceDetailComponent {
  private readonly salesService = inject(SalesService);
  private readonly confirmDialog = inject(ConfirmService);
  private readonly productService = inject(ProductService);
  private readonly documentsService = inject(DocumentsService);
  private readonly discountPolicy = inject(DiscountPolicyService);
  private readonly batchService = inject(StockBatchService);
  private readonly batchContext = inject(BatchContextService);
  private readonly alerts = inject(AlertService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly session = inject(SessionStore);

  /** Route input bound via withComponentInputBinding. */
  readonly uid = input.required<string>();

  // ── Invoice header ─────────────────────────────────────────────────────────
  readonly invoice = signal<SalesInvoiceDto | null>(null);
  readonly invoiceState = signal<LoadState>('loading');

  // ── Lines ──────────────────────────────────────────────────────────────────
  readonly lines = signal<SalesInvoiceLineDto[]>([]);
  readonly linesState = signal<LoadState>('loading');
  readonly rowBusyLineUid = signal<string | null>(null);

  // ── Line price override (FR-SALES-08, BR-SALES-09 — DRAFT only, SALES.INVOICE.OVERRIDE) ────
  readonly overridingLineUid = signal<string | null>(null);
  readonly overridePriceInput = signal('');
  readonly overridePriceSaving = signal(false);
  readonly overridePriceError = signal<string | null>(null);

  // ── Add-line form ──────────────────────────────────────────────────────────
  /** Free-text search query for the product picker. */
  readonly productSearchQ = signal('');
  /** Results from the debounced product search. */
  readonly productResults = signal<ProductModel[]>([]);
  /** The product selected from productResults. */
  readonly selectedProduct = signal<{ uid: string; label: string } | null>(null);
  /** Units available for the selected product's company. */
  readonly lineUnits = signal<UnitOfMeasureDto[]>([]);
  readonly lineUnitsState = signal<'idle' | 'loading' | 'error'>('idle');
  readonly newLineUnitUid = signal('');
  readonly newLineQty = signal('');
  /**
   * The unit price the seller states for this line — the same field the quotation and sales-order
   * screens send. It stands in for a list price ONLY when the catalogue cannot price the product
   * (no price list covers it in this company); it is not a discount box. When a list price exists it
   * wins, and changing it is a permissioned act with its own affordance (the pencil on the line,
   * gated SALES.INVOICE.OVERRIDE). Left blank on every ordinary line.
   */
  readonly newLineUnitPrice = signal('');
  /** The product's price-list price, fetched on product select so the Co. price is visible up front. */
  readonly resolvedPrice = signal<string | null>(null);
  readonly priceState = signal<'idle' | 'loading' | 'ok' | 'missing'>('idle');
  readonly newLineDiscountAmount = signal('');
  readonly newLineDiscountPercent = signal('');
  readonly addingLine = signal(false);
  readonly lineFormError = signal<string | null>(null);

  // ── Manager-authorised discount (K7) ───────────────────────────────────────
  // This screen carries the same ungated discount boxes as the till, and the server applies the
  // same policy to both (a POS sale is built out of these very add-line calls). Until now a
  // wholesale or credit invoice that tripped the ceiling was a dead end here: the refusal appeared
  // with no way forward, and the step-up existed only at the POS screen — so the answer to "the
  // system won't take my discount" was "go and ring it on a till", which is not an answer.
  //
  // The affordance appears only AFTER the server has refused, because this screen cannot know the
  // company's ceiling (the policy endpoint is gated on SALES.SETTINGS.MANAGE, which a salesperson
  // does not hold). Whether to offer it is decided on the refusal's machine-readable code, never on
  // its wording.

  /** True once the server refused an add-line in a way a supervisor could rescue. */
  readonly discountNeedsApproval = signal(false);
  /** Open state of the step-up prompt. */
  readonly approvalPromptOpen = signal(false);
  /** The approving supervisor, once they have signed. Sent with the next add-line attempt. */
  readonly discountAuthorisedByUid = signal<string | null>(null);
  readonly discountAuthorisedByName = signal<string | null>(null);
  /** Seeded permission a supervisor must hold to wave a discount through. */
  protected readonly discountOverridePermission = DISCOUNT_OVERRIDE_PERMISSION;

  /** True when the line being added carries a discount at all — nothing to approve otherwise. */
  readonly newLineHasDiscount = computed(
    () =>
      (parseAmount(this.newLineDiscountAmount()) ?? 0) > 0 ||
      (parseAmount(this.newLineDiscountPercent()) ?? 0) > 0,
  );

  /** Show the "Ask a supervisor" button only where it could actually help. */
  readonly canRequestDiscountApproval = computed(
    () =>
      this.discountNeedsApproval() &&
      this.newLineHasDiscount() &&
      this.discountAuthorisedByUid() === null,
  );

  /** One plain sentence naming what the supervisor is being asked to approve. */
  readonly approvalReason = computed(() => {
    const product = this.selectedProduct()?.label ?? 'this line';
    const amount = this.newLineDiscountAmount().trim();
    const percent = this.newLineDiscountPercent().trim();
    const size = percent ? `${percent}%` : amount ? amount : 'A discount';
    return `A discount of ${size} on ${product} needs a supervisor's approval.`;
  });

  private readonly productSearch$ = new Subject<string>();

  // ── Payments ───────────────────────────────────────────────────────────────
  readonly payments = signal<SalesInvoicePaymentDto[]>([]);
  readonly paymentsState = signal<LoadState>('loading');
  readonly rowBusyPaymentUid = signal<string | null>(null);

  // ── Add-payment form ───────────────────────────────────────────────────────
  readonly newPaymentTender = signal<TenderType>('CASH');
  readonly newPaymentAmount = signal('');
  readonly newPaymentReference = signal('');
  readonly addingPayment = signal(false);
  readonly paymentFormError = signal<string | null>(null);

  // ── Finalise ───────────────────────────────────────────────────────────────
  readonly finalising = signal(false);
  readonly finaliseError = signal<string | null>(null);

  // ── Export sale (ADR-0082 — DRAFT only, SALES.INVOICE.OVERRIDE) ─────────────
  readonly showExportForm = signal(false);
  readonly exportReference = signal('');
  readonly exporting = signal(false);
  readonly exportError = signal<string | null>(null);
  readonly canMarkExport = computed(
    () => this.isDraft() && this.canOverridePrice() && !this.invoice()?.vatReliefKind,
  );

  // ── Void ───────────────────────────────────────────────────────────────────
  readonly showVoidForm = signal(false);
  readonly voidReason = signal('');
  readonly voiding = signal(false);
  readonly voidError = signal<string | null>(null);

  // ── Cancel draft (SAL-13 / LSF-17) ─────────────────────────────────────────

  readonly cancellingDraft = signal(false);

  /** Discards this DRAFT (it has no number and posted nothing), then returns to the list. */
  async cancelDraft(): Promise<void> {
    if (this.cancellingDraft() || !this.isDraft()) return;
    const ok = await this.confirmDialog.confirm({
      title: 'Cancel this draft invoice?',
      message: 'Its lines and any tenders on it are discarded.',
      confirmLabel: 'Cancel draft',
      cancelLabel: 'Keep draft',
      tone: 'danger',
    });
    if (!ok) return;
    this.cancellingDraft.set(true);
    this.salesService.cancelDraft(this.uid()).subscribe({
      next: () => {
        this.cancellingDraft.set(false);
        this.alerts.success('Draft cancelled');
        void this.router.navigate(['/admin/sales-invoices']);
      },
      error: (err) => {
        this.cancellingDraft.set(false);
        this.alerts.error(this.messageFrom(err, 'Could not cancel the draft.'));
      },
    });
  }

  // ── Print PDF ────────────────────────────────────────────────────────────
  readonly printing = signal(false);
  readonly printError = signal<string | null>(null);

  // ── Fiscal receipt (D-6: EFD, ADR-0049) ─────────────────────────────────────
  readonly fiscalReceipt = signal<FiscalReceiptDto | null>(null);
  readonly fiscalReceiptState = signal<LoadState>('idle');
  readonly issuingFiscal = signal(false);

  // ── Permissions ────────────────────────────────────────────────────────────
  readonly canCreate = computed(() => this.session.hasPermission('SALES.INVOICE.CREATE'));
  readonly canSettle = computed(() => this.session.hasPermission('SALES.INVOICE.SETTLE'));
  readonly canVoid = computed(() => this.session.hasPermission('SALES.INVOICE.VOID'));
  readonly canPrint = computed(() => this.session.hasPermission('DOCUMENT.RENDER'));
  readonly canViewFiscal = computed(() => this.session.hasPermission('FISCAL.VIEW'));
  readonly canManageFiscal = computed(() => this.session.hasPermission('FISCAL.MANAGE'));
  readonly canOverridePrice = computed(() => this.session.hasPermission('SALES.INVOICE.OVERRIDE'));

  // ── Derived state ──────────────────────────────────────────────────────────
  readonly isDraft = computed(() => this.invoice()?.status === 'DRAFT');
  readonly isFinalised = computed(() => this.invoice()?.status === 'FINALISED');
  readonly isVoid = computed(() => this.invoice()?.status === 'VOID');
  /**
   * SAL-02 (owner ruling 2026-10-10): voiding a finalised sale that took counter payments refunds
   * them in full — the action is labelled "Void & refund" so nobody voids a paid sale unawares.
   */
  readonly voidRefunds = computed(() => this.isFinalised() && this.payments().length > 0);

  readonly invoiceLabel = computed(() => {
    const inv = this.invoice();
    if (!inv) return '';
    return inv.invoiceNumber ?? 'DRAFT';
  });

  readonly hasLines = computed(() => this.lines().length > 0);

  /** ISSUED is terminal (never re-fiscalised) and VOID is blocked server-side (409) — no button. */
  readonly canShowFiscalIssue = computed(() => {
    const status = this.fiscalReceipt()?.status;
    return this.canManageFiscal() && status !== 'ISSUED' && status !== 'VOID';
  });

  /** A row already exists (any status) → this is a retry, not a first attempt. */
  readonly fiscalIssueLabel = computed(() =>
    this.fiscalReceipt() ? 'Retry EFD receipt' : 'Issue EFD receipt',
  );

  protected readonly fmtMoney = formatMoney;

  /** Running paid total from server-returned payment amounts. */
  readonly totalPaid = computed(() =>
    this.payments()
      .reduce((sum, p) => sum + parseFloat(p.amount || '0'), 0)
      .toFixed(2),
  );

  /** Remaining balance: grossTotal - totalPaid. Server is authoritative; this is display-only. */
  readonly remaining = computed(() => {
    const gross = parseFloat(this.invoice()?.grossTotalAmount || '0');
    const paid = parseFloat(this.totalPaid());
    return (gross - paid).toFixed(2);
  });

  readonly canFinalise = computed(() =>
    this.isDraft() && this.hasLines() && this.canCreate(),
  );

  /** The line's VAT rate is a fraction (0.18); show it as a percentage ("18"). */
  vatPercent(rate: string | number | null | undefined): string {
    const pct = Number(rate ?? 0) * 100;
    return Number.isFinite(pct) ? String(Number(pct.toFixed(4))) : '0';
  }

  constructor() {
    // Debounced product search for the line picker.
    this.productSearch$
      .pipe(
        debounceTime(300),
        distinctUntilChanged(),
        switchMap((q) => {
          const companyId = this.invoice()?.companyId;
          if (!companyId || !q.trim()) {
            this.productResults.set([]);
            return [];
          }
          return this.productService.list(companyId, q.trim(), 0, 10);
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: ({ rows }) => this.productResults.set(rows.filter((r) => r.status !== 'ARCHIVED')),
        error: () => this.productResults.set([]),
      });

    queueMicrotask(() => this.init());
  }

  private init(): void {
    this.loadInvoice();
    this.loadLines();
    this.loadPayments();
  }

  // ── Invoice ────────────────────────────────────────────────────────────────

  private loadInvoice(): void {
    this.invoiceState.set('loading');
    this.salesService.getByUid(this.uid()).subscribe({
      next: (inv) => {
        this.invoice.set(inv);
        this.invoiceState.set('idle');
        if (inv.status === 'FINALISED' && this.canViewFiscal()) this.loadFiscalReceipt();
      },
      error: () => this.invoiceState.set('error'),
    });
  }

  private refetchInvoice(): void {
    this.salesService.getByUid(this.uid()).subscribe({
      next: (inv) => this.invoice.set(inv),
      error: () => undefined,
    });
  }

  // ── Lines ──────────────────────────────────────────────────────────────────

  loadLines(): void {
    this.linesState.set('loading');
    this.salesService.listLines(this.uid()).subscribe({
      next: (rows) => {
        this.lines.set(rows);
        this.linesState.set('idle');
        this.probeBatchRules();
      },
      error: () => this.linesState.set('error'),
    });
  }

  /** SAL-28: the price hint follows the chosen unit (a carton is not priced per bottle). */
  onLineUnitChange(unitUid: string): void {
    this.newLineUnitUid.set(unitUid);
    const product = this.selectedProduct();
    if (product) this.fetchLinePrice(product.uid);
  }

  private loadUnitsForProduct(productUid: string): void {
    this.lineUnits.set([]);
    this.newLineUnitUid.set('');
    this.lineUnitsState.set('loading');
    this.productService.listProductUnits(productUid).subscribe({
      next: (units) => {
        this.lineUnits.set(units);
        this.lineUnitsState.set('idle');
        // Default-select the first returned unit (the base unit).
        if (units.length > 0) this.newLineUnitUid.set(units[0].uid);
      },
      error: () => this.lineUnitsState.set('error'),
    });
  }

  onProductSearchChange(q: string): void {
    this.productSearchQ.set(q);
    this.selectedProduct.set(null);
    this.newLineUnitUid.set('');
    this.lineUnits.set([]);
    this.resolvedPrice.set(null);
    this.priceState.set('idle');
    this.productSearch$.next(q);
    this.clearDiscountApproval();
  }

  selectProduct(product: ProductModel): void {
    this.selectedProduct.set({ uid: product.uid, label: `${product.code} — ${product.name}` });
    this.productResults.set([]);
    this.productSearchQ.set(`${product.code} — ${product.name}`);
    this.loadUnitsForProduct(product.uid);
    this.fetchLinePrice(product.uid);
    this.clearDiscountApproval();
  }

  /**
   * Fetch the product's price-list price for this company so the salesperson learns BEFORE pressing
   * Add Line whether the catalogue can price this product — the UAT's complaint was finding out only
   * from a refusal. An indicator, never the decision: the server re-resolves the price and stays
   * authoritative. Gated PRODUCT.VIEW, the same permission the picker above already needs.
   */
  private fetchLinePrice(productUid: string): void {
    const inv = this.invoice();
    this.priceState.set('loading');
    this.resolvedPrice.set(null);
    // SAL-28: ask the server what THIS line will be charged — in the selected unit, for this
    // invoice's customer and currency (the same resolution addLine applies). The first price row
    // used to be shown, which quoted the per-bottle price against a carton or another list's price.
    const unitUid = this.newLineUnitUid() || undefined;
    this.productService.resolveUnitPrices({
      productUids: [productUid],
      unitUid,
      customerUid: inv?.customerUid || undefined,
      currency: inv?.currency || undefined,
    }).subscribe({
      next: (rows) => {
        // Ignore a late answer for a product or unit the user has since moved away from.
        if (this.selectedProduct()?.uid !== productUid
            || (this.newLineUnitUid() || undefined) !== unitUid) {
          return;
        }
        const row = rows.find((r) => r.productUid === productUid);
        const amount = row?.amount != null ? String(row.amount) : null;
        this.resolvedPrice.set(amount);
        this.priceState.set(amount != null ? 'ok' : 'missing');
      },
      // A failed lookup is not evidence that no price exists — say nothing rather than claim there
      // is none. The user can still state a price, and the server has the last word either way.
      error: () => { this.resolvedPrice.set(null); this.priceState.set('idle'); },
    });
  }

  /**
   * Called whenever the quantity, the stated unit price, or either discount box changes.
   *
   * A supervisor approved a specific discount on a specific line. Letting that approval survive an
   * edit would mean a signature given for 10% off silently covering 60% off — so any change to what
   * was approved throws the approval away and the salesperson must ask again. The stated price
   * counts: the ceiling is judged against the line's value, so re-pricing the line changes the very
   * figure that was signed for.
   */
  clearDiscountApproval(): void {
    if (this.discountAuthorisedByUid() !== null) {
      this.discountAuthorisedByUid.set(null);
      this.discountAuthorisedByName.set(null);
    }
  }

  addLine(expiredAuthorisedByUid?: string): void {
    const selected = this.selectedProduct();
    const unitUid = this.newLineUnitUid();
    const qty = this.newLineQty().trim();

    if (!selected) {
      this.lineFormError.set('Select a product.');
      return;
    }
    if (!unitUid) {
      this.lineFormError.set('Select a unit.');
      return;
    }
    if (!qty || isNaN(Number(qty)) || Number(qty) <= 0) {
      this.lineFormError.set('Enter a valid quantity greater than zero.');
      return;
    }

    // A stated price is optional, but a zero or negative one is not a price. The server refuses it
    // outright (@Positive), and a zero is worse than a refusal: it gives the goods away and, reading
    // as equal to the resolved price, would slip past the override gate unmarked. Catch it here so
    // the answer names the way out instead of arriving as a bare rejection.
    // LUI-04: "1,800" is a price, not an error — normalise grouped input before checking it.
    const priceNorm = normaliseAmount(this.newLineUnitPrice());
    const price = priceNorm ?? '';
    if (priceNorm === null || (price && Number(price) <= 0)) {
      this.lineFormError.set(
        'Enter a unit price greater than zero, or leave it blank to use the catalogue price.',
      );
      return;
    }

    const discountAmount = normaliseAmount(this.newLineDiscountAmount());
    if (discountAmount === null) {
      this.lineFormError.set(INVALID_AMOUNT_MESSAGE);
      return;
    }

    this.addingLine.set(true);
    this.lineFormError.set(null);

    const request: AddInvoiceLineRequest = {
      productUid: selected.uid,
      unitUid,
      quantity: qty,
      // Omitted unless typed: an absent field means "price it from the catalogue", which is what
      // every ordinary line wants.
      unitPriceOverride: price || undefined,
      lineDiscountAmount: discountAmount || undefined,
      lineDiscountPercent: this.newLineDiscountPercent().trim() || undefined,
      // K7: only ever sent when a supervisor actually signed for THIS discount. The server
      // re-resolves the uid and requires that user to be active and to genuinely hold the override
      // in this invoice's company, so sending it is a pointer to an approval, never the approval.
      discountAuthorisedByUid: this.discountAuthorisedByUid() ?? undefined,
      expiredAuthorisedByUid,
    };

    this.salesService.addLine(this.uid(), request).subscribe({
      next: () => {
        this.selectedProduct.set(null);
        this.productSearchQ.set('');
        this.productResults.set([]);
        this.newLineUnitUid.set('');
        this.newLineQty.set('');
        this.newLineUnitPrice.set('');
        this.resolvedPrice.set(null);
        this.priceState.set('idle');
        this.newLineDiscountAmount.set('');
        this.newLineDiscountPercent.set('');
        this.discountNeedsApproval.set(false);
        this.discountAuthorisedByUid.set(null);
        this.discountAuthorisedByName.set(null);
        this.addingLine.set(false);
        this.alerts.success('Line added');
        this.loadLines();
        this.refetchInvoice();
      },
      error: (err) => {
        this.lineFormError.set(this.messageFrom(err, 'Could not add line.'));
        if (this.askExpiredApproval(err, (by) => this.addLine(by))) {
          this.addingLine.set(false);
          return;
        }
        // Offer the step-up when the server's refusal is one a supervisor could sign off. Decided on
        // the refusal's machine-readable code where the endpoint sends one, and otherwise on the
        // HTTP status — never on the message text, which is written for the human and gets reworded.
        // A rejected approval clears the stale authoriser so the next attempt asks again rather than
        // resending a signature the server has already turned down.
        if (this.discountPolicy.approvalMayRescue(err)) {
          this.discountAuthorisedByUid.set(null);
          this.discountAuthorisedByName.set(null);
          this.discountNeedsApproval.set(true);
        }
        this.addingLine.set(false);
      },
    });
  }

  // ── Manager-authorised discount (K7) ───────────────────────────────────────

  requestDiscountApproval(): void {
    this.approvalPromptOpen.set(true);
  }

  cancelDiscountApproval(): void {
    this.approvalPromptOpen.set(false);
  }

  /**
   * A supervisor signed. Stamp the approval on the pending line and send it straight away — making
   * them press "Add Line" again after a manager has already walked over and typed their password is
   * one step too many at a counter with a customer waiting.
   */
  onDiscountApprovalGranted(approval: ManagerApproval): void {
    this.discountAuthorisedByUid.set(approval.authoriserUid);
    this.discountAuthorisedByName.set(approval.authoriserName);
    this.approvalPromptOpen.set(false);
    this.lineFormError.set(null);
    this.addLine();
  }

  // ── Edit a draft line (SAL-12) ──────────────────────────────────────────────

  readonly editingLineUid = signal<string | null>(null);
  readonly editQty = signal('');
  /** A plain number is an amount off the line; a trailing % makes it a percentage. */
  readonly editDiscount = signal('');
  readonly editLineSaving = signal(false);
  readonly editLineError = signal<string | null>(null);

  startEditLine(line: SalesInvoiceLineDto): void {
    this.editingLineUid.set(line.uid);
    this.editQty.set(String(line.requestedQuantity ?? line.quantity ?? ''));
    this.editDiscount.set(
      line.lineDiscountAmount ? String(line.lineDiscountAmount)
        : line.lineDiscountPercent ? `${line.lineDiscountPercent}%` : '',
    );
    this.editLineError.set(null);
  }

  cancelEditLine(): void {
    this.editingLineUid.set(null);
    this.editLineError.set(null);
  }

  saveEditLine(line: SalesInvoiceLineDto, expiredAuthorisedByUid?: string): void {
    if (this.editLineSaving()) return;
    const qty = this.editQty().trim().replace(/,/g, '');
    if (!qty || !(Number(qty) > 0)) {
      this.editLineError.set('Enter a quantity greater than zero.');
      return;
    }
    const request: UpdateInvoiceLineRequest = { quantity: qty };
    const disc = this.editDiscount().trim().replace(/,/g, '');
    if (disc) {
      const isPercent = disc.endsWith('%');
      const value = isPercent ? disc.slice(0, -1).trim() : disc;
      if (!(Number(value) >= 0) || value === '') {
        this.editLineError.set('Enter the discount as an amount, or a percentage such as 10%.');
        return;
      }
      if (Number(value) > 0) {
        if (isPercent) request.lineDiscountPercent = value;
        else request.lineDiscountAmount = value;
      }
    }
    if (expiredAuthorisedByUid) request.expiredAuthorisedByUid = expiredAuthorisedByUid;
    this.editLineSaving.set(true);
    this.editLineError.set(null);
    this.salesService.updateLine(this.uid(), line.uid, request).subscribe({
      next: () => {
        this.editLineSaving.set(false);
        this.editingLineUid.set(null);
        this.alerts.success('Line updated');
        this.loadLines();
        this.refetchInvoice();
      },
      error: (err) => {
        this.editLineSaving.set(false);
        this.editLineError.set(this.messageFrom(err, 'Could not update the line.'));
        this.askExpiredApproval(err, (by) => this.saveEditLine(line, by));
      },
    });
  }

  // ── Batches and expired stock (ADR-0083) ───────────────────────────────────

  private readonly expiredAction = signal<'APPROVE' | 'BLOCK' | null>(null);
  readonly allowBatchChoice = signal(false);
  private batchRulesAsked = false;
  readonly batchLine = signal<{ uid: string; productUid: string } | null>(null);
  readonly batchSaving = signal(false);
  readonly batchError = signal<string | null>(null);
  readonly expiredPrompt = signal<ExpiredPrompt | null>(null);
  protected readonly expiredPermission = EXPIRED_OVERRIDE_PERMISSION;

  /** The company rules travel with the choices of any product, so ask once with the first line. */
  private probeBatchRules(): void {
    const line = this.lines()[0];
    if (this.batchRulesAsked || !line || !this.isDraft() || !this.canCreate()) return;
    this.batchRulesAsked = true;
    this.productUidOf(line, (productUid) =>
      this.batchService.choices(productUid).subscribe({
        next: (c) => {
          this.allowBatchChoice.set(c.allowChoice);
          this.expiredAction.set(c.expiredAction);
        },
        error: () => undefined,
      }),
    );
  }

  private productUidOf(line: SalesInvoiceLineDto, then: (productUid: string) => void): void {
    const companyId = this.invoice()?.companyId;
    if (!companyId) {
      this.batchRulesAsked = false;
      return;
    }
    this.batchContext.productUid(companyId, line.productCode, line.productId).subscribe({
      next: (uid) => {
        if (uid) then(uid);
      },
      error: () => undefined,
    });
  }

  startBatches(line: SalesInvoiceLineDto): void {
    this.batchError.set(null);
    this.productUidOf(line, (productUid) => this.batchLine.set({ uid: line.uid, productUid }));
  }

  cancelBatches(): void {
    this.batchLine.set(null);
    this.batchError.set(null);
  }

  saveBatches(line: SalesInvoiceLineDto, batches: BatchPick[], expiredAuthorisedByUid?: string): void {
    if (this.batchSaving()) return;
    this.batchSaving.set(true);
    this.batchError.set(null);
    this.salesService
      .setLineBatches(this.uid(), line.uid, { batches, expiredAuthorisedByUid })
      .subscribe({
        next: () => {
          this.batchSaving.set(false);
          this.batchLine.set(null);
          this.alerts.success('Batches saved');
          this.loadLines();
          this.refetchInvoice();
        },
        error: (err) => {
          this.batchSaving.set(false);
          this.batchError.set(this.messageFrom(err, 'Could not save the batches.'));
          this.askExpiredApproval(err, (by) => this.saveBatches(line, batches, by));
        },
      });
  }

  private askExpiredApproval(err: unknown, retry: (authoriserUid: string) => void): boolean {
    const message = expiredRefusal(err);
    if (message === null || this.expiredAction() === 'BLOCK') return false;
    this.expiredPrompt.set({ message, retry });
    return true;
  }

  onExpiredApproved(approval: ManagerApproval): void {
    const prompt = this.expiredPrompt();
    this.expiredPrompt.set(null);
    prompt?.retry(approval.authoriserUid);
  }

  /** Finalise takes no body: the approval goes on the refused lines, then finalise is sent again. */
  private finaliseApproved(message: string, authoriserUid: string): void {
    const updates = linesNamedIn(message, this.lines()).map((line) =>
      this.salesService.setLineBatches(this.uid(), line.uid, {
        batches: this.allowBatchChoice()
          ? (line.batches ?? []).map((b) => ({ lotNumber: b.lotNumber, quantity: String(b.quantity) }))
          : [],
        expiredAuthorisedByUid: authoriserUid,
      }),
    );
    this.finalising.set(true);
    this.finaliseError.set(null);
    concat(...updates)
      .pipe(last())
      .subscribe({
        next: () => {
          this.finalising.set(false);
          this.loadLines();
          this.sendFinalise(false);
        },
        error: (err) => {
          this.finalising.set(false);
          this.finaliseError.set(this.messageFrom(err, 'Could not finalise invoice.'));
        },
      });
  }

  // ── IMEI / serial numbers of a draft line (ADR-0078) ───────────────────────

  readonly serialsLineUid = signal<string | null>(null);
  readonly serialsText = signal('');
  readonly serialsSaving = signal(false);
  readonly serialsError = signal<string | null>(null);

  /** Units on the line as sold, without those that came back. */
  liveSerials(line: SalesInvoiceLineDto): SoldSerialDto[] {
    return (line.serials ?? []).filter((s) => !s.returned);
  }

  unitsOn(line: SalesInvoiceLineDto): number {
    return Number(line.qtyInBase);
  }

  startSerials(line: SalesInvoiceLineDto): void {
    this.serialsLineUid.set(line.uid);
    this.serialsText.set((line.serials ?? []).map((s) => s.serialNumber).join('\n'));
    this.serialsError.set(null);
  }

  cancelSerials(): void {
    this.serialsLineUid.set(null);
    this.serialsError.set(null);
  }

  saveSerials(line: SalesInvoiceLineDto): void {
    if (this.serialsSaving()) return;
    const serials = parseSerials(this.serialsText());
    const problem = serials.length === 0 ? null
      : serialsProblem(line.productName, this.unitsOn(line), serials);
    if (problem) { this.serialsError.set(problem); return; }
    this.serialsSaving.set(true);
    this.serialsError.set(null);
    this.salesService.setLineSerials(this.uid(), line.uid, serials).subscribe({
      next: () => {
        this.serialsSaving.set(false);
        this.serialsLineUid.set(null);
        this.alerts.success('IMEI / serial numbers saved');
        this.loadLines();
      },
      error: (err) => {
        this.serialsSaving.set(false);
        this.serialsError.set(this.messageFrom(err, 'Could not save the numbers.'));
      },
    });
  }

  removeLine(line: SalesInvoiceLineDto): void {
    if (this.rowBusyLineUid() !== null) return;
    this.rowBusyLineUid.set(line.uid);
    this.salesService.removeLine(this.uid(), line.uid).subscribe({
      next: () => {
        this.rowBusyLineUid.set(null);
        this.alerts.success('Line removed');
        this.loadLines();
        this.refetchInvoice();
      },
      error: () => this.rowBusyLineUid.set(null),
    });
  }

  // ── Line price override (FR-SALES-08, BR-SALES-09) ──────────────────────────

  startOverridePrice(line: SalesInvoiceLineDto): void {
    this.overridingLineUid.set(line.uid);
    this.overridePriceInput.set(line.unitPriceAmount);
    this.overridePriceError.set(null);
  }

  cancelOverridePrice(): void {
    this.overridingLineUid.set(null);
    this.overridePriceError.set(null);
  }

  async saveOverridePrice(line: SalesInvoiceLineDto): Promise<void> {
    const entered = normaliseAmount(this.overridePriceInput()) ?? '';
    const price = Number(entered);
    if (!entered || Number.isNaN(price) || price <= 0) {
      this.overridePriceError.set('Enter a valid unit price greater than zero.');
      return;
    }

    // Soft fat-finger guard (persona re-test, Sabina): never blocks a manager override — any
    // positive price is allowed — but a price wildly off the list price needs a confirm click.
    // Cancelling leaves the editor open with the entered value untouched.
    if (!(await this.confirmIfFarFromListPrice(line, price))) return;

    if (this.overridePriceSaving()) return;
    this.overridePriceSaving.set(true);
    this.overridePriceError.set(null);

    this.salesService.overrideLinePrice(this.uid(), line.uid, price).subscribe({
      next: (updated) => {
        this.overridePriceSaving.set(false);
        this.overridingLineUid.set(null);
        this.lines.update((rows) => rows.map((r) => (r.uid === updated.uid ? updated : r)));
        this.alerts.success('Line price overridden');
        this.refetchInvoice();
      },
      error: (err) => {
        this.overridePriceError.set(this.messageFrom(err, 'Could not override the price.'));
        this.overridePriceSaving.set(false);
      },
    });
  }

  /**
   * True when no confirmation is needed (list price unknown/zero, or the entered price is within
   * ~0.1x–10x of it) or the user confirmed a wildly-off price; false when they cancelled — the
   * caller must not proceed. Uses the app's confirmation dialog (ConfirmService).
   */
  private async confirmIfFarFromListPrice(line: SalesInvoiceLineDto, price: number): Promise<boolean> {
    const listPrice = Number(line.listPriceAmount);
    if (!(listPrice > 0)) return true;
    const ratio = price / listPrice;
    if (ratio <= 10 && ratio >= 0.1) return true;
    const multiple = ratio >= 10 ? Math.round(ratio) : Math.round(ratio * 100) / 100;
    return this.confirmDialog.confirm({
      title: 'Apply this price?',
      message: `It is about ${multiple}× the list price (${line.listPriceAmount}).`,
      confirmLabel: 'Apply anyway',
      tone: 'danger',
    });
  }

  /**
   * True when the caller entered a different quantity than what was billed — a weighed-goods
   * scale-step rounding event (FR-SALES-08). requestedQuantity is set on every add/update-line
   * call, so compare numerically (it may be null only for lines predating the field).
   */
  quantityWasRounded(line: SalesInvoiceLineDto): boolean {
    return line.requestedQuantity != null && Number(line.requestedQuantity) !== Number(line.quantity);
  }

  // ── Payments ───────────────────────────────────────────────────────────────

  loadPayments(): void {
    this.paymentsState.set('loading');
    this.salesService.listPayments(this.uid()).subscribe({
      next: (rows) => {
        this.payments.set(rows);
        this.paymentsState.set('idle');
      },
      error: () => this.paymentsState.set('error'),
    });
  }

  addPayment(): void {
    // LUI-04: accept "68,300" — it used to be refused, or silently read as 0 elsewhere.
    const amount = normaliseAmount(this.newPaymentAmount()) ?? '';
    const currency = this.invoice()?.currency ?? 'TZS';

    if (!amount || isNaN(Number(amount)) || Number(amount) <= 0) {
      this.paymentFormError.set('Enter a valid amount greater than zero.');
      return;
    }

    this.addingPayment.set(true);
    this.paymentFormError.set(null);

    const request: AddPaymentRequest = {
      tenderType: this.newPaymentTender(),
      amount,
      currency,
      reference: this.newPaymentReference().trim() || undefined,
    };

    this.salesService.addPayment(this.uid(), request).subscribe({
      next: () => {
        this.newPaymentTender.set('CASH');
        this.newPaymentAmount.set('');
        this.newPaymentReference.set('');
        this.addingPayment.set(false);
        this.alerts.success('Payment recorded');
        this.loadPayments();
        this.refetchInvoice();
      },
      error: (err) => {
        this.paymentFormError.set(this.messageFrom(err, 'Could not record payment.'));
        this.addingPayment.set(false);
      },
    });
  }

  async removePayment(payment: SalesInvoicePaymentDto): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: 'Remove this payment?',
      message: 'The payment is taken off the invoice and the amount due is recalculated.',
      confirmLabel: 'Remove payment',
      tone: 'danger',
    });
    if (!ok) return;
    if (this.rowBusyPaymentUid() !== null) return;
    this.rowBusyPaymentUid.set(payment.uid);
    this.salesService.removePayment(this.uid(), payment.uid).subscribe({
      next: () => {
        this.rowBusyPaymentUid.set(null);
        this.alerts.success('Payment removed');
        this.loadPayments();
        this.refetchInvoice();
      },
      error: () => this.rowBusyPaymentUid.set(null),
    });
  }

  // ── Finalise ───────────────────────────────────────────────────────────────

  async finalise(): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: this.invoice()?.invoiceNumber
        ? `Finalise invoice ${this.invoice()!.invoiceNumber}?`
        : 'Finalise this invoice?',
      message: 'Once finalised it is posted and can no longer be edited.',
      confirmLabel: 'Finalise',
      tone: 'danger',
    });
    if (!ok) return;
    this.sendFinalise(true);
  }

  // ── Offers (ADR-0086) ──────────────────────────────────────────────────────

  readonly refreshingOffers = signal(false);
  /** Set when finalise was refused as a conflict: offer prices may have changed since. */
  readonly finaliseConflict = signal(false);
  readonly canRefreshOffers = computed(
    () =>
      this.isDraft() &&
      this.canCreate() &&
      (this.finaliseConflict() || this.lines().some((l) => !!l.promotionId)),
  );

  refreshOffers(): void {
    if (this.refreshingOffers()) return;
    this.refreshingOffers.set(true);
    this.salesService.refreshOffers(this.uid()).subscribe({
      next: () => {
        this.refreshingOffers.set(false);
        this.finaliseError.set(null);
        this.finaliseConflict.set(false);
        this.alerts.success('Offer prices updated', 'Check the new total.');
        this.loadLines();
        this.refetchInvoice();
      },
      error: () => this.refreshingOffers.set(false),
    });
  }

  private sendFinalise(mayAskApproval: boolean): void {
    if (this.finalising()) return;
    this.finalising.set(true);
    this.finaliseError.set(null);
    this.finaliseConflict.set(false);
    this.salesService.finalise(this.uid()).subscribe({
      next: () => {
        this.finalising.set(false);
        this.alerts.success('Invoice finalised');
        this.loadLines();   // the batches are fixed now (ADR-0083)
        this.loadInvoice();
      },
      error: (err) => {
        this.finaliseError.set(this.messageFrom(err, 'Could not finalise invoice.'));
        this.finalising.set(false);
        this.finaliseConflict.set((err as { status?: number })?.status === 409);
        if (mayAskApproval) {
          const message = expiredRefusal(err) ?? '';
          this.askExpiredApproval(err, (by) => this.finaliseApproved(message, by));
        }
      },
    });
  }

  // ── Void ───────────────────────────────────────────────────────────────────

  toggleExportForm(): void {
    this.showExportForm.update((v) => !v);
    this.exportError.set(null);
    this.exportReference.set('');
  }

  submitExport(): void {
    const reference = this.exportReference().trim();
    if (!reference) {
      this.exportError.set('Enter the export document number.');
      return;
    }
    if (this.exporting()) return;
    this.exporting.set(true);
    this.exportError.set(null);
    this.salesService.markExport(this.uid(), reference).subscribe({
      next: () => {
        this.exporting.set(false);
        this.showExportForm.set(false);
        this.alerts.success('Marked as an export', 'VAT was taken off this invoice.');
        this.loadInvoice();
        this.loadLines();
      },
      error: (err) => {
        this.exportError.set(this.messageFrom(err, 'Could not mark the invoice as an export.'));
        this.exporting.set(false);
      },
    });
  }

  toggleVoidForm(): void {
    this.showVoidForm.update((v) => !v);
    this.voidError.set(null);
    this.voidReason.set('');
  }

  submitVoid(): void {
    const reason = this.voidReason().trim();
    if (!reason) {
      this.voidError.set('A void reason is required.');
      return;
    }
    if (this.voiding()) return;
    this.voiding.set(true);
    this.voidError.set(null);

    const request: VoidInvoiceRequest = { reason };
    this.salesService.void(this.uid(), request).subscribe({
      next: () => {
        this.voiding.set(false);
        this.showVoidForm.set(false);
        this.alerts.success('Invoice voided');
        this.loadInvoice();
      },
      error: (err) => {
        this.voidError.set(this.messageFrom(err, 'Could not void invoice.'));
        this.voiding.set(false);
      },
    });
  }

  // ── Print PDF ────────────────────────────────────────────────────────────

  /**
   * Render the invoice as a PDF and trigger a browser download.
   * Mirrors the documents-module pattern (DocumentsService.renderBlob →
   * triggerBlobDownload). Hidden for DRAFT invoices in the template — the backend
   * only renders FINALISED or VOID invoices (an unfinalised invoice has no
   * numbers to hand over).
   */
  printPdf(): void {
    if (this.printing()) return;
    this.printing.set(true);
    this.printError.set(null);
    this.documentsService
      .renderBlob('INVOICE', this.uid())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (blob) => {
          this.printing.set(false);
          const name = `invoice-${this.invoice()?.invoiceNumber ?? this.uid()}.pdf`;
          triggerBlobDownload(blob, name);
        },
        error: (err) => {
          this.printing.set(false);
          // The error body is a Blob (responseType: 'blob'), so read the friendly server message
          // out of it; falls back to a generic line if it isn't a JSON error envelope.
          void blobErrorMessage(err, 'Could not generate the PDF.').then((m) => this.printError.set(m));
        },
      });
  }

  // ── Fiscal receipt (D-6: EFD, ADR-0049) ─────────────────────────────────────

  /** Loads the invoice's fiscal receipt; absence (backend 404) resolves to `null`, not an error. */
  loadFiscalReceipt(): void {
    this.fiscalReceiptState.set('loading');
    this.salesService.getFiscalReceipt(this.uid()).subscribe({
      next: (receipt) => {
        this.fiscalReceipt.set(receipt);
        this.fiscalReceiptState.set('idle');
      },
      error: () => this.fiscalReceiptState.set('error'),
    });
  }

  /**
   * Issue or retry the invoice's fiscal receipt — a single idempotent endpoint (ADR-0049 §4):
   * no prior row issues one, a FAILED/NOT_CONFIGURED/PENDING row retries in place, an ISSUED
   * row is a no-op that just re-returns itself.
   */
  async issueFiscalReceipt(): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: 'Issue the fiscal receipt?',
      message: 'The invoice is sent for fiscalisation. An issued receipt is a legal record and cannot be withdrawn.',
      confirmLabel: 'Issue receipt',
      tone: 'danger',
    });
    if (!ok) return;
    if (this.issuingFiscal()) return;
    this.issuingFiscal.set(true);
    this.salesService.issueFiscalReceipt(this.uid()).subscribe({
      next: (receipt) => {
        this.fiscalReceipt.set(receipt);
        this.fiscalReceiptState.set('idle');
        this.issuingFiscal.set(false);
        // The endpoint returns 200 for every outcome — only ISSUED is a success. FAILED /
        // NOT_CONFIGURED (and any non-issued state) did not produce a receipt, so surface them as an
        // error the user must acknowledge, not an auto-dismissing green toast.
        const message = this.fiscalOutcomeMessage(receipt);
        if (receipt.status === 'ISSUED') {
          this.alerts.success(message);
        } else {
          this.alerts.error(message);
        }
      },
      error: (err) => {
        this.issuingFiscal.set(false);
        this.alerts.error('Could not issue the fiscal receipt.', this.messageFrom(err, ''));
      },
    });
  }

  /** Friendly, non-technical echo of the outcome status — surfaced via the alert service. */
  private fiscalOutcomeMessage(receipt: FiscalReceiptDto): string {
    switch (receipt.status) {
      case 'ISSUED':
        return `Fiscal receipt issued — number ${receipt.fiscalNumber}`;
      case 'NOT_CONFIGURED':
        return 'No EFD device is configured for this company yet.';
      case 'FAILED':
        return receipt.errorDetail ?? 'The fiscal receipt attempt failed. You can retry.';
      default:
        return 'Fiscal receipt status updated.';
    }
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

/** Create an object URL for a blob and click a synthetic anchor to download it. */
function triggerBlobDownload(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = filename;
  anchor.click();
  URL.revokeObjectURL(url);
}
