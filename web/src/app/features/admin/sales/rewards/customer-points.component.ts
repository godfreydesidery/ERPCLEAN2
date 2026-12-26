import { Component, OnInit, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../../core/auth/session.store';
import { AlertService } from '../../../../core/feedback/alert.service';
import { formatDateTime } from '../../../../shared/date.util';
import { formatMoney } from '../../../../shared/money.util';
import { serverMessage } from '../../../../shared/server-message';
import { CustomerPoints, PointsEntryType, RewardsService } from './rewards.service';

const ENTRY_LABELS: Record<PointsEntryType, string> = {
  EARNED: 'Earned',
  USED: 'Used',
  TAKEN_BACK: 'Taken back (return)',
  GIVEN_BACK: 'Given back (return)',
  EXPIRED: 'Lapsed',
  ADJUSTED: 'Corrected',
};

/**
 * A customer's points balance and history (ADR-0086). Read: CUSTOMER.VIEW; correcting the balance
 * needs CUSTOMER.POINTS.MANAGE. Hidden when the server has nothing to answer with.
 */
@Component({
  selector: 'app-customer-points',
  imports: [FormsModule],
  template: `
    @if (data(); as d) {
      <section class="erp-card mb-3" aria-labelledby="customerPointsTitle">
        <div class="erp-card__head"><h2 id="customerPointsTitle">Points</h2></div>
        <div class="erp-card__body">
          <p class="mb-2">
            <strong>{{ d.points }}</strong> points, worth <strong>{{ money(d.pointsValue) }}</strong>
          </p>
          @if (d.entries.length === 0) {
            <p class="small text-muted mb-2">No points yet.</p>
          } @else {
            <div class="erp-table-wrap">
              <table class="erp-table">
                <caption class="visually-hidden">Points history, newest first</caption>
                <thead>
                  <tr>
                    <th scope="col">When</th>
                    <th scope="col">What</th>
                    <th scope="col" class="num">Points</th>
                    <th scope="col">Reason</th>
                  </tr>
                </thead>
                <tbody>
                  @for (e of d.entries; track e.uid) {
                    <tr>
                      <td>{{ when(e.createdAt) }}</td>
                      <td>{{ labels[e.entryType] ?? e.entryType }}</td>
                      <td class="num">{{ e.points > 0 ? '+' : '' }}{{ e.points }}</td>
                      <td>{{ e.reason }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
          @if (canAdjust) {
            <form class="row g-2 align-items-end mt-1" (ngSubmit)="adjust()" aria-label="Correct the points">
              <div class="col-12 col-md-3">
                <label class="form-label small mb-1" for="pointsChange">Add or remove points</label>
                <input id="pointsChange" name="pointsChange" type="number" step="1" class="form-control"
                       aria-describedby="pointsChangeHint" [ngModel]="change()" (ngModelChange)="change.set($event)" />
              </div>
              <div class="col-12 col-md-6">
                <label class="form-label small mb-1" for="pointsReason">Why</label>
                <input id="pointsReason" name="pointsReason" class="form-control" maxlength="200" autocomplete="off"
                       [ngModel]="reason()" (ngModelChange)="reason.set($event)" />
              </div>
              <div class="col-12 col-md-3">
                <button type="submit" class="btn btn-outline-secondary" [disabled]="saving()">Correct points</button>
              </div>
              <span class="col-12 hint" id="pointsChangeHint">A minus number removes points.</span>
              @if (error(); as msg) { <p class="col-12 text-danger small mb-0" role="alert">{{ msg }}</p> }
            </form>
          }
        </div>
      </section>
    }
  `,
})
export class CustomerPointsComponent implements OnInit {
  private readonly rewards = inject(RewardsService);
  private readonly alerts = inject(AlertService);

  readonly customerUid = input.required<string>();

  readonly canAdjust = inject(SessionStore).hasPermission('CUSTOMER.POINTS.MANAGE');
  readonly data = signal<CustomerPoints | null>(null);
  readonly change = signal<number | string | null>(null);
  readonly reason = signal('');
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  protected readonly labels = ENTRY_LABELS;
  protected readonly money = formatMoney;
  protected readonly when = formatDateTime;

  ngOnInit(): void {
    this.load();
  }

  private load(): void {
    this.rewards.points(this.customerUid()).subscribe({
      next: (d) => this.data.set(d?.entries ? d : null),
      error: () => this.data.set(null),
    });
  }

  adjust(): void {
    if (this.saving()) return;
    const points = Number(this.change());
    if (!Number.isInteger(points) || points === 0) {
      this.error.set('Enter a whole number of points, not 0.');
      return;
    }
    if (!this.reason().trim()) {
      this.error.set('Say why.');
      return;
    }
    this.error.set(null);
    this.saving.set(true);
    this.rewards.adjustPoints(this.customerUid(), points, this.reason().trim()).subscribe({
      next: () => {
        this.saving.set(false);
        this.change.set(null);
        this.reason.set('');
        this.alerts.success('Points corrected');
        this.load();
      },
      error: (err: unknown) => {
        this.saving.set(false);
        this.error.set(serverMessage(err, 'Could not change the points.'));
      },
    });
  }
}
