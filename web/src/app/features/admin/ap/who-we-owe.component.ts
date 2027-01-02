import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { formatMoney } from '../../../shared/money.util';
import { CompanyService } from '../company/company.service';
import { Company } from '../models/company.model';
import { OrganisationService } from '../organisation/organisation.service';
import { ApService } from './ap.service';
import { ApSupplierAgeingRowDto } from './models/ap.model';

/**
 * Who do we owe (ADR-0093): supplier, amount, oldest bill, Pay. The same figures as AP Ageing,
 * without the buckets. Gated AP.VIEW.
 */
@Component({
  selector: 'app-who-we-owe',
  imports: [AppDatePipe, FormsModule, RouterLink],
  template: `
    <section class="admin-page">
      <header class="erp-page-head">
        <div class="erp-page-head__titles">
          <h1>Who Do We Owe</h1>
          <p class="subtitle">Supplier bills not paid yet, oldest first.</p>
        </div>
      </header>
      @if (companies().length > 1) {
        <div class="erp-field mb-3" style="max-width:280px">
          <label for="wwoCompany">Company</label>
          <select id="wwoCompany" class="form-select" [ngModel]="companyId()" (ngModelChange)="load($event)">
            @for (c of companies(); track c.id) { <option [value]="c.id">{{ c.name }}</option> }
          </select>
        </div>
      }
      @switch (state()) {
        @case ('loading') { <p class="text-muted" aria-live="polite">Loading…</p> }
        @case ('error') { <p class="text-danger" role="alert">Could not load what you owe. Refresh to try again.</p> }
        @default {
          @if (rows().length === 0) {
            <div class="erp-empty">No supplier bills are waiting to be paid.</div>
          } @else {
            <div class="erp-table-wrap">
              <table class="erp-table">
                <caption class="visually-hidden">Suppliers we owe</caption>
                <thead>
                  <tr>
                    <th scope="col">Supplier</th>
                    <th scope="col">Oldest bill</th>
                    <th scope="col" class="num">Amount</th>
                    <th scope="col"><span class="visually-hidden">Actions</span></th>
                  </tr>
                </thead>
                <tbody>
                  @for (r of rows(); track r.supplierId + ':' + r.currency) {
                    <tr>
                      <td>{{ r.supplierName }}</td>
                      <td>{{ r.oldestBillDate | appDate }}</td>
                      <td class="num">{{ r.currency }} {{ fmtMoney(r.total) }}</td>
                      <td>
                        @if (canPay() && r.supplierUid) {
                          <a class="btn btn-sm btn-outline-primary" routerLink="/admin/ap/payments/record"
                             [queryParams]="{ supplierUid: r.supplierUid }"
                             [attr.aria-label]="'Pay ' + r.supplierName">Pay</a>
                        }
                      </td>
                    </tr>
                  }
                </tbody>
                <tfoot>
                  @for (t of totals(); track t.currency) {
                    <tr class="fw-semibold">
                      <th scope="row" colspan="2">Total</th>
                      <td class="num">{{ t.currency }} {{ fmtMoney(t.total) }}</td>
                      <td></td>
                    </tr>
                  }
                </tfoot>
              </table>
            </div>
          }
          <p class="text-muted small mt-2">
            Goods you received without recording a bill are not here.
            @if (canSeeUnbilled()) {
              <a routerLink="/admin/reports/purchases/grni">See goods received with no bill</a>.
            }
          </p>
        }
      }
    </section>
  `,
})
export class WhoWeOweComponent {
  private readonly ap = inject(ApService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly session = inject(SessionStore);

  readonly companies = signal<Company[]>([]);
  readonly companyId = signal('');
  readonly rows = signal<ApSupplierAgeingRowDto[]>([]);
  readonly state = signal<'loading' | 'idle' | 'error'>('loading');

  readonly canPay = computed(() => this.session.hasPermission('AP.PAYMENT.RUN'));
  readonly canSeeUnbilled = computed(() => this.session.hasPermission('PURCHASE.GOODS_RECEIPT.VIEW'));
  /** One total per currency; different currencies never add up. */
  readonly totals = computed(() => {
    const sums = new Map<string, number>();
    for (const r of this.rows()) sums.set(r.currency, (sums.get(r.currency) ?? 0) + +r.total);
    return [...sums].map(([currency, total]) => ({ currency, total }));
  });

  readonly fmtMoney = formatMoney;

  constructor() {
    this.organisationService.current().subscribe({
      next: (org) =>
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            if (list.length > 0) this.load(list[0].id);
            else this.state.set('idle');
          },
          error: () => this.state.set('error'),
        }),
      error: () => this.state.set('error'),
    });
  }

  load(companyId: string): void {
    this.companyId.set(companyId);
    this.state.set('loading');
    this.ap.getSupplierAgeing(companyId).subscribe({
      next: (rows) => {
        // A supplier who owes us (only credits left) is not somebody we owe.
        this.rows.set(rows.filter((r) => +r.total > 0).sort((a, b) =>
          String(a.oldestBillDate ?? '9999').localeCompare(String(b.oldestBillDate ?? '9999'))));
        this.state.set('idle');
      },
      error: () => this.state.set('error'),
    });
  }
}
