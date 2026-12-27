import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { PageMeta } from '../../../core/api/api-response.model';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { formatDate } from '../../../shared/date.util';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { PaginatorComponent } from '../../../shared/paginator/paginator.component';
import { serverMessage } from '../../../shared/server-message';
import { PageState, RestaurantStateComponent, failedState } from '../restaurant/restaurant-page';
import { PatientDto, PatientStatus } from './pharmacy.model';
import { injectPharmacyCompany } from './pharmacy-company';
import { PharmacyService } from './pharmacy.service';
import { EmptyListComponent } from '../../../shared/empty-list/empty-list.component';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';

/** Patient search. Gated: PHARMACY.PRESCRIPTION.VIEW; adding and changing need `.RECORD`. */
@Component({
  selector: 'app-patient-list',
  imports: [RequiredFieldsDirective, EmptyListComponent, FormsModule, RouterLink, ModalComponent, PaginatorComponent, RestaurantStateComponent],
  template: `
    <section class="admin-page">
      <header class="erp-page-head">
        <div class="erp-page-head__titles">
          <h1>Patients</h1>
          <p class="subtitle">Opening a patient’s history is recorded with your name.</p>
        </div>
        @if (canRecord) {
          <div class="erp-page-head__actions">
            <button type="button" class="btn btn-primary" (click)="add()" aria-haspopup="dialog" [disabled]="!company.companyId()">
              <i class="bi bi-person-plus me-1" aria-hidden="true"></i>New patient
            </button>
          </div>
        }
      </header>

      <form class="erp-toolbar" (ngSubmit)="load(0)" role="search" aria-label="Find a patient">
        <div>
          <label class="form-label small text-muted mb-1" for="patientSearch">Name or phone</label>
          <input id="patientSearch" name="patientSearch" type="search" class="form-control" autocomplete="off"
                 [ngModel]="q()" (ngModelChange)="q.set($event)" />
        </div>
        <button type="submit" class="btn btn-outline-secondary">Search</button>
      </form>

      <app-restaurant-state [state]="state()" what="patients" />
      @if (state() === 'idle') {
        @if (rows().length === 0) {
          <app-empty-list icon="bi-people" [filtered]="!!q().trim()" (cleared)="q.set(''); load(0)">
            No patients yet.
          </app-empty-list>
        } @else {
          <div class="erp-table-wrap">
            <table class="erp-table">
              <caption class="visually-hidden">Patients</caption>
              <thead>
                <tr>
                  <th scope="col">Name</th>
                  <th scope="col">Phone</th>
                  <th scope="col">Date of birth</th>
                  <th scope="col">Status</th>
                  <th scope="col"><span class="visually-hidden">Actions</span></th>
                </tr>
              </thead>
              <tbody>
                @for (p of rows(); track p.uid) {
                  <tr>
                    <td><a [routerLink]="['/admin/pharmacy/patients/uid', p.uid]">{{ p.fullName }}</a></td>
                    <td>{{ p.phone }}</td>
                    <td>{{ p.birthDate ? date(p.birthDate) : '' }}</td>
                    <td>{{ p.status === 'ACTIVE' ? 'Active' : 'Not in use' }}</td>
                    <td>
                      @if (canRecord) {
                        <button type="button" class="btn btn-sm btn-outline-secondary" (click)="edit(p)"
                                [attr.aria-label]="'Change ' + p.fullName">Change</button>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <app-paginator [meta]="meta()" label="Patients" (pageChange)="load($event)" />
        }
      }

      @if (formOpen()) {
        <app-modal [title]="editing() ? 'Change patient' : 'New patient'" size="md" [busy]="saving()" (closed)="formOpen.set(false)">
          <form appRequiredFields (ngSubmit)="save()" aria-label="Patient">
            <div class="row g-2">
              <div class="col-12">
                <label class="form-label" for="patientName">Full name <span class="text-danger" aria-hidden="true">*</span></label>
                <input id="patientName" required name="patientName" class="form-control" maxlength="200" autocomplete="off"
                       [ngModel]="name()" (ngModelChange)="name.set($event)" />
              </div>
              <div class="col-12 col-sm-6">
                <label class="form-label" for="patientPhone">Phone</label>
                <input id="patientPhone" name="patientPhone" type="tel" class="form-control" maxlength="40" autocomplete="off"
                       [ngModel]="phone()" (ngModelChange)="phone.set($event)" />
              </div>
              <div class="col-12 col-sm-6">
                <label class="form-label" for="patientBirth">Date of birth</label>
                <input id="patientBirth" name="patientBirth" type="date" class="form-control"
                       [ngModel]="birth()" (ngModelChange)="birth.set($event)" />
              </div>
              @if (editing()) {
                <div class="col-12 col-sm-6">
                  <label class="form-label" for="patientStatus">Status</label>
                  <select id="patientStatus" name="patientStatus" class="form-select"
                          [ngModel]="status()" (ngModelChange)="status.set($event)">
                    <option value="ACTIVE">Active</option>
                    <option value="INACTIVE">Not in use</option>
                    <option value="ARCHIVED">Archived</option>
                  </select>
                </div>
              }
            </div>
            @if (error(); as msg) { <p class="text-danger small mt-2 mb-0" role="alert">{{ msg }}</p> }
            <div class="app-modal__actions">
              <button type="button" class="btn btn-outline-secondary" (click)="formOpen.set(false)" [disabled]="saving()">Close</button>
              <button type="submit" class="btn btn-primary" [disabled]="saving()">Save patient</button>
            </div>
          </form>
        </app-modal>
      }
    </section>
  `,
})
export class PatientListComponent {
  private readonly pharmacy = inject(PharmacyService);
  private readonly alerts = inject(AlertService);

