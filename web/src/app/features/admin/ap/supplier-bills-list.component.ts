import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Subject, switchMap } from 'rxjs';
import { debounceTime, distinctUntilChanged } from 'rxjs';
import { PageMeta } from '../../../core/api/api-response.model';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { blobErrorMessage } from '../../../core/api/blob-error';
import { DocumentsService } from '../documents/documents.service';
import { Company } from '../models/company.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { SupplierModel } from '../models/party.model';
import { SupplierService } from '../parties/supplier.service';
import {
  SupplierBillDto,
  RaiseDebitNoteRequest,
} from './models/ap.model';
import { ApService } from './ap.service';
import { BillComparisonBadgeComponent } from './bill-comparison-badge.component';
import { DirectReceiptRatificationComponent } from './direct-receipt-ratification.component';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';
import { formatMoney } from '../../../shared/money.util';
import { todayLocal } from '../../../shared/date.util';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { EmptyListComponent } from '../../../shared/empty-list/empty-list.component';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';
const DEFAULT_SIZE = 20;

interface LoadTrigger {
  companyId: string;
  supplierUid: string;
  status: string;
  uncomparedOnly: boolean;
  page: number;
}

/**
 * Paged list of supplier bills.
 * Company + supplier + status filter; debit-note action gated AP.DEBITNOTE.
 * Row navigation to bill detail (AP.BILL.MATCH / AP.PAYMENT.RUN) and enter bill.
 * Gated AP.VIEW.
 *
 * <p>The "Checked" column and its filter exist because a bill can be MATCHED, posted and payable
 * without anybody having compared it to an order or a delivery (UAT 2026-08-12). Both are read-only:
 * they change nothing about when a bill matches, holds, posts or pays — they only make the bills
 * nobody checked findable at period end instead of stumbled upon.
 */
