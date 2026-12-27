import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { PageMeta } from '../../../core/api/api-response.model';
import { SessionStore } from '../../../core/auth/session.store';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { CompanyService } from '../company/company.service';
import { Company } from '../models/company.model';
import { CustomerModel } from '../models/party.model';
import { OrganisationService } from '../organisation/organisation.service';
import { CustomerService } from '../parties/customer.service';
import { ArService } from './ar.service';
import { ArWriteOffDto } from './models/ar.model';
import { formatMoney } from '../../../shared/money.util';
import { AppDatePipe } from '../../../shared/app-date.pipe';

const PAGE_SIZE = 100;
const CUSTOMER_LOOKUP_SIZE = 1000;

/**
 * AR write-offs list (S-43), read-only. Company-scoped, paged; the customer / date filters narrow the
 * page that is loaded (the list endpoint filters by company only). Gated AR.VIEW.
 */
@Component({
  selector: 'app-ar-write-offs-list',
  imports: [AppDatePipe, FormsModule, PaginatorComponent, UidPickerComponent],
  templateUrl: './ar-write-offs-list.component.html',
  styleUrl: './ar-write-offs-list.component.scss',
})
export class ArWriteOffsListComponent {
  private readonly arService = inject(ArService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly customerService = inject(CustomerService);
  protected readonly session = inject(SessionStore);

  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  readonly rows = signal<ArWriteOffDto[]>([]);
  readonly meta = signal<PageMeta>({ page: 0, size: PAGE_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('idle');

  readonly customers = signal<CustomerModel[]>([]);
  readonly customerOptions = computed<UidOption[]>(() =>
    this.customers().map((c) => ({ uid: c.uid, label: c.displayName, hint: c.code })),
  );

  readonly fCustomerUid = signal('');
  readonly fFrom = signal('');
  readonly fTo = signal('');

  readonly canView = computed(() => this.session.hasPermission('AR.VIEW'));

  readonly filtered = computed(() => {
    const cust = this.customers().find((c) => c.uid === this.fCustomerUid());
    const from = this.fFrom();
    const to = this.fTo();
    return this.rows().filter(
      (r) =>
        (!this.fCustomerUid() || (!!cust && r.customerId === cust.id)) &&
        (!from || r.writeOffDate >= from) &&
        (!to || r.writeOffDate <= to),
    );
  });
  readonly isEmpty = computed(() => this.state() === 'idle' && this.filtered().length === 0);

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
    this.arService.listWriteOffs(companyId, page, PAGE_SIZE).subscribe({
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
    this.fFrom.set('');
    this.fTo.set('');
  }

  customerLabel(row: ArWriteOffDto): string {
    const c = this.customers().find((x) => x.id === row.customerId);
    return c ? c.displayName : (row.customerId ?? '—');
  }

  readonly fmtMoney = formatMoney;
}