  readonly canRecord = inject(SessionStore).hasPermission('PHARMACY.PRESCRIPTION.RECORD');
  readonly company = injectPharmacyCompany();
  readonly state = signal<PageState>('loading');
  readonly rows = signal<PatientDto[]>([]);
  readonly meta = signal<PageMeta | null>(null);
  readonly q = signal('');

  readonly formOpen = signal(false);
  readonly editing = signal<PatientDto | null>(null);
  readonly name = signal('');
  readonly phone = signal('');
  readonly birth = signal('');
  readonly status = signal<PatientStatus>('ACTIVE');
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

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
    this.request = this.pharmacy.patients(companyId, this.q(), page).subscribe({
      next: ({ rows, meta }) => {
        this.rows.set(rows);
        this.meta.set(meta);
        this.state.set('idle');
      },
      error: (err: unknown) => this.state.set(failedState(err)),
    });
  }

  add(): void {
    this.open(null);
  }

  edit(p: PatientDto): void {
    this.open(p);
  }

  private open(p: PatientDto | null): void {
    this.editing.set(p);
    this.name.set(p?.fullName ?? '');
    this.phone.set(p?.phone ?? '');
    this.birth.set(p?.birthDate ?? '');
    this.status.set(p?.status ?? 'ACTIVE');
    this.error.set(null);
    this.formOpen.set(true);
  }

  save(): void {
    if (this.saving()) return;
    if (!this.name().trim()) {
      this.error.set('Enter the patient’s name.');
      return;
    }
    const request = {
      companyId: this.company.companyId(),
      fullName: this.name().trim(),
      phone: this.phone().trim() || null,
      birthDate: this.birth() || null,
      status: this.status(),
    };
    const editing = this.editing();
    this.saving.set(true);
    this.error.set(null);
    (editing ? this.pharmacy.updatePatient(editing.uid, request) : this.pharmacy.createPatient(request)).subscribe({
      next: (p) => {
        this.saving.set(false);
        this.formOpen.set(false);
        this.alerts.success('Patient saved', p.fullName);
        this.load(editing ? (this.meta()?.page ?? 0) : 0);
      },
      error: (err: unknown) => {
        this.saving.set(false);
        this.error.set(serverMessage(err, 'Could not save. Please try again.'));
      },
    });
  }
}
