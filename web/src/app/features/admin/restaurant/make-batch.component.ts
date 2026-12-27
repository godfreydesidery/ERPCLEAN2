import { Component, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { newIdempotencyKey } from '../../../shared/idempotency-key';
import { serverMessage } from '../../../shared/server-message';
import { UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { fmtQuantity } from '../reporting/report-filter-options.service';
import { KitchenBatchService } from './kitchen-batch.service';
import { KitchenBatchDto, KitchenBatchPreviewDto } from './models/kitchen-batch.model';
import { injectItemSearch } from './restaurant-page';

/**
 * Make a batch (ADR-0085 B-4): choose the item and how many, see what it takes from stock, change
 * what was really used, save. The server refuses a batch when an ingredient is short.
 */
@Component({
  selector: 'app-make-batch',
  imports: [FormsModule, UidPickerComponent],
  templateUrl: './make-batch.component.html',
})
export class MakeBatchComponent {
  private readonly batches = inject(KitchenBatchService);

  readonly branchUid = input.required<string>();
  readonly made = output<KitchenBatchDto>();
  readonly cancelled = output<void>();

  readonly productUid = signal('');
  readonly quantity = signal<number | null>(null);
  readonly lotNumber = signal('');
  readonly expiryDate = signal('');
  readonly note = signal('');

  readonly preview = signal<KitchenBatchPreviewDto | null>(null);
  /** What the cook used of each ingredient; starts as what the recipe says. */
  readonly used = signal<Readonly<Record<string, number | null>>>({});
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  readonly lines = computed(() =>
    (this.preview()?.lines ?? []).map((l) => {
      const used = this.used()[l.productUid] ?? null;
      return { ...l, used, missing: Math.max(0, (used ?? 0) - l.onHand) };
    }),
  );
  readonly isShort = computed(() => this.lines().some((l) => l.missing > 0));

  readonly searchItems = injectItemSearch((p) => p.madeInBatches === true);
  protected readonly qty = fmtQuantity;
  /** One key for this entry, so a retry after a lost answer does not make a second batch. */
  private readonly key = newIdempotencyKey('batch');

  onProduct(uid: string): void {
    this.productUid.set(uid);
    this.preview.set(null);
  }

  onQuantity(quantity: number | null): void {
    this.quantity.set(quantity);
    this.preview.set(null);
  }

  setUsed(productUid: string, quantity: number | null): void {
    this.used.update((u) => ({ ...u, [productUid]: quantity }));
  }

  showIngredients(): void {
    if (this.busy()) return;
    const quantity = Number(this.quantity() ?? 0);
    if (!this.productUid()) {
      this.error.set('Choose the item.');
      return;
    }
    if (!(quantity > 0)) {
      this.error.set('Enter how many were made.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.batches.preview(this.productUid(), quantity, this.branchUid()).subscribe({
      next: (p) => {
        this.busy.set(false);
        this.used.set(Object.fromEntries(p.lines.map((l) => [l.productUid, l.quantity])));
        this.preview.set(p);
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.error.set(serverMessage(err, 'Could not work out the ingredients.'));
      },
    });
  }

  save(): void {
    const preview = this.preview();
    if (!preview) {
      this.showIngredients();
      return;
    }
    if (this.busy()) return;
    const lines = this.lines();
    const wrong = lines.find((l) => l.used === null || !(l.used >= 0));
    if (wrong) {
      this.error.set(`Enter how much ${wrong.productName} was used.`);
      return;
    }
    if (this.isShort()) {
      this.error.set('There is not enough of the ingredients marked above.');
      return;
    }
    const changed = lines.some((l) => l.used !== l.quantity);
    const lot = this.lotNumber().trim();
    const note = this.note().trim();
    this.busy.set(true);
    this.error.set(null);
    this.batches
      .make({
        branchUid: this.branchUid() || null,
        productUid: preview.productUid,
        quantity: Number(this.quantity()),
        ...(changed
          ? {
              lines: lines
                .filter((l) => (l.used ?? 0) > 0)
                .map((l) => ({ productUid: l.productUid, quantity: l.used ?? 0 })),
            }
          : {}),
        ...(lot ? { lotNumber: lot } : {}),
        ...(this.expiryDate() ? { expiryDate: this.expiryDate() } : {}),
        ...(note ? { note } : {}),
        idempotencyKey: this.key,
      })
      .subscribe({
        next: (batch) => {
          this.busy.set(false);
          this.made.emit(batch);
        },
        error: (err: unknown) => {
          this.busy.set(false);
          this.error.set(serverMessage(err, 'Could not save the batch.'));
        },
      });
  }
}
