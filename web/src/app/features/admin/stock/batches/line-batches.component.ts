import { Component, OnInit, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AppDatePipe } from '../../../../shared/app-date.pipe';
import { BatchChoicesDto, BatchPick, LineBatchDto } from './stock-batch.model';
import { StockBatchService } from './stock-batch.service';

interface PickRow {
  lotNumber: string | null;
  expiryDate: string | null;
  available: number;
  expired: boolean;
  quantity: string;
}

/** Lets the user say which batches a line takes. Quantities are in base units. */
@Component({
  selector: 'app-line-batches',
  imports: [FormsModule, AppDatePipe],
  template: `
    <fieldset class="border rounded p-2 mt-2" [disabled]="busy()">
      <legend class="float-none w-auto fs-6 px-1 mb-1">Batches for {{ product() }}</legend>
      @switch (state()) {
        @case ('loading') {
          <p class="small text-muted mb-0" aria-live="polite">Loading batches…</p>
        }
        @case ('error') {
          <p class="small text-danger mb-1" role="alert">Could not load the batches.</p>
        }
        @default {
          @if (rows().length === 0) {
            <p class="small text-muted mb-1">No batches in stock.</p>
          } @else {
            <p class="small text-muted mb-1">Total needed: {{ quantity() }}</p>
            @for (row of rows(); track $index) {
              <div class="d-flex flex-wrap align-items-center gap-2 mb-1">
                <label class="small mb-0" style="min-width:200px" [for]="fieldId() + '-' + $index">
                  {{ row.lotNumber ? 'Batch ' + row.lotNumber : 'No batch' }}
                  <span class="text-muted">
                    ({{ row.available }} in stock@if (row.expiryDate) {, expires {{ row.expiryDate | appDate }}})
                  </span>
                  @if (row.expired) {
                    <span class="status-tag status-tag--danger">Expired</span>
                  }
                </label>
                <input type="text" inputmode="decimal" class="form-control form-control-sm" style="max-width:90px"
                       autocomplete="off" [id]="fieldId() + '-' + $index"
                       [ngModel]="row.quantity" (ngModelChange)="setQuantity($index, $event)"
                       [ngModelOptions]="{ standalone: true }" />
              </div>
            }
          }
        }
      }
      @if (problem(); as msg) {
        <p class="small text-danger mb-1" role="alert">{{ msg }}</p>
      }
      <div class="d-flex flex-wrap gap-2 mt-1">
        @if (rows().length > 0) {
          <button type="button" class="btn btn-sm btn-primary" (click)="save()">Use these batches</button>
          <button type="button" class="btn btn-sm btn-outline-secondary" (click)="picked.emit([])">
            Choose automatically
          </button>
        }
        <button type="button" class="btn btn-sm btn-outline-secondary" (click)="cancelled.emit()">Close</button>
      </div>
    </fieldset>
  `,
})
export class LineBatchesComponent implements OnInit {
  private readonly batchService = inject(StockBatchService);

  readonly fieldId = input.required<string>();
  readonly product = input.required<string>();
  readonly productUid = input.required<string>();
  /** Base units the line needs. */
  readonly quantity = input.required<number>();
  readonly current = input<readonly (BatchPick | LineBatchDto)[]>([]);
  readonly busy = input(false);
  readonly picked = output<BatchPick[]>();
  readonly cancelled = output<void>();

  readonly state = signal<'loading' | 'idle' | 'error'>('loading');
  readonly rows = signal<PickRow[]>([]);
  readonly problem = signal<string | null>(null);

  ngOnInit(): void {
    this.batchService.choices(this.productUid()).subscribe({
      next: (c) => {
        this.rows.set(this.toRows(c));
        this.state.set('idle');
      },
      error: () => this.state.set('error'),
    });
  }

  private toRows(c: BatchChoicesDto): PickRow[] {
    const chosen = (lot: string | null) => {
      const hit = this.current().find((p) => p.lotNumber === lot);
      return hit ? String(hit.quantity) : '';
    };
    const rows: PickRow[] = c.batches.map((b) => ({
      lotNumber: b.lotNumber,
      expiryDate: b.expiryDate,
      available: b.qty,
      expired: b.expired,
      quantity: chosen(b.lotNumber),
    }));
    if (c.unbatchedQty > 0) {
      rows.push({ lotNumber: null, expiryDate: null, available: c.unbatchedQty, expired: false, quantity: chosen(null) });
    }
    return rows;
  }

  setQuantity(index: number, quantity: string): void {
    this.rows.update((rows) => rows.map((r, i) => (i === index ? { ...r, quantity } : r)));
    this.problem.set(null);
  }

  save(): void {
    const used = this.rows().filter((r) => r.quantity.trim() !== '' && Number(r.quantity) !== 0);
    if (used.some((r) => !(Number(r.quantity) > 0))) {
      this.problem.set('Enter quantities as numbers above zero.');
      return;
    }
    const short = used.find((r) => Number(r.quantity) > r.available);
    if (short) {
      this.problem.set(`${short.lotNumber ? 'Batch ' + short.lotNumber : 'No batch'} has only ${short.available}.`);
      return;
    }
    const total = Math.round(used.reduce((sum, r) => sum + Number(r.quantity), 0) * 1e6) / 1e6;
    if (used.length > 0 && total !== this.quantity()) {
      this.problem.set(`The batches add up to ${total}, but the line needs ${this.quantity()}.`);
      return;
    }
    this.picked.emit(used.map((r) => ({ lotNumber: r.lotNumber, quantity: r.quantity.trim() })));
  }
}
