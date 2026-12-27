import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { Company } from '../models/company.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { ArReconciliationDto } from './models/ar.model';
import { ArService } from './ar.service';
import { todayLocal } from '../../../shared/date.util';
import { AppDatePipe } from '../../../shared/app-date.pipe';

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/**
 * AR control reconciliation (F-33): the customer sub-ledger total vs the balance of the AR control
 * account mapped under Posting Accounts, for the whole company, as at a chosen date (G-59 — default
 * today: the sub-ledger at the end of that day against the journals posted on or before it).
 * Read-only.
 * Route: /admin/ar/reconciliation. Gate: AR.VIEW (= GET /api/v1/ar/reconciliation).
 */
@Component({
  selector: 'app-ar-reconciliation',
  imports: [AppDatePipe, FormsModule],
  templateUrl: './ar-reconciliation.component.html',
  styleUrl: './ar-reconciliation.component.scss',
})
export class ArReconciliationComponent {
  private readonly arService = inject(ArService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  protected readonly session = inject(SessionStore);

  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  readonly reconciliation = signal<ArReconciliationDto | null>(null);
  /** yyyy-MM-dd; both sides are read as at the end of this day. */
  readonly asAt = signal(todayLocal());
  readonly state = signal<LoadState>('idle');

  readonly canView = computed(() => this.session.hasPermission('AR.VIEW'));
  readonly difference = computed(() => +(this.reconciliation()?.difference ?? 0));
  readonly absDifference = computed(() => Math.abs(this.difference()));
  readonly reconciled = computed(
    () => this.reconciliation() !== null && Math.abs(this.difference()) < 0.005,
  );

  constructor() {
    if (this.canView()) this.loadCompanies();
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
              this.load();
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
    this.reconciliation.set(null);
    if (id) this.load();
  }

  onAsAtChange(value: string): void {
    this.asAt.set(value);
    this.reconciliation.set(null);
    if (value) this.load();
  }

  load(): void {
    const companyId = this.selectedCompanyId();
    const asAt = this.asAt();
    if (!companyId || !asAt) return;
    this.state.set('loading');
    this.arService.getReconciliation(companyId, asAt).subscribe({
      next: (r) => {
        this.reconciliation.set(r);
        this.state.set('idle');
      },
      error: (err) =>
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
    });
  }

  /** Money arrives as number or string on the wire. */
  fmtMoney(v: number | string | null | undefined): string {
    const n = +(v ?? 0);
    return Number.isFinite(n)
      ? n.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
      : '0.00';
  }
}
