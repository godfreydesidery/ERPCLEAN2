import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { firstOfMonthLocal, todayLocal } from '../../../../shared/date.util';
import { formatMoney } from '../../../../shared/money.util';
import {
  PageState,
  RestaurantBranchComponent,
  RestaurantStateComponent,
  failedState,
  injectBranchChoice,
} from '../../restaurant/restaurant-page';
import { BatchContextService } from '../../stock/batches/batch-context.service';
import { OfferReport } from './offer.model';
import { OfferService } from './offer.service';

/**
 * What each offer gave away and earned (ADR-0086), net of returns. Gated: SALES.INVOICE.VIEW; cost
 * and margin come only with INVENTORY.VALUATION.VIEW.
 */
@Component({
  selector: 'app-offers-report',
  imports: [FormsModule, RestaurantBranchComponent, RestaurantStateComponent],
  template: `
    <section class="admin-page">
      <header class="erp-page-head">
        <div class="erp-page-head__titles">
          <h1>Offers Report</h1>
          <p class="subtitle">How often each offer was used, what it saved customers and what you sold with it.</p>
        </div>
      </header>

      <form class="erp-toolbar" (ngSubmit)="load()" aria-label="Choose the period">
        <app-restaurant-branch fieldId="offerReportBranch" [choice]="branch" />
        <div>
          <label class="form-label small text-muted mb-1" for="reportFrom">From</label>
          <input id="reportFrom" name="reportFrom" type="date" class="form-control"
                 [ngModel]="from()" (ngModelChange)="from.set($event)" />
        </div>
        <div>
          <label class="form-label small text-muted mb-1" for="reportTo">To</label>
          <input id="reportTo" name="reportTo" type="date" class="form-control"
                 [ngModel]="to()" (ngModelChange)="to.set($event)" />
        </div>
        <button type="submit" class="btn btn-outline-secondary">Show</button>
      </form>

      <app-restaurant-state [state]="state()" what="the report" />
      @if (state() === 'idle' && report(); as r) {
        @if (r.rows.length === 0) {
          <div class="erp-empty"><i class="bi bi-tag" aria-hidden="true"></i> No offer was used in this period.</div>
        } @else {
          <p class="small text-muted">
            In {{ r.currency }}. Returns are taken off. Sales and margin are without VAT; saving includes VAT.
          </p>
          <div class="erp-table-wrap">
            <table class="erp-table">
              <caption class="visually-hidden">Offers in the period</caption>
              <thead>
                <tr>
                  <th scope="col">Offer</th>
                  <th scope="col" class="num">Times used</th>
                  <th scope="col" class="num">Quantity</th>
                  <th scope="col" class="num">Saving given</th>
                  <th scope="col" class="num">Sales</th>
                  @if (r.totalCost !== null) {
                    <th scope="col" class="num">Cost</th>
                    <th scope="col" class="num">Margin</th>
                  }
                </tr>
              </thead>
              <tbody>
                @for (row of r.rows; track row.offerUid) {
                  <tr>
                    <td>{{ row.name }}<div class="small text-muted">{{ row.code }}</div></td>
                    <td class="num">{{ row.timesUsed }}</td>
                    <td class="num">{{ row.quantity }}</td>
                    <td class="num">{{ money(row.savingAmount) }}</td>
                    <td class="num">{{ money(row.salesAmount) }}</td>
                    @if (r.totalCost !== null) {
                      <td class="num">{{ money(row.costAmount ?? 0) }}</td>
                      <td class="num" [class.text-danger]="(row.marginAmount ?? 0) < 0">{{ money(row.marginAmount ?? 0) }}</td>
                    }
                  </tr>
                }
              </tbody>
              <tfoot class="erp-tfoot">
                <tr>
                  <td colspan="3">Total</td>
                  <td class="num">{{ money(r.totalSaving) }}</td>
                  <td class="num">{{ money(r.totalSales) }}</td>
                  @if (r.totalCost !== null) {
                    <td class="num">{{ money(r.totalCost) }}</td>
                    <td class="num">{{ money(r.totalMargin ?? 0) }}</td>
                  }
                </tr>
              </tfoot>
            </table>
          </div>
        }
      }
    </section>
  `,
})
export class OffersReportComponent {
  private readonly offers = inject(OfferService);
  private readonly context = inject(BatchContextService);

  readonly branch = injectBranchChoice();
  readonly from = signal(firstOfMonthLocal());
  readonly to = signal(todayLocal());
  readonly state = signal<PageState>('loading');
  readonly report = signal<OfferReport | null>(null);
  private companyId = '';

  protected readonly money = formatMoney;

  constructor() {
    this.context.company().subscribe({
      next: (company) => {
        this.companyId = company?.id ?? '';
        this.branch.start(() => this.load());
      },
      error: (err: unknown) => this.state.set(failedState(err)),
    });
  }

  load(): void {
    if (!this.companyId || !this.from() || !this.to()) return;
    this.state.set('loading');
    this.offers
      .report({ companyId: this.companyId, fromDate: this.from(), toDate: this.to(), branchUid: this.branch.branchUid() })
      .subscribe({
        next: (r) => {
          this.report.set(r);
          this.state.set('idle');
        },
        error: (err: unknown) => this.state.set(failedState(err)),
      });
  }
}
