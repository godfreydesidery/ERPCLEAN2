import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { debounceTime, distinctUntilChanged, map, merge, skip, Subject, switchMap } from 'rxjs';
import { PageMeta } from '../../../core/api/api-response.model';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { Company } from '../models/company.model';
import { CustomerModel, CreateCustomerRequest, CustomerKind, PartyType } from '../models/party.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { CustomerService } from './customer.service';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { ModalComponent } from '../../../shared/modal/modal.component';
const DEFAULT_SIZE = 20;

interface LoadTrigger { q: string; page: number }

/**
 * Paged list of customers scoped to the active company. Provides a search box and an inline
 * create form. All four states (loading / empty / error / forbidden) handled.
 *
 * Live search: typing debounces 300 ms then fires via the shared switchMap pipeline.
 * The Search button / Enter pushes the current query immediately (page 0) through the
 * same pipeline. switchMap cancels any in-flight request automatically (race-safe).
 */
@Component({
  selector: 'app-customer-list',
  imports: [EnumLabelPipe, ModalComponent, FormsModule, RouterLink, PaginatorComponent],
  templateUrl: './customer-list.component.html',
  styleUrl: './customer-list.component.scss',
})
export class CustomerListComponent {
  private readonly customerService = inject(CustomerService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  // ── Company context ────────────────────────────────────────────────────────
  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  // ── List state ─────────────────────────────────────────────────────────────
  readonly rows = signal<CustomerModel[]>([]);
  readonly meta = signal<PageMeta>({ page: 0, size: DEFAULT_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('idle');
  readonly currentPage = signal(0);

  // ── Search ─────────────────────────────────────────────────────────────────
  readonly searchQ = signal('');

  // ── Create form ────────────────────────────────────────────────────────────
  readonly newDisplayName = signal('');
  readonly newPartyType = signal<PartyType>('INDIVIDUAL');
  readonly newCustomerKind = signal<CustomerKind>('CASH_WALK_IN');
  // Identity fields — conditional on partyType (BR-PARTY-04/05/06).
  readonly newLegalName = signal('');
  readonly newTin = signal('');
  readonly newVatRegistered = signal(false);
  readonly newVrn = signal('');
  readonly newBusinessRegNo = signal('');
  readonly saving = signal(false);
  readonly formError = signal<string | null>(null);
  readonly showCreateForm = signal(false);

  readonly canManage = computed(() => this.session.hasPermission('CUSTOMER.MANAGE'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.rows().length === 0);

  // ── Search pipeline ────────────────────────────────────────────────────────
  // Immediate trigger: button, Enter, pagination, company-change, post-create.
  private readonly immediateTrigger$ = new Subject<LoadTrigger>();

  constructor() {
    // Debounced typing path: every searchQ change → wait 300 ms → emit page 0.
    // toObservable emits the initial value synchronously on subscription, so we
    // skip the very first emission (the empty-string default) to avoid a double
    // load on startup — the initial load is fired via immediateTrigger$ once
    // companies resolve.
    const typingTrigger$ = toObservable(this.searchQ).pipe(
      // Skip the initial synchronous emission (empty string on subscribe).
      // The startup load is fired explicitly via immediateTrigger$ once companies resolve.
      skip(1),
      debounceTime(300),
      distinctUntilChanged(),
      map((q): LoadTrigger => ({ q, page: 0 })),
    );

    // Merge the two paths; switchMap gives race-safety: a new emission cancels
    // any pending HTTP request from the previous one.
    merge(typingTrigger$, this.immediateTrigger$)
      .pipe(
        switchMap(({ q, page }) => {
          const companyId = this.selectedCompanyId();
          if (!companyId) return [];
          this.state.set('loading');
          this.currentPage.set(page);
          return this.customerService.list(companyId, q || undefined, page, DEFAULT_SIZE);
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
            }
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    if (id) this.load(0);
  }

  // Called by the Search button / form submit — immediate, no debounce.
  applySearch(): void {
    this.load(0);
  }

  clearSearch(): void {
    this.searchQ.set('');
    this.load(0);
  }

  goToPage(page: number): void { this.load(page); }

  prevPage(): void {
    const p = this.currentPage();
    if (p > 0) this.load(p - 1);
  }

  nextPage(): void {
    if (this.meta().hasNext) this.load(this.currentPage() + 1);
  }

  // Pushes an immediate (non-debounced) trigger into the shared switchMap pipeline.
  // Using the same pipeline ensures a debounced response in-flight is cancelled.
  load(page: number): void {
    const companyId = this.selectedCompanyId();
    if (!companyId) return;
    this.immediateTrigger$.next({ q: this.searchQ(), page });
  }

  toggleCreateForm(): void {
    this.showCreateForm.update((v) => !v);
    this.formError.set(null);
  }

  private resetCreateForm(): void {
    this.newDisplayName.set('');
    this.newPartyType.set('INDIVIDUAL');
    this.newCustomerKind.set('CASH_WALK_IN');
    this.newLegalName.set('');
    this.newTin.set('');
    this.newVatRegistered.set(false);
    this.newVrn.set('');
    this.newBusinessRegNo.set('');
  }

  onNewVatRegisteredChange(checked: boolean): void {
    this.newVatRegistered.set(checked);
    if (!checked) this.newVrn.set('');
  }

  create(): void {
    const companyId = this.selectedCompanyId();
    const displayName = this.newDisplayName().trim();
    if (!companyId || !displayName) {
      this.formError.set('Company and display name are required.');
      return;
    }
    // BR-PARTY-04: BUSINESS must have a TIN — client guard saves a round-trip.
    if (this.newPartyType() === 'BUSINESS' && !this.newTin().trim()) {
      this.formError.set('A business party must have a TIN (BR-PARTY-04).');
      return;
    }
    this.saving.set(true);
    this.formError.set(null);
    const vatRegistered = this.newVatRegistered();
    const request: CreateCustomerRequest = {
      companyId,
      partyType: this.newPartyType(),
      displayName,
      legalName: this.newLegalName().trim() || undefined,
      tin: this.newTin().trim() || undefined,
      vatRegistered: vatRegistered || undefined,
      // BR-PARTY-06: VRN only valid when vatRegistered is true.
      vrn: vatRegistered ? (this.newVrn().trim() || undefined) : undefined,
      businessRegNo: this.newBusinessRegNo().trim() || undefined,
      customerKind: this.newCustomerKind(),
    };
    this.customerService.create(request).subscribe({
      next: (created) => {
        this.saving.set(false);
        this.resetCreateForm();
        this.showCreateForm.set(false);
        this.alerts.success('Customer created', created.displayName);
        this.load(this.currentPage());
      },
      error: (err) => {
        this.formError.set(this.messageFrom(err));
        this.saving.set(false);
      },
    });
  }

  private messageFrom(err: unknown): string {
    const errors = (err as { error?: { errors?: string[] } })?.error?.errors;
    return errors?.length ? errors[0] : 'Could not save the customer.';
  }
}
