import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable, debounceTime, distinctUntilChanged, map, merge, skip, Subject, switchMap } from 'rxjs';
import { PageMeta } from '../../../core/api/api-response.model';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { Company } from '../models/company.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { BranchService } from '../branch/branch.service';
import { PRODUCT_PICKER_SEARCH_SIZE, ProductService } from '../products/product.service';
import { ManufacturingService } from './manufacturing.service';
import type { WorkOrderPage } from './manufacturing.service';
import {
  CreateWorkOrderRequest,
  WorkOrderDto,
  WorkOrderStatus,
} from './models/manufacturing.model';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { ModalComponent } from '../../../shared/modal/modal.component';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { ReferencePickerComponent } from '../reference-picker/reference-picker.component';
import { EmptyListComponent } from '../../../shared/empty-list/empty-list.component';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';
import { LookupFailure, LookupNoticeComponent, lookupFailure } from '../../../shared/lookup-access';
const DEFAULT_SIZE = 20;

interface LoadTrigger {
  page: number;
}

/**
 * Work Order list screen. Company-scoped, status filter, inline create.
 * Route: /admin/work-orders
 */
@Component({
  selector: 'app-work-order-list',
  imports: [LookupNoticeComponent, RequiredFieldsDirective, EmptyListComponent, ReferencePickerComponent, EnumLabelPipe, ModalComponent, FormsModule, RouterLink, DecimalPipe, PaginatorComponent, UidPickerComponent],
  templateUrl: './work-order-list.component.html',
  styleUrl: './work-order-list.component.scss',
})
export class WorkOrderListComponent {
  private readonly mfgService = inject(ManufacturingService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly branchService = inject(BranchService);
  private readonly productService = inject(ProductService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  // ── Picker options ────────────────────────────────────────────────────────
  readonly branchOptions = signal<UidOption[]>([]);
  /** Why the branch list could not be loaded, or null. */
  readonly branchesState = signal<LookupFailure | null>(null);
  readonly productOptions = signal<UidOption[]>([]);
  /** Why the product list could not be loaded, or null. */
  readonly productsState = signal<LookupFailure | null>(null);

  // ── Company context ───────────────────────────────────────────────────────
  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  // ── List state ────────────────────────────────────────────────────────────
  readonly rows = signal<WorkOrderDto[]>([]);
  readonly meta = signal<PageMeta>({
    page: 0,
    size: DEFAULT_SIZE,
    totalElements: 0,
    totalPages: 0,
    hasNext: false,
  });
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('idle');
  readonly currentPage = signal(0);
  readonly statusFilter = signal<WorkOrderStatus | ''>('');

  // ── Create form ───────────────────────────────────────────────────────────
  readonly showCreateForm = signal(false);
  readonly newProductUid = signal('');
  readonly newProductSearch = signal('');
  readonly newPlannedQty = signal('');
  readonly newBranchUid = signal('');
  readonly newBomUid = signal('');
  readonly newPlannedDate = signal('');
  readonly newNotes = signal('');
  readonly saving = signal(false);
  readonly formError = signal<string | null>(null);

  readonly canCreate = computed(() => this.session.hasPermission('WORKORDER.MANAGE'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.rows().length === 0);

  // Expose global String constructor for use in templates.
  protected readonly String = String;

  readonly statusOptions: Array<{ value: WorkOrderStatus | ''; label: string }> = [
    { value: '', label: 'All statuses' },
    { value: 'PLANNED', label: 'Planned' },
    { value: 'RELEASED', label: 'Released' },
    { value: 'IN_PROGRESS', label: 'In Progress' },
    { value: 'COMPLETED', label: 'Completed' },
    { value: 'CLOSED', label: 'Closed' },
    { value: 'CANCELLED', label: 'Cancelled' },
  ];

  private readonly immediateTrigger$ = new Subject<LoadTrigger>();

  constructor() {
    const filterTrigger$ = toObservable(this.statusFilter).pipe(
      skip(1),
      debounceTime(50),
      distinctUntilChanged(),
      map((): LoadTrigger => ({ page: 0 })),
    );

    merge(filterTrigger$, this.immediateTrigger$)
      .pipe(
        switchMap(({ page }) => {
          const companyId = this.selectedCompanyId();
          if (!companyId) return [];
          this.state.set('loading');
          this.currentPage.set(page);
          return this.mfgService.list(companyId, page, DEFAULT_SIZE, this.statusFilter());
        }),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: ({ rows, meta }: WorkOrderPage) => {
          this.rows.set(rows);
          this.meta.set(meta);
          this.state.set('idle');
        },
        error: (err: unknown) =>
          this.state.set(
            err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error',
          ),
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
              this.loadPickerOptions(list[0].uid, list[0].id);
            }
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  private loadPickerOptions(companyUid: string, companyId: string): void {
    this.branchesState.set(null);
    this.branchService.list(companyUid).subscribe({
      next: (branches) => {
        this.branchOptions.set(
          branches.filter((b) => b.status === 'ACTIVE').map((b) => ({ uid: b.uid, label: b.name, hint: b.code })),
        );
      },
      error: (err: unknown) => this.branchesState.set(lookupFailure(err)),
    });
    // A SEED for the finished-product picker, not the catalogue — anything past this first page is
    // reached by typing, which goes to the server via searchProducts.
    this.productsState.set(null);
    this.productService.list(companyId, undefined, 0, 500).subscribe({
      next: ({ rows }) => {
        this.productOptions.set(
          rows.filter((p) => p.status === 'ACTIVE').map((p) => ({ uid: p.uid, label: p.name, hint: p.code })),
        );
      },
      error: (err: unknown) => this.productsState.set(lookupFailure(err)),
    });
  }

  /**
   * Server-side product lookup for the finished-product picker (arrow property so `this` survives
   * the binding). Without it, a product beyond the seed page could never be put on a work order.
   */
  readonly searchProducts = (q: string): Observable<readonly UidOption[]> =>
    this.productService.list(this.selectedCompanyId(), q, 0, PRODUCT_PICKER_SEARCH_SIZE).pipe(
      map(({ rows }) =>
        rows
          .filter((p) => p.status === 'ACTIVE')
          .map((p) => ({ uid: p.uid, label: p.name, hint: p.code })),
      ),
    );

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    if (id) {
      const company = this.companies().find((c) => c.id === id);
      if (company) this.loadPickerOptions(company.uid, company.id);
      this.load(0);
    }
  }

  onStatusChange(s: string): void {
    this.statusFilter.set(s as WorkOrderStatus | '');
  }

  load(page: number): void {
    const companyId = this.selectedCompanyId();
    if (!companyId) return;
    this.immediateTrigger$.next({ page });
  }

  goToPage(page: number): void { this.load(page); }

  prevPage(): void {
    if (this.currentPage() > 0) this.load(this.currentPage() - 1);
  }
  nextPage(): void {
    if (this.meta().hasNext) this.load(this.currentPage() + 1);
  }

  // ── Create form ────────────────────────────────────────────────────────────

  toggleCreateForm(): void {
    this.showCreateForm.update((v) => !v);
    this.formError.set(null);
    if (!this.showCreateForm()) this.resetCreateForm();
  }

  private resetCreateForm(): void {
    this.newProductUid.set('');
    this.newProductSearch.set('');
    this.newPlannedQty.set('');
    this.newBranchUid.set('');
    this.newBomUid.set('');
    this.newPlannedDate.set('');
    this.newNotes.set('');
  }

  create(): void {
    const productUid = this.newProductUid().trim();
    const plannedQty = this.newPlannedQty().trim();
    const branchUid = this.newBranchUid().trim();

    if (!productUid) {
      this.formError.set('Finished product is required.');
      return;
    }
    if (!plannedQty || isNaN(Number(plannedQty)) || Number(plannedQty) <= 0) {
      this.formError.set('Planned quantity must be a positive number.');
      return;
    }
    if (!branchUid) {
      this.formError.set('Branch is required.');
      return;
    }

    this.saving.set(true);
    this.formError.set(null);

    const request: CreateWorkOrderRequest = {
      finishedProductUid: productUid,
      plannedQty,
      branchUid,
      bomUid: this.newBomUid().trim() || undefined,
      plannedDate: this.newPlannedDate().trim() || undefined,
      notes: this.newNotes().trim() || undefined,
    };

    this.mfgService.create(request).subscribe({
      next: (created) => {
        this.saving.set(false);
        this.resetCreateForm();
        this.showCreateForm.set(false);
        this.alerts.success('Work order created', created.woNumber);
        this.load(this.currentPage());
      },
      error: (err: unknown) => {
        this.formError.set(this.messageFrom(err, 'Could not create work order.'));
        this.saving.set(false);
      },
    });
  }

  // ── Display helpers ───────────────────────────────────────────────────────

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
