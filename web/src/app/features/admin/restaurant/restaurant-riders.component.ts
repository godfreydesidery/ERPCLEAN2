import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AlertService } from '../../../core/feedback/alert.service';
import { serverMessage } from '../../../shared/server-message';
import { RiderDto } from './models/restaurant-service.model';
import { PageState, RestaurantStateComponent, failedState } from './restaurant-page';
import { RestaurantService } from './restaurant.service';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';

/** The people who carry deliveries for one branch (ADR-0085 C-3). Gated: RESTAURANT.SETUP.MANAGE. */
@Component({
  selector: 'app-restaurant-riders',
  imports: [RequiredFieldsDirective, FormsModule, RestaurantStateComponent],
  template: `
    <div class="erp-card mb-4">
      <div class="erp-card__head"><h2>Riders</h2></div>
      <div class="erp-card__body">
        <app-restaurant-state [state]="state()" what="the riders" />
        @if (state() === 'idle') {
          @if (riders().length === 0) {
            <div class="erp-empty mb-3">
              <i class="bi bi-bicycle" aria-hidden="true"></i> No riders yet. Add the people who carry deliveries.
            </div>
          } @else {
            <div class="erp-table-wrap mb-3">
              <table class="erp-table">
                <caption class="visually-hidden">Riders</caption>
                <thead>
                  <tr>
                    <th scope="col">Name</th>
                    <th scope="col">Phone</th>
                    <th scope="col">Status</th>
                    <th scope="col"><span class="visually-hidden">Actions</span></th>
                  </tr>
                </thead>
                <tbody>
                  @for (r of riders(); track r.uid) {
                    <tr>
                      <td>{{ r.name }}</td>
                      <td class="text-muted">{{ r.phone ?? '—' }}</td>
                      <td>
                        <span class="status-tag" [class.status-tag--ok]="r.status === 'ACTIVE'"
                              [class.status-tag--neutral]="r.status !== 'ACTIVE'">
                          <span class="status-tag__dot"></span>{{ r.status === 'ACTIVE' ? 'Working' : 'Not working' }}
                        </span>
                      </td>
                      <td>
                        <button type="button" class="btn btn-sm btn-outline-secondary" (click)="edit(r)"
                                [attr.aria-label]="'Edit rider ' + r.name">
                          <i class="bi bi-pencil me-1" aria-hidden="true"></i>Edit
                        </button>
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }

          <form appRequiredFields (ngSubmit)="save()" aria-label="Rider">
            <h3 class="h6">{{ editUid() ? 'Edit rider' : 'Add a rider' }}</h3>
            <div class="erp-form-grid">
              <div class="erp-field">
                <label class="form-label" for="riderName">Name <span class="text-danger" aria-hidden="true">*</span></label>
                <input id="riderName" required name="riderName" type="text" class="form-control" maxlength="120" autocomplete="off"
                       [ngModel]="name()" (ngModelChange)="name.set($event)" />
              </div>
              <div class="erp-field">
                <label class="form-label" for="riderPhone">Phone</label>
                <input id="riderPhone" name="riderPhone" type="tel" class="form-control" maxlength="30" autocomplete="off"
                       [ngModel]="phone()" (ngModelChange)="phone.set($event)" />
              </div>
            </div>
            @if (editUid()) {
              <div class="form-check mt-2">
                <input id="riderActive" name="riderActive" type="checkbox" class="form-check-input"
                       [ngModel]="active()" (ngModelChange)="active.set($event)" />
                <label class="form-check-label" for="riderActive">Still working here</label>
              </div>
            }
            @if (error(); as msg) { <p class="text-danger small mt-2 mb-0" role="alert">{{ msg }}</p> }
            <div class="d-flex gap-2 mt-3">
              <button type="submit" class="btn btn-primary" [disabled]="saving()">
                {{ editUid() ? 'Save rider' : 'Add rider' }}
              </button>
              @if (editUid()) {
                <button type="button" class="btn btn-outline-secondary" (click)="reset()">Cancel</button>
              }
            </div>
          </form>
        }
      </div>
    </div>
  `,
})
export class RestaurantRidersComponent {
  private readonly restaurant = inject(RestaurantService);
  private readonly alerts = inject(AlertService);

  readonly branchUid = input.required<string>();

  readonly riders = signal<RiderDto[]>([]);
  readonly state = signal<PageState>('loading');
  readonly editUid = signal<string | null>(null);
  readonly name = signal('');
  readonly phone = signal('');
  readonly active = signal(true);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  constructor() {
    effect(() => {
      this.branchUid();
      untracked(() => {
        this.reset();
        this.load();
      });
    });
  }

  private load(): void {
    this.state.set('loading');
    this.restaurant.listRiders(this.branchUid() || undefined).subscribe({
      next: (rows) => {
        this.riders.set(rows);
        this.state.set('idle');
      },
      error: (err: unknown) => this.state.set(failedState(err)),
    });
  }

  edit(r: RiderDto): void {
    this.editUid.set(r.uid);
    this.name.set(r.name);
    this.phone.set(r.phone ?? '');
    this.active.set(r.status === 'ACTIVE');
    this.error.set(null);
  }

  reset(): void {
    this.editUid.set(null);
    this.name.set('');
    this.phone.set('');
    this.active.set(true);
    this.error.set(null);
  }

  save(): void {
    if (this.saving()) return;
    const name = this.name().trim();
    if (!name) {
      this.error.set('Enter the rider’s name.');
      return;
    }
    const editUid = this.editUid();
    const phone = this.phone().trim() || null;
    this.saving.set(true);
    this.error.set(null);
    const call = editUid
      ? this.restaurant.updateRider(editUid, { name, phone, status: this.active() ? 'ACTIVE' : 'INACTIVE' })
      : this.restaurant.createRider({ branchUid: this.branchUid() || null, name, phone });
    call.subscribe({
      next: (saved) => {
        this.saving.set(false);
        this.alerts.success(editUid ? 'Rider updated' : 'Rider added', saved.name);
        this.reset();
        this.load();
      },
      error: (err: unknown) => {
        this.saving.set(false);
        this.error.set(serverMessage(err, 'Could not save the rider.'));
      },
    });
  }
}
