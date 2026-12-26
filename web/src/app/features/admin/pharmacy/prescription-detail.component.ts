import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { formatDate, todayLocal } from '../../../shared/date.util';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { serverMessage } from '../../../shared/server-message';
import { PageState, RestaurantStateComponent, failedState } from '../restaurant/restaurant-page';
import { MEDICINE_CLASS_LABELS, PrescriptionDto, medicineLabel } from './pharmacy.model';
import { injectPharmacyCompany } from './pharmacy-company';
import { PharmacyService } from './pharmacy.service';
import { PrescriptionFormComponent } from './prescription-form.component';

/** One prescription: what was asked for, what has been given and what is left. */
@Component({
  selector: 'app-prescription-detail',
  imports: [FormsModule, RouterLink, ModalComponent, PrescriptionFormComponent, RestaurantStateComponent],
  template: `
    <section class="admin-page">
      <p class="mb-2"><a routerLink="/admin/pharmacy/prescriptions">All prescriptions</a></p>
      <app-restaurant-state [state]="state()" what="this prescription" />
      @if (state() === 'idle' && rx(); as p) {
        <header class="erp-page-head">
          <div class="erp-page-head__titles">
            <h1>Prescription {{ p.prescriptionNumber }}</h1>
            <p class="subtitle">
              <a [routerLink]="['/admin/pharmacy/patients/uid', p.patientUid]">{{ p.patientName }}</a>
            </p>
          </div>
          @if (canRecord && p.status === 'ACTIVE') {
            <div class="erp-page-head__actions">
              @if (p.editable) {
                <button type="button" class="btn btn-outline-secondary" (click)="editing.set(true)" aria-haspopup="dialog"
                        [disabled]="!company.companyId()">Change</button>
              }
              <button type="button" class="btn btn-outline-danger" (click)="startCancel()" aria-haspopup="dialog">
                Cancel prescription
              </button>
            </div>
          }
        </header>

        @if (p.status === 'CANCELLED') {
          <p class="alert alert-warning" role="status">Cancelled: {{ p.cancelReason }}</p>
        } @else if (expired()) {
          <p class="alert alert-warning" role="status">This prescription ran out on {{ date(p.validUntil!) }}.</p>
        } @else if (!p.editable) {
          <p class="text-muted small">
            Medicine has been given on this prescription, so it cannot be changed. To correct it, cancel it and
            record it again.
          </p>
        }

        <div class="erp-card mb-3">
          <div class="erp-card__body">
            <dl class="row mb-0">
              <dt class="col-sm-3">Prescriber</dt>
              <dd class="col-sm-9">{{ p.prescriberName }}@if (p.prescriberRegNo) {, registration {{ p.prescriberRegNo }}}</dd>
              <dt class="col-sm-3">Hospital or clinic</dt>
              <dd class="col-sm-9">{{ p.facilityName || 'Not recorded' }}</dd>
              <dt class="col-sm-3">Number on the paper</dt>
              <dd class="col-sm-9">{{ p.paperNumber || 'Not recorded' }}</dd>
              <dt class="col-sm-3">Written on</dt>
              <dd class="col-sm-9">{{ date(p.prescribedOn) }}</dd>
              <dt class="col-sm-3">Valid until</dt>
              <dd class="col-sm-9">{{ p.validUntil ? date(p.validUntil) : 'No end date' }}</dd>
              <dt class="col-sm-3">Repeats</dt>
              <dd class="col-sm-9 mb-0">
                @if (p.repeatsAllowed === 0) {
                  Once only
                } @else {
                  {{ p.repeatsAllowed }} after the first@if (p.repeatIntervalDays) {, at least {{ p.repeatIntervalDays }} days apart}
                }
              </dd>
            </dl>
          </div>
        </div>

        <h2 class="h6">Medicines</h2>
        <div class="erp-table-wrap">
          <table class="erp-table">
            <caption class="visually-hidden">Medicines prescribed, given and left</caption>
            <thead>
              <tr>
                <th scope="col">Medicine</th>
                <th scope="col" class="num">Each time</th>
                <th scope="col" class="num">Allowed</th>
                <th scope="col" class="num">Given</th>
                <th scope="col" class="num">Left</th>
                <th scope="col" class="num">May be given today</th>
              </tr>
            </thead>
            <tbody>
              @for (l of p.lines; track l.uid) {
                <tr>
                  <td>
                    {{ l.productName }}
                    <div class="small text-muted">
                      {{ medicine(l) }}@if (l.medicineClass && l.medicineClass !== 'GENERAL') { ({{ classLabels[l.medicineClass] }})}
                    </div>
                    @if (l.directions) { <div class="small">{{ l.directions }}</div> }
                    @if (!l.allowEqual) { <div class="small">Only this brand</div> }
                  </td>
                  <td class="num">{{ l.qtyInBase }} {{ l.baseUnitName }}</td>
                  <td class="num">{{ l.allowedQty }}</td>
                  <td class="num">{{ l.dispensedQty }}</td>
                  <td class="num fw-semibold">{{ l.remainingQty }}</td>
                  <td class="num">
                    {{ l.availableNowQty }}
                    @if (l.nextSupplyFrom) { <div class="small text-muted">Next from {{ date(l.nextSupplyFrom) }}</div> }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>

        @if (editing()) {
          <app-prescription-form [companyId]="company.companyId()" [prescription]="p" (saved)="onSaved($event)"
                                 (cancelled)="editing.set(false)" />
        }
        @if (cancelling()) {
          <app-modal title="Cancel prescription" size="sm" [busy]="busy()" (closed)="cancelling.set(false)">
            <form (ngSubmit)="cancel()" aria-label="Cancel prescription">
              <p>Nothing more can be given on it. What was already given stays on record.</p>
              <label class="form-label" for="rxCancelReason">Reason</label>
              <input id="rxCancelReason" name="rxCancelReason" class="form-control" maxlength="255" autocomplete="off"
                     [ngModel]="reason()" (ngModelChange)="reason.set($event)" />
              @if (error(); as msg) { <p class="text-danger small mt-2 mb-0" role="alert">{{ msg }}</p> }
              <div class="app-modal__actions">
                <button type="button" class="btn btn-outline-secondary" (click)="cancelling.set(false)" [disabled]="busy()">Keep it</button>
                <button type="submit" class="btn btn-danger" [disabled]="busy()">Cancel prescription</button>
              </div>
            </form>
          </app-modal>
        }
      }
    </section>
  `,
})
export class PrescriptionDetailComponent {
  private readonly pharmacy = inject(PharmacyService);
  private readonly alerts = inject(AlertService);

