import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { PageMeta } from '../../../core/api/api-response.model';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { isInvalidAmount, normaliseAmount, parseAmount, formatMoney } from '../../../shared/money.util';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { CompanyService } from '../company/company.service';
import { Company } from '../models/company.model';
import { SupplierModel } from '../models/party.model';
import { OrganisationService } from '../organisation/organisation.service';
import { SupplierService } from '../parties/supplier.service';
import { ApService } from './ap.service';
import { ApDebitNoteDto, ApplyDebitNoteLine, SupplierBillDto } from './models/ap.model';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { WithoutIdsPipe } from '../gl/without-ids.pipe';

const PAGE_SIZE = 100;
/** Bills that carry an open balance a debit note can reduce (same set Record Payment lists). */
const PAYABLE = new Set(['MATCHED', 'APPROVED', 'PARTIALLY_PAID']);
const SUPPLIER_LOOKUP_SIZE = 1000;

interface ApplyRow {
  bill: SupplierBillDto;
  applyInput: string;
}

/**
 * AP debit notes list (B-18). Company-scoped, paged; the supplier filter is applied by the server
 * (supplierId), the status / date filters narrow the page that is loaded. "Apply" lets the user spend a
 * note's unapplied balance against the supplier's open bills (POST /ap/debit-notes/uid/{uid}/apply,
 * AP.DEBITNOTE — the code the server checks). Gated AP.VIEW.
 */
