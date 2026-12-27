import { Component, OnInit, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import { AlertService } from '../../../../core/feedback/alert.service';
import { serverMessage } from '../../reporting/report-filter-options.service';
import { ModalComponent } from '../../../../shared/modal/modal.component';
import { UidOption, UidPickerComponent } from '../../../../shared/uid-picker/uid-picker.component';
import { StockLocationService } from '../locations/stock-location.service';
import { BatchContextService } from './batch-context.service';
import { StockBatchService } from './stock-batch.service';
import { RequiredFieldsDirective } from '../../../../shared/required-fields/required-fields.directive';

/** Puts a batch number on stock that has none. Stock on hand does not change. */
@Component({
  selector: 'app-give-batch',
  imports: [RequiredFieldsDirective, FormsModule, ModalComponent, UidPickerComponent],
  template: `
    <app-modal title="Give a batch" size="md" [busy]="saving()" (closed)="closed.emit()">
      <form appRequiredFields (ngSubmit)="save()" aria-label="Give a batch to stock that has none">
        <div class="mb-2">
          <label class="form-label" for="giveProduct">Product</label>
          <app-uid-picker id="giveProduct" [required]="true" name="giveProduct" ariaLabel="Product" placeholder="Search product"
                          [ngModel]="productUid()" (ngModelChange)="onProduct($event)"
                          [search]="searchProducts" />
        </div>
        <div class="mb-2">
          <label class="form-label" for="giveLocation">Location</label>
          <app-uid-picker id="giveLocation" [required]="true" name="giveLocation" placeholder="Select location"
                          [options]="locations()" [ngModel]="locationUid()" (ngModelChange)="onLocation($event)" />
        </div>
        <p class="small text-muted" aria-live="polite">
          @if (unbatched() !== null) {
            In stock with no batch: <strong>{{ unbatched() }}</strong>
          }
        </p>
        <div class="row g-2">
          <div class="col-sm-6">
            <label class="form-label" for="giveLot">Batch number</label>
            <input id="giveLot" required name="giveLot" class="form-control" maxlength="60" autocomplete="off"
                   [ngModel]="lotNumber()" (ngModelChange)="lotNumber.set($event)" />
          </div>
          <div class="col-sm-6">
            <label class="form-label" for="giveQty">Quantity</label>
            <input id="giveQty" required name="giveQty" class="form-control" inputmode="decimal" autocomplete="off"
                   [ngModel]="quantity()" (ngModelChange)="quantity.set($event)" />
          </div>
          <div class="col-sm-6">
            <label class="form-label" for="giveMade">Manufactured (optional)</label>
            <input id="giveMade" name="giveMade" type="date" class="form-control"
                   [ngModel]="manufactureDate()" (ngModelChange)="manufactureDate.set($event)" />
          </div>
          <div class="col-sm-6">
            <label class="form-label" for="giveExpiry">Expires</label>
            <input id="giveExpiry" name="giveExpiry" type="date" class="form-control"
                   [ngModel]="expiryDate()" (ngModelChange)="expiryDate.set($event)" />
          </div>
          <div class="col-12">
            <label class="form-label" for="giveNote">Note (optional)</label>
            <input id="giveNote" name="giveNote" class="form-control" maxlength="200"
                   [ngModel]="note()" (ngModelChange)="note.set($event)" />
          </div>
        </div>
        @if (error(); as msg) {
          <p class="text-danger small mt-2 mb-0" role="alert">{{ msg }}</p>
        }
        <div class="app-modal__actions">
          <button type="button" class="btn btn-outline-secondary" [disabled]="saving()" (click)="closed.emit()">
            Cancel
          </button>
          <button type="submit" class="btn btn-primary" [disabled]="saving()">Save batch</button>
        </div>
      </form>
    </app-modal>
  `,
})
export class GiveBatchComponent implements OnInit {
  private readonly batchService = inject(StockBatchService);
  private readonly context = inject(BatchContextService);
  private readonly locationService = inject(StockLocationService);
  private readonly alerts = inject(AlertService);

  readonly companyId = input.required<string>();
  readonly closed = output<void>();
  readonly saved = output<void>();

  readonly productUid = signal('');
  readonly locationUid = signal('');
  readonly locations = signal<UidOption[]>([]);
  readonly unbatched = signal<number | null>(null);
  readonly lotNumber = signal('');
  readonly quantity = signal('');
  readonly manufactureDate = signal('');
  readonly expiryDate = signal('');
  readonly note = signal('');
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  readonly searchProducts = (q: string): Observable<readonly UidOption[]> =>
    this.context.searchProducts(this.companyId(), q);

  ngOnInit(): void {
    const branchUid = this.context.activeBranchUid();
    if (!branchUid) return;
    this.locationService.activeForBranch(branchUid).subscribe({
      next: (rows) => {
        this.locations.set(rows.map((l) => ({ uid: l.uid, label: l.name, hint: l.code })));
        const main = rows.find((l) => l.isDefault);
        if (main && !this.locationUid()) this.onLocation(main.uid);
      },
      error: () => this.error.set('Could not load the stock locations.'),
    });
  }

  onProduct(uid: string): void {
    this.productUid.set(uid);
    this.loadUnbatched();
  }

  onLocation(uid: string): void {
    this.locationUid.set(uid);
    this.loadUnbatched();
  }

  private loadUnbatched(): void {
    this.unbatched.set(null);
    const product = this.productUid();
    const location = this.locationUid();
    if (!product || !location) return;
    this.batchService.choices(product, location).subscribe({
      next: (c) => {
        if (this.productUid() === product && this.locationUid() === location) this.unbatched.set(c.unbatchedQty);
      },
      // Only a hint: the server refuses more than there is.
      error: () => undefined,
    });
  }

  save(): void {
    if (this.saving()) return;
    const quantity = this.quantity().trim().replace(/,/g, '');
    const problem = this.problem(quantity);
    this.error.set(problem);
    if (problem) return;
    this.saving.set(true);
    this.batchService
      .assign({
        productUid: this.productUid(),
        locationUid: this.locationUid(),
        lotNumber: this.lotNumber().trim(),
        manufactureDate: this.manufactureDate() || null,
        expiryDate: this.expiryDate() || null,
        quantity,
        note: this.note().trim() || null,
      })
      .subscribe({
        next: () => {
          this.saving.set(false);
          this.alerts.success('Batch saved');
          this.saved.emit();
        },
        error: (err: unknown) => {
          this.saving.set(false);
          this.error.set(serverMessage(err, 'Could not save the batch.'));
        },
      });
  }

  private problem(quantity: string): string | null {
    if (!this.productUid()) return 'Select a product.';
    if (!this.locationUid()) return 'Select a location.';
    if (!this.lotNumber().trim()) return 'Enter the batch number.';
    if (!(Number(quantity) > 0)) return 'Enter a quantity above zero.';
    const limit = this.unbatched();
    if (limit !== null && Number(quantity) > limit) return `Only ${limit} is in stock with no batch.`;
    return null;
  }
}
