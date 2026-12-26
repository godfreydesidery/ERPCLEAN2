import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { formatDate, formatDateTime } from '../../../shared/date.util';
import { PageState, RestaurantStateComponent, failedState } from '../restaurant/restaurant-page';
import { PatientHistoryDto, PrescriptionDto } from './pharmacy.model';
import { PharmacyService } from './pharmacy.service';

/** One patient's prescriptions and supplies. The server records every opening. */
@Component({
  selector: 'app-patient-history',
  imports: [RouterLink, RestaurantStateComponent],
  template: `
    <section class="admin-page">
      <p class="mb-2"><a routerLink="/admin/pharmacy/patients">All patients</a></p>
      <app-restaurant-state [state]="state()" what="this patient’s history" />
      @if (state() === 'idle' && history(); as h) {
        <header class="erp-page-head">
          <div class="erp-page-head__titles">
            <h1>{{ h.patient.fullName }}</h1>
            <p class="subtitle">
              {{ h.patient.phone || 'No phone' }}@if (h.patient.birthDate) {, born {{ date(h.patient.birthDate) }}}
            </p>
          </div>
        </header>

        <h2 class="h6">Prescriptions</h2>
        @if (h.prescriptions.length === 0) {
          <p class="text-muted">No prescriptions.</p>
        } @else {
          <div class="erp-table-wrap mb-3">
            <table class="erp-table">
              <caption class="visually-hidden">Prescriptions of this patient</caption>
              <thead>
                <tr>
                  <th scope="col">Number</th>
                  <th scope="col">Written on</th>
                  <th scope="col">Prescriber</th>
                  <th scope="col">Medicines and what is left</th>
                </tr>
              </thead>
              <tbody>
                @for (rx of h.prescriptions; track rx.uid) {
                  <tr>
                    <td>
                      <a [routerLink]="['/admin/pharmacy/prescriptions/uid', rx.uid]">{{ rx.prescriptionNumber }}</a>
                      @if (rx.status === 'CANCELLED') { <div class="small text-muted">Cancelled</div> }
                    </td>
                    <td>{{ date(rx.prescribedOn) }}</td>
                    <td>{{ rx.prescriberName }}</td>
                    <td>{{ summary(rx) }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }

        <h2 class="h6">Medicines given</h2>
        @if (h.dispenses.length === 0) {
          <p class="text-muted">Nothing given yet.</p>
        } @else {
          <div class="erp-table-wrap">
            <table class="erp-table">
              <caption class="visually-hidden">Medicines given to this patient</caption>
              <thead>
                <tr>
                  <th scope="col">When</th>
                  <th scope="col">Medicine</th>
                  <th scope="col" class="num">Quantity</th>
                  <th scope="col">Sale</th>
                  <th scope="col">Prescription</th>
                  <th scope="col">Given by</th>
                  <th scope="col">Collected by</th>
                </tr>
              </thead>
              <tbody>
                @for (d of h.dispenses; track d.uid) {
                  <tr>
                    <td>{{ dateTime(d.dispensedAt) }}</td>
                    <td>{{ d.productName }}@if (d.kind === 'REVERSAL') { <div class="small text-muted">Taken back</div> }</td>
                    <td class="num">{{ d.qtyInBase }}</td>
                    <td>{{ d.invoiceNumber }}</td>
                    <td>
                      {{ d.prescriptionNumber || 'None' }}
                      @if (d.noPrescriptionReason) {
                        <div class="small">{{ d.noPrescriptionReason }}@if (d.authorisedByName) {, allowed by {{ d.authorisedByName }}}</div>
                      }
                    </td>
                    <td>{{ d.dispensedByName }}@if (d.witnessedByName) { <div class="small text-muted">With {{ d.witnessedByName }}</div> }</td>
                    <td>{{ d.collectedByName }} {{ d.collectedByIdNo }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
      }
    </section>
  `,
})
export class PatientHistoryComponent {
  private readonly pharmacy = inject(PharmacyService);

  readonly uid = input.required<string>();
  readonly state = signal<PageState>('loading');
  readonly history = signal<PatientHistoryDto | null>(null);

  protected readonly date = formatDate;
  protected readonly dateTime = formatDateTime;

  constructor() {
    effect(() => {
      const uid = this.uid();
      untracked(() => this.load(uid));
    });
  }

  private load(uid: string): void {
    this.state.set('loading');
    this.pharmacy.patientHistory(uid).subscribe({
      next: (h) => {
        this.history.set(h);
        this.state.set('idle');
      },
      error: (err: unknown) => this.state.set(failedState(err)),
    });
  }

  summary(rx: PrescriptionDto): string {
    return rx.lines.map((l) => `${l.productName}: ${l.remainingQty} of ${l.allowedQty} left`).join('; ');
  }
}