@Component({
  selector: 'app-debit-notes-list',
  imports: [WithoutIdsPipe, EnumLabelPipe, AppDatePipe, FormsModule, PaginatorComponent, UidPickerComponent],
  templateUrl: './debit-notes-list.component.html',
  styleUrl: './debit-notes-list.component.scss',
})
export class DebitNotesListComponent {
  private readonly apService = inject(ApService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly supplierService = inject(SupplierService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  readonly rows = signal<ApDebitNoteDto[]>([]);
  readonly meta = signal<PageMeta>({ page: 0, size: PAGE_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('idle');

  /** Suppliers of the company, so rows can show a name and Apply can find the supplier's uid. */
  readonly suppliers = signal<SupplierModel[]>([]);
  readonly supplierOptions = computed<UidOption[]>(() =>
    this.suppliers().map((c) => ({ uid: c.uid, label: c.displayName, hint: c.code })),
  );

  // Filters (applied to the loaded page — the list endpoint filters by company only).
  readonly fSupplierUid = signal('');
  readonly fStatus = signal('');
  readonly fFrom = signal('');
  readonly fTo = signal('');

  readonly canView = computed(() => this.session.hasPermission('AP.VIEW'));
  readonly canApply = computed(() => this.session.hasPermission('AP.DEBITNOTE'));

  readonly filtered = computed(() => {
    const status = this.fStatus();
    const from = this.fFrom();
    const to = this.fTo();
    return this.rows().filter(
      (r) =>
        (!status || r.status === status) &&
        (!from || r.noteDate >= from) &&
        (!to || r.noteDate <= to),
    );
  });
  readonly isEmpty = computed(() => this.state() === 'idle' && this.filtered().length === 0);

  // ── Apply panel ────────────────────────────────────────────────────────────
  readonly applyNote = signal<ApDebitNoteDto | null>(null);
  readonly applyRows = signal<ApplyRow[]>([]);
  readonly applyState = signal<'idle' | 'loading' | 'error'>('idle');
  readonly applying = signal(false);
  readonly applyError = signal<string | null>(null);

  readonly unapplied = computed(() => +(this.applyNote()?.unappliedAmount ?? 0) || 0);
  readonly applyTotal = computed(() =>
    this.applyRows().reduce((s, r) => s + (parseAmount(r.applyInput) ?? 0), 0),
  );
  readonly applyInvalid = computed(
    () =>
      this.applyRows().some((r) => isInvalidAmount(r.applyInput)) ||
      this.applyRows().some((r) => (parseAmount(r.applyInput) ?? 0) > +(r.bill.outstandingAmount ?? 0) + 0.000001) ||
      this.applyTotal() > this.unapplied() + 0.000001,
  );
  readonly applyDisabled = computed(() => this.applying() || this.applyTotal() <= 0 || this.applyInvalid());

  constructor() {
    this.loadCompanies();
  }

  private loadCompanies(): void {
    this.companyState.set('loading');
    this.organisationService.current().subscribe({
      next: (org) =>
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.companyState.set('idle');
            if (list.length > 0) {
              this.selectedCompanyId.set(list[0].id);
              this.reloadAll();
            }
          },
          error: () => this.companyState.set('error'),
        }),
      error: () => this.companyState.set('error'),
    });
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    this.fSupplierUid.set('');
    this.closeApply();
    if (id) this.reloadAll();
  }

  private reloadAll(): void {
    this.load(0);
    this.supplierService.list(this.selectedCompanyId(), undefined, 0, SUPPLIER_LOOKUP_SIZE).subscribe({
      next: ({ rows }) => this.suppliers.set(rows),
      error: () => this.suppliers.set([]),
    });
  }

  load(page: number): void {
    const companyId = this.selectedCompanyId();
    if (!companyId) return;
    this.state.set('loading');
    this.apService.listDebitNotes(companyId, this.supplierIdOf(this.fSupplierUid()), page, PAGE_SIZE).subscribe({
      next: ({ rows, meta }) => {
        this.rows.set(rows);
        this.meta.set(meta);
        this.state.set('idle');
      },
      error: (err) =>
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
    });
  }

  private supplierIdOf(uid: string): string | undefined {
    return this.suppliers().find((c) => c.uid === uid)?.id;
  }

  onSupplierChange(uid: string): void {
    this.fSupplierUid.set(uid ?? '');
    this.closeApply();
    this.load(0);
  }

  goToPage(page: number): void {
    this.load(page);
  }

  clearFilters(): void {
    const hadSupplier = !!this.fSupplierUid();
    this.fSupplierUid.set('');
    if (hadSupplier) this.load(0);
    this.fStatus.set('');
    this.fFrom.set('');
    this.fTo.set('');
  }

  supplierLabel(row: ApDebitNoteDto): string {
    const c = this.suppliers().find((x) => x.id === row.supplierId);
    return c ? c.displayName : (row.supplierId ?? '—');
  }

  canApplyRow(row: ApDebitNoteDto): boolean {
    return (
      this.canApply() &&
      row.status !== 'APPLIED' &&
      (+(row.unappliedAmount ?? 0) || 0) > 0.000001 &&
      this.suppliers().some((c) => c.id === row.supplierId)
    );
  }

  // ── Apply ──────────────────────────────────────────────────────────────────

  openApply(row: ApDebitNoteDto): void {
    const supplier = this.suppliers().find((c) => c.id === row.supplierId);
    if (!supplier) return;
    this.applyNote.set(row);
    this.applyRows.set([]);
    this.applyError.set(null);
    this.applyState.set('loading');
    this.apService.listBills(this.selectedCompanyId(), supplier.uid, undefined, 0, 200).subscribe({
      next: ({ rows: bills }) => {
        this.applyRows.set(bills.filter((b) => PAYABLE.has(b.status) && +(b.outstandingAmount ?? 0) > 0).map((bill) => ({ bill, applyInput: '' })));
        this.applyState.set('idle');
      },
      error: () => this.applyState.set('error'),
    });
  }

  closeApply(): void {
    this.applyNote.set(null);
    this.applyRows.set([]);
    this.applyError.set(null);
    this.applyState.set('idle');
  }

  updateApply(billUid: string, value: string): void {
    this.applyRows.update((rows) =>
      rows.map((r) => (r.bill.uid === billUid ? { ...r, applyInput: value } : r)),
    );
  }

  fillOldestFirst(): void {
    let remaining = this.unapplied();
    this.applyRows.update((rows) =>
      rows.map((r) => {
        const take = Math.max(0, Math.min(remaining, +(r.bill.outstandingAmount ?? 0)));
        remaining -= take;
        return { ...r, applyInput: take > 0 ? take.toFixed(2) : '' };
      }),
    );
  }

  saveApply(): void {
    const note = this.applyNote();
    if (!note || this.applyDisabled()) return;
    const lines: ApplyDebitNoteLine[] = this.applyRows()
      .map((r) => ({ uid: r.bill.uid, amt: parseAmount(r.applyInput) ?? 0 }))
      .filter((l) => l.amt > 0)
      .map((l) => ({
        supplierBillUid: l.uid,
        allocatedAmount: normaliseAmount(l.amt.toFixed(2)) ?? l.amt.toFixed(2),
      }));

    this.applying.set(true);
    this.applyError.set(null);
    this.apService.applyDebitNote(note.uid, lines).subscribe({
      next: (updated) => {
        this.applying.set(false);
        this.rows.update((rows) => rows.map((r) => (r.uid === note.uid ? { ...r, ...updated } : r)));
        this.alerts.success('Debit note applied', String(note.debitNoteNumber ?? ''));
        this.closeApply();
      },
      error: (err) => {
        this.applying.set(false);
        this.applyError.set(this.messageFrom(err, 'Could not apply the debit note to these bills.'));
      },
    });
  }

  readonly fmtMoney = formatMoney;

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
