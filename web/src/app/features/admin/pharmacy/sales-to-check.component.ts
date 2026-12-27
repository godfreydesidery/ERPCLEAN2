import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { PageMeta } from '../../../core/api/api-response.model';
import { SessionStore } from '../../../core/auth/session.store';
import { addDays, formatDateTime, todayLocal } from '../../../shared/date.util';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';
import { PageState, RestaurantStateComponent, failedState } from '../restaurant/restaurant-page';
import { DispenseDto, MEDICINE_CLASS_LABELS } from './pharmacy.model';
import { injectPharmacyCompany } from './pharmacy-company';
import { PharmacyService } from './pharmacy.service';

/**
 * Prescription medicines supplied at the active branch, for the pharmacist to look over (ADR-0087).
 * Starts with the sales that had no prescription. Gated: PHARMACY.PRESCRIPTION.VIEW.
 */
@Component({
  selector: 'app-sales-to-check',
  imports: [FormsModule, RouterLink, PaginatorComponent, RestaurantStateComponent],
  template: `
    <section class="admin-page">
      <header class="erp-page-head">
        <div class="erp-page-head__titles">
          <h1>Sales for the pharmacist to check</h1>
          <p class="subtitle">Prescription medicines sold at this branch.</p>
        </div>
      </header>

      <form class="erp-toolbar" (ngSubmit)="load(0)" aria-label="Choose the sales">
        <div>
          <label class="form-label small text-muted mb-1" for="checkFrom">From</label>
          <input id="checkFrom" name="checkFrom" type="date" class="form-control"
                 [ngModel]="from()" (ngModelChange)="from.set($event)" />
        </div>
        <div>
          <label class="form-label small text-muted mb-1" for="checkTo">To</label>
          <input id="checkTo" name="checkTo" type="date" class="form-control"
                 [ngModel]="to()" (ngModelChange)="to.set($event)" />
        </div>
        <div>
          <label class="form-label small text-muted mb-1" for="checkWhich">Show</label>
          <select id="checkWhich" name="checkWhich" class="form-select"
                  [ngModel]="withoutPrescription()" (ngModelChange)="withoutPrescription.set($event); load(0)">
            <option [ngValue]="true">Sold without a prescription</option>
            <option [ngValue]="false">All supplies</option>
          </select>
        </div>
        <button type="submit" class="btn btn-outline-secondary">Show</button>
      </form>

      <app-restaurant-state [state]="state()" what="sales" />
      @if (state() === 'idle') {
        @if (rows().length === 0) {
          <div class="erp-empty"><i class="bi bi-check2-circle" aria-hidden="true"></i> Nothing to check in this period.</div>
        } @else {
          <div class="erp-table-wrap">
            <table class="erp-table">
              <caption class="visually-hidden">Medicines supplied</caption>
              <thead>
                <tr>
                  <th scope="col">When</th>
                  <th scope="col">Sale</th>
                  <th scope="col">Medicine</th>
                  <th scope="col" class="num">Quantity</th>
                  <th scope="col">Patient</th>
                  <th scope="col">Prescription</th>
                  <th scope="col">Sold by</th>
                </tr>
              </thead>
              <tbody>
                @for (d of rows(); track d.uid) {
                  <tr>
                    <td>{{ dateTime(d.dispensedAt) }}</td>
                    <td>
                      @if (canOpenSale && d.invoiceUid) {
                        <a [routerLink]="['/admin/sales-invoices/uid', d.invoiceUid]">{{ d.invoiceNumber }}</a>
                      } @else {
                        {{ d.invoiceNumber }}
                      }
                    </td>
                    <td>
                      {{ d.productName }}
                      <div class="small text-muted">{{ classLabels[d.medicineClass] }}@if (d.kind === 'REVERSAL') {, taken back}</div>
                    </td>
                    <td class="num">{{ d.qtyInBase }}</td>
                    <td>
                      @if (d.patientUid) {
                        <a [routerLink]="['/admin/pharmacy/patients/uid', d.patientUid]">{{ d.patientName }}</a>
                      } @else {
                        {{ d.patientName || 'Not recorded' }}
                      }
                      @if (d.collectedByName) { <div class="small text-muted">Collected by {{ d.collectedByName }}</div> }
                    </td>
                    <td>
                      @if (d.prescriptionUid) {
                        <a [routerLink]="['/admin/pharmacy/prescriptions/uid', d.prescriptionUid]">{{ d.prescriptionNumber }}</a>
                      } @else {
                        <span class="status-tag status-tag--warn"><span class="status-tag__dot"></span>None</span>
                        <div class="small">{{ d.noPrescriptionReason }}</div>
                        @if (d.authorisedByName) { <div class="small text-muted">Allowed by {{ d.authorisedByName }}</div> }
                      }
                    </td>
                    <td>{{ d.dispensedByName }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <app-paginator [meta]="meta()" label="Sales to check" (pageChange)="load($event)" />
        }
      }
    </section>
  `,
})
export class SalesToCheckComponent {
  private readonly pharmacy = inject(PharmacyService);

  readonly canOpenSale = inject(SessionStore).hasPermission('SALES.INVOICE.VIEW');
  readonly company = injectPharmacyCompany();
  readonly state = signal<PageState>('loading');
  readonly rows = signal<DispenseDto[]>([]);
  readonly meta = signal<PageMeta | null>(null);
  readonly from = signal(addDays(todayLocal(), -7));
  readonly to = signal(todayLocal());
  readonly withoutPrescription = signal(true);

  protected readonly dateTime = formatDateTime;
  protected readonly classLabels = MEDICINE_CLASS_LABELS;
  private request?: Subscription;

  constructor() {
    this.company.start(
      () => this.load(0),
      (err) => this.state.set(failedState(err)),
    );
  }

  load(page: number): void {
    const companyId = this.company.companyId();
    if (!companyId || !this.from() || !this.to()) return;
    this.state.set('loading');
    this.request?.unsubscribe();
    this.request = this.pharmacy
      .dispenses(companyId, { from: this.from(), to: this.to(), withoutPrescription: this.withoutPrescription() }, page)
      .subscribe({
        next: ({ rows, meta }) => {
          this.rows.set(rows);
          this.meta.set(meta);
          this.state.set('idle');
        },
        error: (err: unknown) => this.state.set(failedState(err)),
      });
  }
}
