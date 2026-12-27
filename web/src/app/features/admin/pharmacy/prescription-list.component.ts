import { Component, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { PageMeta } from '../../../core/api/api-response.model';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { formatDate, todayLocal } from '../../../shared/date.util';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';
import { PageState, RestaurantStateComponent, failedState } from '../restaurant/restaurant-page';
import { PrescriptionDto } from './pharmacy.model';
import { injectPharmacyCompany } from './pharmacy-company';
import { PharmacyService } from './pharmacy.service';
import { PrescriptionFormComponent } from './prescription-form.component';
import { EmptyListComponent } from '../../../shared/empty-list/empty-list.component';

/** Prescriptions on file (ADR-0087). Gated: PHARMACY.PRESCRIPTION.VIEW; recording needs `.RECORD`. */
@Component({
  selector: 'app-prescription-list',
  imports: [EmptyListComponent, FormsModule, RouterLink, PaginatorComponent, PrescriptionFormComponent, RestaurantStateComponent],
  template: `
    <section class="admin-page">
      <header class="erp-page-head">
        <div class="erp-page-head__titles">
          <h1>Prescriptions</h1>
          <p class="subtitle">What has been prescribed, and what is still to be given.</p>
        </div>
        @if (canRecord) {
          <div class="erp-page-head__actions">
            <button type="button" class="btn btn-primary" (click)="adding.set(true)" aria-haspopup="dialog"
                    [disabled]="!company.companyId()">
              <i class="bi bi-plus-lg me-1" aria-hidden="true"></i>New prescription
            </button>
          </div>
        }
      </header>

      <form class="erp-toolbar" (ngSubmit)="load(0)" role="search" aria-label="Find a prescription">
        <div>
          <label class="form-label small text-muted mb-1" for="rxSearch">Our number, paper number or patient</label>
          <input id="rxSearch" name="rxSearch" type="search" class="form-control" autocomplete="off"
                 [ngModel]="q()" (ngModelChange)="q.set($event)" />
        </div>
        <button type="submit" class="btn btn-outline-secondary">Search</button>
      </form>

      <app-restaurant-state [state]="state()" what="prescriptions" />
      @if (state() === 'idle') {
        @if (rows().length === 0) {
          <app-empty-list icon="bi-prescription2" [filtered]="!!q().trim()" (cleared)="q.set(''); load(0)">
            No prescriptions yet.
          </app-empty-list>
        } @else {
          <div class="erp-table-wrap">
            <table class="erp-table">
              <caption class="visually-hidden">Prescriptions</caption>
              <thead>
                <tr>
                  <th scope="col">Number</th>
                  <th scope="col">Patient</th>
                  <th scope="col">Prescriber</th>
                  <th scope="col">Written on</th>
                  <th scope="col">Valid until</th>
                  <th scope="col">Status</th>
                </tr>
              </thead>
              <tbody>
                @for (rx of rows(); track rx.uid) {
                  <tr>
                    <td>
                      <a [routerLink]="['/admin/pharmacy/prescriptions/uid', rx.uid]">{{ rx.prescriptionNumber }}</a>
                      @if (rx.paperNumber) { <div class="small text-muted">Paper {{ rx.paperNumber }}</div> }
                    </td>
                    <td>{{ rx.patientName }}</td>
                    <td>{{ rx.prescriberName }}</td>
                    <td>{{ date(rx.prescribedOn) }}</td>
                    <td>{{ rx.validUntil ? date(rx.validUntil) : 'No end date' }}</td>
                    <td>
                      <span class="status-tag" [class.status-tag--ok]="statusOf(rx) === 'Open'"
                            [class.status-tag--neutral]="statusOf(rx) !== 'Open'">
                        <span class="status-tag__dot"></span>{{ statusOf(rx) }}
                      </span>
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <app-paginator [meta]="meta()" label="Prescriptions" (pageChange)="load($event)" />
        }
      }

      @if (adding()) {
        <app-prescription-form [companyId]="company.companyId()" (saved)="onSaved($event)" (cancelled)="adding.set(false)" />
      }
    </section>
  `,
})
export class PrescriptionListComponent {
  private readonly pharmacy = inject(PharmacyService);
  private readonly alerts = inject(AlertService);
  private readonly router = inject(Router);

  /** `?patientUid=` — only that patient's prescriptions. */
  readonly patientUid = input<string>();

  readonly canRecord = inject(SessionStore).hasPermission('PHARMACY.PRESCRIPTION.RECORD');
  readonly company = injectPharmacyCompany();
  readonly state = signal<PageState>('loading');
  readonly rows = signal<PrescriptionDto[]>([]);
  readonly meta = signal<PageMeta | null>(null);
  readonly q = signal('');
  readonly adding = signal(false);

  protected readonly date = formatDate;
  private request?: Subscription;

  constructor() {
    this.company.start(
      () => this.load(0),
      (err) => this.state.set(failedState(err)),
    );
  }

  load(page: number): void {
    const companyId = this.company.companyId();
    if (!companyId) return;
    this.state.set('loading');
    this.request?.unsubscribe();
    this.request = this.pharmacy.prescriptions(companyId, { q: this.q(), patientUid: this.patientUid() }, page).subscribe({
      next: ({ rows, meta }) => {
        this.rows.set(rows);
        this.meta.set(meta);
        this.state.set('idle');
      },
      error: (err: unknown) => this.state.set(failedState(err)),
    });
  }

  statusOf(rx: PrescriptionDto): 'Open' | 'Cancelled' | 'Expired' | 'All given' {
    if (rx.status === 'CANCELLED') return 'Cancelled';
    if (rx.lines.length > 0 && rx.lines.every((l) => l.remainingQty <= 0)) return 'All given';
    if (rx.validUntil && rx.validUntil < todayLocal()) return 'Expired';
    return 'Open';
  }

  onSaved(rx: PrescriptionDto): void {
    this.adding.set(false);
    this.alerts.success('Prescription saved', rx.prescriptionNumber);
    void this.router.navigate(['/admin/pharmacy/prescriptions/uid', rx.uid]);
  }
}
