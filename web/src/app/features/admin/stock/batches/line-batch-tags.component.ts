import { Component, input } from '@angular/core';
import { AppDatePipe } from '../../../../shared/app-date.pipe';
import { LineBatchDto } from './stock-batch.model';

/** The batches on a sale or delivery line. */
@Component({
  selector: 'app-line-batch-tags',
  imports: [AppDatePipe],
  template: `
    @for (b of batches(); track $index) {
      <span class="d-block small">
        {{ b.lotNumber ? 'Batch ' + b.lotNumber : 'No batch' }}: {{ b.quantity }}
        @if (b.expiryDate) {
          <span class="text-muted">expires {{ b.expiryDate | appDate }}</span>
        }
        @if (b.expired) {
          <span class="status-tag status-tag--danger">Expired</span>
        }
      </span>
    }
  `,
})
export class LineBatchTagsComponent {
  readonly batches = input<readonly LineBatchDto[]>([]);
}
