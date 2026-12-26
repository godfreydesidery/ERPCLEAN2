import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AlertService } from '../../../../core/feedback/alert.service';
import { serverMessage } from '../../../../shared/server-message';
import { PageState, RestaurantStateComponent, failedState } from '../../restaurant/restaurant-page';
import { BatchContextService } from '../../stock/batches/batch-context.service';
import { RewardsService, RewardsSettings } from './rewards.service';

type NumberField =
  | 'spendPerPoint'
  | 'pointValue'
  | 'minPointsToUse'
  | 'pointsExpiryMonths'
  | 'voucherExpiryMonths';

/** Points and gift voucher settings of the company. Gated: CUSTOMER.POINTS.MANAGE. */
@Component({
  selector: 'app-rewards-settings',
  imports: [FormsModule, RestaurantStateComponent],
  template: `
    <section class="admin-page">
      <header class="erp-page-head">
        <div class="erp-page-head__titles">
          <h1>Points and Vouchers</h1>
          <p class="subtitle">Reward points for named customers, and gift vouchers sold at the till.</p>
        </div>
      </header>

      <app-restaurant-state [state]="state()" what="the settings" />
      @if (state() === 'idle' && form(); as f) {
        <p class="alert alert-warning" style="max-width:560px">
          Ask your accountant how VAT applies to points and vouchers before you switch them on.
        </p>
        <div class="erp-card" style="max-width:560px">
          <div class="erp-card__body">
            <form (ngSubmit)="save()" aria-label="Points and voucher settings">
              <fieldset class="mb-3">
                <legend class="fs-6 fw-semibold">Points</legend>
                <div class="form-check form-switch mb-2">
                  <input class="form-check-input" type="checkbox" role="switch" id="pointsEnabled" name="pointsEnabled"
                         [ngModel]="f.pointsEnabled" (ngModelChange)="set('pointsEnabled', $event)" />
                  <label class="form-check-label" for="pointsEnabled">Customers earn and use points</label>
                </div>
                <div class="row g-2">
                  <div class="col-12 col-md-6">
                    <label class="form-label" for="spendPerPoint">Money spent for 1 point</label>
                    <input id="spendPerPoint" name="spendPerPoint" type="number" min="0" step="any" class="form-control"
                           [ngModel]="f.spendPerPoint" (ngModelChange)="set('spendPerPoint', $event)" />
                  </div>
                  <div class="col-12 col-md-6">
                    <label class="form-label" for="pointValue">What 1 point is worth</label>
                    <input id="pointValue" name="pointValue" type="number" min="0" step="any" class="form-control"
                           [ngModel]="f.pointValue" (ngModelChange)="set('pointValue', $event)" />
                  </div>
                  <div class="col-12 col-md-6">
                    <label class="form-label" for="minPointsToUse">Fewest points that can be used</label>
                    <input id="minPointsToUse" name="minPointsToUse" type="number" min="0" step="1" class="form-control"
                           [ngModel]="f.minPointsToUse" (ngModelChange)="set('minPointsToUse', $event)" />
                  </div>
                  <div class="col-12 col-md-6">
                    <label class="form-label" for="pointsExpiryMonths">Months without buying before points lapse</label>
                    <input id="pointsExpiryMonths" name="pointsExpiryMonths" type="number" min="1" step="1" class="form-control"
                           [ngModel]="f.pointsExpiryMonths" (ngModelChange)="set('pointsExpiryMonths', $event)" />
                  </div>
                </div>
                @if (example(); as text) { <p class="hint mt-2 mb-0" role="status">{{ text }}</p> }
              </fieldset>

              <fieldset class="mb-3">
                <legend class="fs-6 fw-semibold">Gift vouchers</legend>
                <div class="form-check form-switch mb-2">
                  <input class="form-check-input" type="checkbox" role="switch" id="vouchersEnabled" name="vouchersEnabled"
                         [ngModel]="f.vouchersEnabled" (ngModelChange)="set('vouchersEnabled', $event)" />
                  <label class="form-check-label" for="vouchersEnabled">Sell and accept gift vouchers</label>
                </div>
                <div class="mb-2">
                  <label class="form-label" for="voucherExpiryMonths">Months a voucher stays valid</label>
                  <input id="voucherExpiryMonths" name="voucherExpiryMonths" type="number" min="1" step="1"
                         class="form-control" style="max-width:200px"
                         [ngModel]="f.voucherExpiryMonths" (ngModelChange)="set('voucherExpiryMonths', $event)" />
                </div>
                <div class="form-check form-switch">
                  <input class="form-check-input" type="checkbox" role="switch" id="refundToVoucher" name="refundToVoucher"
                         aria-describedby="refundToVoucherHint"
                         [ngModel]="f.refundToVoucher" (ngModelChange)="set('refundToVoucher', $event)" />
                  <label class="form-check-label" for="refundToVoucher">A refund may be given as a voucher</label>
                </div>
                <span class="hint" id="refundToVoucherHint">
                  Money paid by points or voucher goes back to points or voucher, never as cash.
                </span>
              </fieldset>

              @if (error(); as msg) { <p class="text-danger small" role="alert">{{ msg }}</p> }
              <button type="submit" class="btn btn-primary" [disabled]="saving()">
                {{ saving() ? 'Saving…' : 'Save settings' }}
              </button>
            </form>
          </div>
        </div>
      }
    </section>
  `,
})
export class RewardsSettingsComponent {
  private readonly rewards = inject(RewardsService);
  private readonly alerts = inject(AlertService);

