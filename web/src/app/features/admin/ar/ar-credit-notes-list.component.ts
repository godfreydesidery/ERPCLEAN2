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
import { CustomerModel } from '../models/party.model';
import { OrganisationService } from '../organisation/organisation.service';
import { CustomerService } from '../parties/customer.service';
import { ArService } from './ar.service';
import { AllocationLineRequest, ArCreditNoteDto, ArInvoiceDto } from './models/ar.model';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { WithoutIdsPipe } from '../gl/without-ids.pipe';

const PAGE_SIZE = 100;
const CUSTOMER_LOOKUP_SIZE = 1000;

interface ApplyRow {
  invoice: ArInvoiceDto;
  applyInput: string;
}

/**
 * AR credit notes list (S-43). Company-scoped, paged. The server list takes only the company, so the
 * customer / status / date filters narrow the page that is loaded. "Apply" lets the user spend a note's
 * unapplied balance against the customer's open invoices (POST /ar/credit-notes/uid/{uid}/apply,
 * AR.CREDITNOTE — the code the server checks). Gated AR.VIEW.
 */
@Component({
  selector: 'app-ar-credit-notes-list',
  imports: [WithoutIdsPipe, EnumLabelPipe, AppDatePipe, FormsModule, PaginatorComponent, UidPickerComponent],
  templateUrl: './ar-credit-notes-list.component.html',
  styleUrl: './ar-credit-notes-list.component.scss',
})
export class ArCreditNotesListComponent {
  private readonly arService = inject(ArService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly customerService = inject(CustomerService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  readonly rows = signal<ArCreditNoteDto[]>([]);
  readonly meta = signal<PageMeta>({ page: 0, size: PAGE_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('idle');

  /** Customers of the company, so rows can show a name and Apply can find the customer's uid. */
  readonly customers = signal<CustomerModel[]>([]);
  readonly customerOptions = computed<UidOption[]>(() =>
    this.customers().map((c) => ({ uid: c.uid, label: c.displayName, hint: c.code })),
  );

  // Filters (applied to the loaded page — the list endpoint filters by company only).
  readonly fCustomerUid = signal('');
  readonly fStatus = signal('');
  readonly fFrom = signal('');
  readonly fTo = signal('');

  readonly canView = computed(() => this.session.hasPermission('AR.VIEW'));
  readonly canApply = computed(() => this.session.hasPermission('AR.CREDITNOTE'));

  readonly filtered = computed(() => {
    const cust = this.customers().find((c) => c.uid === this.fCustomerUid());
    const status = this.fStatus();
    const from = this.fFrom();
    const to = this.fTo();
    return this.rows().filter(
      (r) =>
        (!this.fCustomerUid() || (!!cust && r.customerId === cust.id)) &&
        (!status || r.status === status) &&
        (!from || r.noteDate >= from) &&
        (!to || r.noteDate <= to),
    );
  });
  readonly isEmpty = computed(() => this.state() === 'idle' && this.filtered().length === 0);

  // ── Apply panel ────────────────────────────────────────────────────────────
  readonly applyNote = signal<ArCreditNoteDto | null>(null);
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
      this.applyRows().some((r) => (parseAmount(r.applyInput) ?? 0) > +(r.invoice.outstandingAmount ?? 0) + 0.000001) ||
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
    this.fCustomerUid.set('');
    this.closeApply();
    if (id) this.reloadAll();
  }

  private reloadAll(): void {
    this.load(0);
    this.customerService.list(this.selectedCompanyId(), undefined, 0, CUSTOMER_LOOKUP_SIZE).subscribe({
      next: ({ rows }) => this.customers.set(rows),
      error: () => this.customers.set([]),
    });
  }

  load(page: number): void {
    const companyId = this.selectedCompanyId();
    if (!companyId) return;
    this.state.set('loading');
    this.arService.listCreditNotes(companyId, page, PAGE_SIZE).subscribe({
      next: ({ rows, meta }) => {
        this.rows.set(rows);
        this.meta.set(meta);
        this.state.set('idle');
      },
      error: (err) =>
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
    });
  }

  goToPage(page: number): void {
    this.load(page);
  }

  clearFilters(): void {
    this.fCustomerUid.set('');
    this.fStatus.set('');
    this.fFrom.set('');
    this.fTo.set('');
  }

  customerLabel(row: ArCreditNoteDto): string {
    const c = this.customers().find((x) => x.id === row.customerId);
    return c ? c.displayName : (row.customerId ?? '—');
  }

  canApplyRow(row: ArCreditNoteDto): boolean {
    return (
      this.canApply() &&
      row.status !== 'APPLIED' &&
      (+(row.unappliedAmount ?? 0) || 0) > 0.000001 &&
      this.customers().some((c) => c.id === row.customerId)
    );
  }

  // ── Apply ──────────────────────────────────────────────────────────────────

  openApply(row: ArCreditNoteDto): void {
    const customer = this.customers().find((c) => c.id === row.customerId);
    if (!customer) return;
    this.applyNote.set(row);
    this.applyRows.set([]);
    this.applyError.set(null);
    this.applyState.set('loading');
    this.arService.listOpenInvoices(this.selectedCompanyId(), customer.uid).subscribe({
      next: (invoices) => {
        this.applyRows.set((invoices ?? []).map((invoice) => ({ invoice, applyInput: '' })));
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

  updateApply(invoiceUid: string, value: string): void {
    this.applyRows.update((rows) =>
      rows.map((r) => (r.invoice.uid === invoiceUid ? { ...r, applyInput: value } : r)),
    );
  }

  fillOldestFirst(): void {
    let remaining = this.unapplied();
    this.applyRows.update((rows) =>
      rows.map((r) => {
        const take = Math.max(0, Math.min(remaining, +(r.invoice.outstandingAmount ?? 0)));
        remaining -= take;
        return { ...r, applyInput: take > 0 ? take.toFixed(2) : '' };
      }),
    );
  }

  saveApply(): void {
    const note = this.applyNote();
    if (!note || this.applyDisabled()) return;
    const lines: AllocationLineRequest[] = this.applyRows()
      .map((r) => ({ uid: r.invoice.uid, amt: parseAmount(r.applyInput) ?? 0 }))
      .filter((l) => l.amt > 0)
      .map((l) => ({
        arInvoiceUid: l.uid,
        allocatedAmount: normaliseAmount(l.amt.toFixed(2)) ?? l.amt.toFixed(2),
      }));

    this.applying.set(true);
    this.applyError.set(null);
    this.arService.applyCreditNote(note.uid, lines).subscribe({
      next: (updated) => {
        this.applying.set(false);
        this.rows.update((rows) => rows.map((r) => (r.uid === note.uid ? { ...r, ...updated } : r)));
        this.alerts.success('Credit note applied', String(note.creditNoteNumber ?? ''));
        this.closeApply();
      },
      error: (err) => {
        this.applying.set(false);
        this.applyError.set(this.messageFrom(err, 'Could not apply the credit note to these invoices.'));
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