@Component({
  selector: 'app-supplier-bills-list',
  imports: [RequiredFieldsDirective, AppDatePipe, EmptyListComponent, EnumLabelPipe, 
    FormsModule,
    RouterLink,
    PaginatorComponent,
    DirectReceiptRatificationComponent,
    BillComparisonBadgeComponent,
  ],
  templateUrl: './supplier-bills-list.component.html',
  styleUrl: './supplier-bills-list.component.scss',
})
export class SupplierBillsListComponent {
  private readonly apService = inject(ApService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly supplierService = inject(SupplierService);
  private readonly alerts = inject(AlertService);
  private readonly documentsService = inject(DocumentsService);
  protected readonly session = inject(SessionStore);

  // ── Company context ────────────────────────────────────────────────────────
  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  // ── List state ─────────────────────────────────────────────────────────────
  readonly rows = signal<SupplierBillDto[]>([]);
  readonly meta = signal<PageMeta>({ page: 0, size: DEFAULT_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('idle');
  readonly currentPage = signal(0);

  // ── Filters ────────────────────────────────────────────────────────────────
  readonly statusFilter = signal('');
  /**
   * Period-end review: show only bills whose lines were not ALL checked against a purchase order
   * and a goods receipt. Applied server-side — filtering the loaded page instead would leave the
   * paginator claiming a total that no longer matches what is on screen.
   */
  readonly uncomparedOnly = signal(false);

  // ── Supplier lookup map (id → "code — displayName") ──────────────────────
  readonly supplierMap = signal<Map<string, string>>(new Map());

  // ── Supplier picker (filter) ───────────────────────────────────────────────
  readonly supplierFilterQ = signal('');
  readonly supplierFilterResults = signal<SupplierModel[]>([]);
  readonly selectedFilterSupplier = signal<{ uid: string; label: string } | null>(null);

  // ── Debit note modal ───────────────────────────────────────────────────────
  readonly debitNoteBill = signal<SupplierBillDto | null>(null);
  readonly debitNoteDate = signal('');
  readonly debitNoteNet = signal('');
  readonly debitNoteVat = signal('0');
  readonly debitNoteReason = signal('');
  readonly raisingDebitNote = signal(false);
  readonly debitNoteError = signal<string | null>(null);

  // ── Permissions ────────────────────────────────────────────────────────────
  readonly canView = computed(() => this.session.hasPermission('AP.VIEW'));
  readonly canEnterBill = computed(() => this.session.hasPermission('AP.BILL.ENTER'));
  readonly canMatch = computed(() => this.session.hasPermission('AP.BILL.MATCH'));
  readonly canPay = computed(() => this.session.hasPermission('AP.PAYMENT.RUN'));
  readonly canDebitNote = computed(() => this.session.hasPermission('AP.DEBITNOTE'));

  // ── P-22: print the debit note just raised ─────────────────────────────────
  /** The debit note raised from this screen in this visit, offered for printing. */
  readonly lastDebitNote = signal<{ uid: string; number: string } | null>(null);
  /** The server renders DEBIT_NOTE only for callers holding AP.VIEW as well as DOCUMENT.RENDER. */
  readonly canPrintDebitNote = computed(
    () => this.session.hasPermission('DOCUMENT.RENDER') && this.session.hasPermission('AP.VIEW'),
  );
  readonly printingDebitNote = signal(false);
  readonly debitNotePrintError = signal<string | null>(null);

  readonly isEmpty = computed(() => this.state() === 'idle' && this.rows().length === 0);

  private readonly loadTrigger$ = new Subject<LoadTrigger>();
  private readonly supplierFilterSearch$ = new Subject<string>();

  constructor() {
    this.loadTrigger$
      .pipe(
        switchMap(({ companyId, supplierUid, status, uncomparedOnly, page }) => {
          if (!companyId) return [];
          this.state.set('loading');
          this.currentPage.set(page);
          return this.apService.listBills(
            companyId,
            supplierUid || undefined,
            status || undefined,
            page,
            DEFAULT_SIZE,
            uncomparedOnly,
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: ({ rows, meta }) => {
          this.rows.set(rows);
          this.meta.set(meta);
          this.state.set('idle');
        },
        error: (err) =>
          this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
      });

    this.supplierFilterSearch$
      .pipe(
        debounceTime(300),
        distinctUntilChanged(),
        switchMap((q) => {
          const companyId = this.selectedCompanyId();
          if (!companyId || !q.trim()) {
            this.supplierFilterResults.set([]);
            return [];
          }
          return this.supplierService.list(companyId, q.trim(), 0, 10);
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: ({ rows }) => this.supplierFilterResults.set(rows.filter((s) => s.status === 'ACTIVE')),
        error: () => this.supplierFilterResults.set([]),
      });

    this.debitNoteDate.set(todayLocal());
    this.loadCompanies();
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
              this.load(0);
              this.loadSupplierMap(list[0].id);
            }
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  private loadSupplierMap(companyId: string): void {
    this.supplierService.list(companyId, undefined, 0, 200).subscribe({
      next: ({ rows }) => {
        const m = new Map<string, string>();
        rows.forEach((s) => m.set(String(s.id), `${s.code} — ${s.displayName}`));
        this.supplierMap.set(m);
      },
      error: () => {},
    });
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    this.clearSupplierFilter();
    if (id) {
      this.load(0);
      this.loadSupplierMap(id);
    }
  }

  onStatusChange(status: string): void {
    this.statusFilter.set(status);
    this.load(0);
  }

  /** Back to page 0: the filter changes which bills exist, so the old page number means nothing. */
  onUncomparedOnlyChange(only: boolean): void {
    this.uncomparedOnly.set(only);
    this.load(0);
  }

  clearFilters(): void {
    this.statusFilter.set('');
    this.uncomparedOnly.set(false);
    this.clearSupplierFilter();
  }

  load(page: number): void {
    const companyId = this.selectedCompanyId();
    if (!companyId) return;
    this.loadTrigger$.next({
      companyId,
      supplierUid: this.selectedFilterSupplier()?.uid ?? '',
      status: this.statusFilter(),
      uncomparedOnly: this.uncomparedOnly(),
      page,
    });
  }

  goToPage(page: number): void { this.load(page); }

  prevPage(): void {
    const p = this.currentPage();
    if (p > 0) this.load(p - 1);
  }

  nextPage(): void {
    if (this.meta().hasNext) this.load(this.currentPage() + 1);
  }

  // ── Supplier filter picker ─────────────────────────────────────────────────

  onSupplierFilterChange(q: string): void {
    this.supplierFilterQ.set(q);
    if (!q.trim()) {
      this.selectedFilterSupplier.set(null);
      this.supplierFilterResults.set([]);
      this.load(0);
    }
    this.supplierFilterSearch$.next(q);
  }

  selectFilterSupplier(s: SupplierModel): void {
    this.selectedFilterSupplier.set({ uid: s.uid, label: `${s.code} — ${s.displayName}` });
    this.supplierFilterQ.set(`${s.code} — ${s.displayName}`);
    this.supplierFilterResults.set([]);
    this.load(0);
  }

  clearSupplierFilter(): void {
    this.selectedFilterSupplier.set(null);
    this.supplierFilterQ.set('');
    this.supplierFilterResults.set([]);
    this.load(0);
  }

  // ── Debit note modal ───────────────────────────────────────────────────────

  openDebitNote(bill: SupplierBillDto): void {
    this.debitNoteBill.set(bill);
    this.debitNoteError.set(null);
    this.debitNoteNet.set('');
    this.debitNoteVat.set('0');
    this.debitNoteReason.set('');
    this.debitNoteDate.set(todayLocal());
  }

  closeDebitNote(): void {
    this.debitNoteBill.set(null);
    this.debitNoteError.set(null);
  }

  submitDebitNote(): void {
    const bill = this.debitNoteBill();
    if (!bill) return;
    const net = String(this.debitNoteNet() ?? '').trim();
    const vat = String(this.debitNoteVat() ?? '').trim();
    const reason = String(this.debitNoteReason() ?? '').trim();
    const date = String(this.debitNoteDate() ?? '').trim();

    if (!net || isNaN(+net) || +net <= 0) { this.debitNoteError.set('Enter a valid net amount.'); return; }
    if (!reason) { this.debitNoteError.set('Reason is required.'); return; }
    if (!date) { this.debitNoteError.set('Note date is required.'); return; }

    const company = this.companies().find((c) => c.id === this.selectedCompanyId());
    if (!company) { this.debitNoteError.set('Could not resolve company.'); return; }

    this.raisingDebitNote.set(true);
    this.debitNoteError.set(null);

    const request: RaiseDebitNoteRequest = {
      companyUid: company.uid,
      supplierUid: String(bill.supplierId),
      supplierBillUid: bill.uid,
      noteDate: date,
      netAmount: net,
      vatAmount: vat || '0',
      reason,
    };

    this.apService.raiseDebitNote(request).subscribe({
      next: (note) => {
        this.raisingDebitNote.set(false);
        this.closeDebitNote();
        this.alerts.success('Debit note raised', note.debitNoteNumber);
        this.lastDebitNote.set({ uid: note.uid, number: note.debitNoteNumber });
        this.debitNotePrintError.set(null);
        this.load(this.currentPage());
      },
      error: (err) => {
        this.debitNoteError.set(this.messageFrom(err, 'Could not raise debit note.'));
        this.raisingDebitNote.set(false);
      },
    });
  }

  /** Download the debit note just raised as a PDF (documents pipeline, DEBIT_NOTE). */
  printDebitNote(): void {
    const dn = this.lastDebitNote();
    if (!dn || this.printingDebitNote()) return;
    this.printingDebitNote.set(true);
    this.debitNotePrintError.set(null);
    this.documentsService.renderBlob('DEBIT_NOTE', dn.uid).subscribe({
      next: (blob) => {
        this.printingDebitNote.set(false);
        const url = URL.createObjectURL(blob);
        const anchor = document.createElement('a');
        anchor.href = url;
        anchor.download = `debit-note-${dn.number}.pdf`;
        anchor.click();
        URL.revokeObjectURL(url);
      },
      error: (err) => {
        this.printingDebitNote.set(false);
        void blobErrorMessage(err, 'Could not generate the debit note PDF.').then((m) =>
          this.debitNotePrintError.set(m),
        );
      },
    });
  }

  // ── Display helpers ────────────────────────────────────────────────────────

  supplierDisplay(supplierId: string): string {
    return this.supplierMap().get(String(supplierId)) ?? String(supplierId);
  }

  /** AP-28: open Record Payment on this bill's supplier with this bill ticked. */
  payQueryParams(bill: SupplierBillDto): Record<string, string> {
    const qp: Record<string, string> = { billUid: bill.uid };
    if (bill.supplierUid) qp['supplierUid'] = bill.supplierUid;
    return qp;
  }

  canPayBill(bill: SupplierBillDto): boolean {
    return bill.status === 'MATCHED' || bill.status === 'APPROVED' || bill.status === 'PARTIALLY_PAID';
  }

  canMatchBill(bill: SupplierBillDto): boolean {
    return bill.status === 'DRAFT' || bill.status === 'HELD';
  }

  /** Coerce + format money with thousand separators (shared util). */
  readonly fmtMoney = formatMoney;

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