  readonly state = signal<PageState>('loading');
  readonly form = signal<RewardsSettings | null>(null);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  readonly example = computed(() => {
    const f = this.form();
    if (!f || !(f.spendPerPoint > 0) || !(f.pointValue > 0)) return '';
    const spend = Number(f.spendPerPoint) * 100;
    const worth = Number(f.pointValue) * 100;
    return `A customer who spends ${spend.toLocaleString('en-US')} gets 100 points, worth ${worth.toLocaleString('en-US')}.`;
  });

  constructor() {
    inject(BatchContextService)
      .company()
      .subscribe({
        next: (company) => {
          if (!company) {
            this.state.set('error');
            return;
          }
          this.rewards.settings(company.uid).subscribe({
            next: (s) => {
              this.form.set({ ...s, companyUid: company.uid });
              this.state.set('idle');
            },
            error: (err: unknown) => this.state.set(failedState(err)),
          });
        },
        error: (err: unknown) => this.state.set(failedState(err)),
      });
  }

  set<K extends keyof RewardsSettings>(field: K, value: RewardsSettings[K]): void {
    this.form.update((f) => (f ? { ...f, [field]: value } : f));
  }

  save(): void {
    const f = this.form();
    if (!f || this.saving()) return;
    const positive: NumberField[] = ['spendPerPoint', 'pointValue', 'pointsExpiryMonths', 'voucherExpiryMonths'];
    const blank = (v: unknown): boolean => v === null || v === undefined || v === '';
    if (positive.some((k) => blank(f[k]) || !(Number(f[k]) > 0))) {
      this.error.set('Fill in every number with an amount above 0.');
      return;
    }
    if (blank(f.minPointsToUse) || !(Number(f.minPointsToUse) >= 0)) {
      this.error.set('The fewest points to use must be 0 or more.');
      return;
    }
    this.error.set(null);
    this.saving.set(true);
    this.rewards.saveSettings(f).subscribe({
      next: (saved) => {
        this.saving.set(false);
        this.form.set({ ...saved, companyUid: f.companyUid });
        this.alerts.success('Settings saved');
      },
      error: (err: unknown) => {
        this.saving.set(false);
        this.error.set(serverMessage(err, 'Could not save the settings.'));
      },
    });
  }
}
