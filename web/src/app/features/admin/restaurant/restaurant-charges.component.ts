import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AlertService } from '../../../core/feedback/alert.service';
import { serverMessage } from '../../../shared/server-message';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { RestaurantSettingsDto } from './models/restaurant-service.model';
import { PageState, RestaurantStateComponent, failedState, injectItemSearch } from './restaurant-page';
import { RestaurantService } from './restaurant.service';

/** The most the server accepts as a service charge. */
const MAX_PERCENT = 30;
/** Limits of the kitchen time, as on the server; 0 = back to the usual two hours. */
const MIN_CLEAR = 5;
const MAX_CLEAR = 1440;

/** Service charge, delivery fee and kitchen screen time of one branch (ADR-0085 A-2, ADR-0091). Gated: RESTAURANT.SETUP.MANAGE. */
@Component({
  selector: 'app-restaurant-charges',
  imports: [FormsModule, UidPickerComponent, RestaurantStateComponent],
  template: `
    <div class="erp-card erp-card--overflow-visible mb-4">
      <div class="erp-card__head"><h2>Service charge, delivery fee &amp; kitchen screen</h2></div>
      <div class="erp-card__body">
        <app-restaurant-state [state]="state()" what="the settings" />
        @if (state() === 'idle') {
          <form (ngSubmit)="save()" aria-label="Service charge, delivery fee and kitchen screen">
            <p class="text-muted small">
              Each one is sold as an item, so VAT follows that item. The item must be a service that is
              not kept in stock. Put 0 to turn a charge off.
            </p>
            <div class="row g-3">
              <div class="col-sm-3">
                <label class="form-label" for="chargePercent">Service charge (%)</label>
                <input id="chargePercent" name="chargePercent" type="number" min="0" max="30" step="0.01"
                       class="form-control form-control-sm"
                       [ngModel]="percent()" (ngModelChange)="percent.set($event)" />
              </div>
              <div class="col-sm-5">
                <label class="form-label" for="chargeItem">Service charge item</label>
                <app-uid-picker id="chargeItem" name="chargeItem" placeholder="Search service item"
                                [options]="chargeSeed()" [search]="searchServices"
                                [ngModel]="chargeUid()" (ngModelChange)="chargeUid.set($event)" />
              </div>
              <div class="col-sm-4">
                <fieldset>
                  <legend class="form-label fs-6 mb-1">Added to</legend>
                  <div class="form-check">
                    <input id="chargeDineIn" name="chargeDineIn" type="checkbox" class="form-check-input"
                           [ngModel]="dineIn()" (ngModelChange)="dineIn.set($event)" />
                    <label class="form-check-label" for="chargeDineIn">Table orders</label>
                  </div>
                  <div class="form-check">
                    <input id="chargeTakeaway" name="chargeTakeaway" type="checkbox" class="form-check-input"
                           [ngModel]="takeaway()" (ngModelChange)="takeaway.set($event)" />
                    <label class="form-check-label" for="chargeTakeaway">Takeaway orders</label>
                  </div>
                </fieldset>
              </div>
              <div class="col-sm-3">
                <label class="form-label" for="feeAmount">Usual delivery fee</label>
                <input id="feeAmount" name="feeAmount" type="number" min="0" step="any"
                       class="form-control form-control-sm" aria-describedby="feeHint"
                       [ngModel]="fee()" (ngModelChange)="fee.set($event)" />
              </div>
              <div class="col-sm-5">
                <label class="form-label" for="feeItem">Delivery fee item</label>
                <app-uid-picker id="feeItem" name="feeItem" placeholder="Search service item"
                                [options]="feeSeed()" [search]="searchServices"
                                [ngModel]="feeUid()" (ngModelChange)="feeUid.set($event)" />
              </div>
            </div>
            <p id="feeHint" class="form-text small">
              The fee can be changed on each order. Deliveries never carry the service charge.
            </p>
            <div class="row g-3 mb-3">
              <div class="col-sm-5">
                <label class="form-label" for="kitchenClear">Remove paid orders from the kitchen screen after (minutes)</label>
                <input id="kitchenClear" name="kitchenClear" type="number" min="5" max="1440" step="1"
                       class="form-control form-control-sm" placeholder="120" aria-describedby="kitchenClearHint"
                       [ngModel]="kitchenClear()" (ngModelChange)="kitchenClear.set($event)" />
                <p id="kitchenClearHint" class="form-text small mb-0">
                  Counted from when the order was sent. Leave it empty for 120 minutes. Unpaid orders stay.
                </p>
              </div>
            </div>
            @if (error(); as msg) { <p class="text-danger small" role="alert">{{ msg }}</p> }
            <button type="submit" class="btn btn-primary" [disabled]="saving()">Save settings</button>
          </form>
        }
      </div>
    </div>
  `,
})
export class RestaurantChargesComponent {
  private readonly restaurant = inject(RestaurantService);
  private readonly alerts = inject(AlertService);

