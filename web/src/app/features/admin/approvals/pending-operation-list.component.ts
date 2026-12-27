import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { PageMeta } from '../../../core/api/api-response.model';
import { SessionStore } from '../../../core/auth/session.store';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';
import { CompanyService } from '../company/company.service';
import { Company } from '../models/company.model';
import { OrganisationService } from '../organisation/organisation.service';
import { fmtMoneyOrDash } from '../reporting/report-filter-options.service';
import { documentTypeLabel } from './document-type.util';
import {
  PENDING_OPERATION_PERMISSION,
  PendingOperationDto,
  PendingOperationStatus,
  PendingOperationType,
  pendingOperationStatus,
} from './models/pending-operation.model';
import { PendingOperationsService } from './pending-operations.service';

const PAGE_SIZE = 20;

/** Payments and journals sent for approval (ADR-0084 B-1). AP.PAYMENT.RUN or GL.POST. */
@Component({
  selector: 'app-pending-operation-list',
  imports: [AppDatePipe, FormsModule, PaginatorComponent, RouterLink],
  templateUrl: './pending-operation-list.component.html',
})
export class PendingOperationListComponent {
  private readonly operations = inject(PendingOperationsService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly session = inject(SessionStore);

  readonly companies = signal<Company[]>([]);
  readonly companyId = signal('');
  readonly status = signal<PendingOperationStatus | ''>('PENDING');
  readonly documentType = signal<PendingOperationType | ''>('');
  readonly rows = signal<PendingOperationDto[]>([]);
  readonly meta = signal<PageMeta>({ page: 0, size: PAGE_SIZE, totalElements: 0, totalPages: 0, hasNext: false });
  readonly state = signal<'loading' | 'idle' | 'error'>('loading');

  /** Only the kinds this user may post: the server refuses the others. */
  readonly types = computed(() =>
    (Object.keys(PENDING_OPERATION_PERMISSION) as PendingOperationType[]).filter((t) =>
      this.session.hasPermission(PENDING_OPERATION_PERMISSION[t]),
    ),
  );

  readonly typeLabel = documentTypeLabel;
  readonly statusOf = pendingOperationStatus;
  readonly fmtMoney = fmtMoneyOrDash;
  private request = 0;

  constructor() {
    this.organisationService.current().subscribe({
      next: (org) =>
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.companyId.set(list[0]?.id ?? '');
            this.load(0);
          },
          error: () => this.state.set('error'),
        }),
      error: () => this.state.set('error'),
    });
  }

  load(page: number): void {
    const companyId = this.companyId();
    if (!companyId) {
      this.state.set('idle');
      return;
    }
    const request = ++this.request;
    this.state.set('loading');
    this.operations
      .list(companyId, { status: this.status(), documentType: this.documentType() }, page, PAGE_SIZE)
      .subscribe({
        next: ({ rows, meta }) => {
          if (request !== this.request) return;
          this.rows.set(rows);
          this.meta.set(meta);
          this.state.set('idle');
        },
        error: () => {
          if (request === this.request) this.state.set('error');
        },
      });
  }
}
