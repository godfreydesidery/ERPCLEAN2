import { Component, input, output } from '@angular/core';
import { FormsModule } from '@angular/forms';

/** Optional batch number and expiry date for stock coming in or going out by hand. */
@Component({
  selector: 'app-batch-fields',
  imports: [FormsModule],
  template: `
    <div class="row g-2 mb-2">
      <div class="col-sm-3">
        <label class="form-label small text-muted mb-1" [for]="fieldId() + 'Lot'">Batch number (optional)</label>
        <input class="form-control form-control-sm" maxlength="60" autocomplete="off"
               [id]="fieldId() + 'Lot'" [ngModel]="lotNumber()" (ngModelChange)="lotNumberChange.emit($event)"
               [ngModelOptions]="{ standalone: true }" [disabled]="disabled()" />
      </div>
      <div class="col-sm-3">
        <label class="form-label small text-muted mb-1" [for]="fieldId() + 'Expiry'">Expiry date (optional)</label>
        <input type="date" class="form-control form-control-sm"
               [id]="fieldId() + 'Expiry'" [ngModel]="expiryDate()" (ngModelChange)="expiryDateChange.emit($event)"
               [ngModelOptions]="{ standalone: true }" [disabled]="disabled()" />
      </div>
    </div>
  `,
})
export class BatchFieldsComponent {
  readonly fieldId = input.required<string>();
  readonly lotNumber = input('');
  readonly expiryDate = input('');
  readonly disabled = input(false);
  readonly lotNumberChange = output<string>();
  readonly expiryDateChange = output<string>();
}