  readonly branchUid = input.required<string>();

  readonly state = signal<PageState>('loading');
  readonly percent = signal<number | null>(0);
  readonly dineIn = signal(true);
  readonly takeaway = signal(false);
  readonly chargeUid = signal('');
  readonly chargeSeed = signal<UidOption[]>([]);
  readonly fee = signal<number | null>(0);
  readonly feeUid = signal('');
  readonly feeSeed = signal<UidOption[]>([]);
  readonly kitchenClear = signal<number | null>(null);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  readonly searchServices = injectItemSearch((p) => p.type === 'SERVICE' && !p.stockable);

  constructor() {
    effect(() => {
      const branchUid = this.branchUid();
      untracked(() => this.load(branchUid));
    });
  }

  private load(branchUid: string): void {
    this.state.set('loading');
    this.restaurant.settings(branchUid || undefined).subscribe({
      next: (s) => {
        this.fill(s);
        this.state.set('idle');
      },
      error: (err: unknown) => this.state.set(failedState(err)),
    });
  }

  private fill(s: RestaurantSettingsDto): void {
    this.percent.set(s.serviceChargePercent);
    this.dineIn.set(s.serviceChargeDineIn);
    this.takeaway.set(s.serviceChargeTakeaway);
    this.chargeSeed.set(seed(s.serviceChargeProductUid, s.serviceChargeProductName));
    this.chargeUid.set(s.serviceChargeProductUid ?? '');
    this.fee.set(s.deliveryFeeAmount);
    this.feeSeed.set(seed(s.deliveryFeeProductUid, s.deliveryFeeProductName));
    this.feeUid.set(s.deliveryFeeProductUid ?? '');
    this.kitchenClear.set(s.kitchenPaidClearMinutes ?? null);
    this.error.set(null);
  }

  save(): void {
    if (this.saving()) return;
    const percent = Number(this.percent() ?? 0);
    const fee = Number(this.fee() ?? 0);
    const clear = Number(this.kitchenClear() ?? 0);
    const problem =
      !(percent >= 0 && percent <= MAX_PERCENT)
        ? `The service charge must be between 0 and ${MAX_PERCENT} percent.`
        : !(fee >= 0)
          ? 'The delivery fee cannot be below zero.'
          : percent > 0 && !this.chargeUid()
            ? 'Choose the item the service charge is sold as.'
            : fee > 0 && !this.feeUid()
              ? 'Choose the item the delivery fee is sold as.'
              : clear !== 0 && !(Number.isInteger(clear) && clear >= MIN_CLEAR && clear <= MAX_CLEAR)
                ? `The kitchen screen time must be a whole number from ${MIN_CLEAR} to ${MAX_CLEAR} minutes.`
                : null;
    this.error.set(problem);
    if (problem) return;
    this.saving.set(true);
    this.restaurant
      .saveSettings(
        {
          serviceChargePercent: percent,
          serviceChargeDineIn: this.dineIn(),
          serviceChargeTakeaway: this.takeaway(),
          serviceChargeProductUid: this.chargeUid(),
          deliveryFeeAmount: fee,
          deliveryFeeProductUid: this.feeUid(),
          kitchenPaidClearMinutes: clear,
        },
        this.branchUid() || undefined,
      )
      .subscribe({
        next: (s) => {
          this.saving.set(false);
          this.fill(s);
          this.alerts.success('Settings saved');
        },
        error: (err: unknown) => {
          this.saving.set(false);
          this.error.set(serverMessage(err, 'Could not save the settings.'));
        },
      });
  }
}

function seed(uid: string | null, name: string | null): UidOption[] {
  return uid ? [{ uid, label: name ?? 'Chosen item' }] : [];
}