  readonly uid = input.required<string>();

  readonly canRecord = inject(SessionStore).hasPermission('PHARMACY.PRESCRIPTION.RECORD');
  readonly company = injectPharmacyCompany();
  readonly state = signal<PageState>('loading');
  readonly rx = signal<PrescriptionDto | null>(null);
  readonly editing = signal(false);
  readonly cancelling = signal(false);
  readonly reason = signal('');
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  readonly expired = computed(() => {
    const until = this.rx()?.validUntil;
    return !!until && until < todayLocal();
  });

  protected readonly date = formatDate;
  protected readonly medicine = medicineLabel;
  protected readonly classLabels = MEDICINE_CLASS_LABELS;

  constructor() {
    // Only the recording buttons need the company; reading the prescription does not wait for it.
    this.company.start(
      () => undefined,
      () => undefined,
    );
    effect(() => {
      const uid = this.uid();
      untracked(() => this.load(uid));
    });
  }

  private load(uid: string): void {
    this.state.set('loading');
    this.pharmacy.prescription(uid).subscribe({
      next: (rx) => {
        this.rx.set(rx);
        this.state.set('idle');
      },
      error: (err: unknown) => this.state.set(failedState(err)),
    });
  }

  onSaved(rx: PrescriptionDto): void {
    this.editing.set(false);
    this.rx.set(rx);
    this.alerts.success('Prescription changed', rx.prescriptionNumber);
  }

  startCancel(): void {
    this.reason.set('');
    this.error.set(null);
    this.cancelling.set(true);
  }

  cancel(): void {
    if (this.busy()) return;
    const reason = this.reason().trim();
    if (!reason) {
      this.error.set('Give a reason.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.pharmacy.cancelPrescription(this.uid(), reason).subscribe({
      next: (rx) => {
        this.busy.set(false);
        this.cancelling.set(false);
        this.rx.set(rx);
        this.alerts.success('Prescription cancelled', rx.prescriptionNumber);
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.error.set(serverMessage(err, 'Could not cancel. Please try again.'));
      },
    });
  }
}
