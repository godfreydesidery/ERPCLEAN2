import { Component, OnInit, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { AlertService } from '../../../../core/feedback/alert.service';
import { AppDatePipe } from '../../../../shared/app-date.pipe';
import { UidOption, UidPickerComponent } from '../../../../shared/uid-picker/uid-picker.component';
import { serverMessage } from '../../reporting/report-filter-options.service';
import { BatchContextService } from '../batches/batch-context.service';
import { BatchChoiceDto } from '../batches/stock-batch.model';
import { StockBatchService } from '../batches/stock-batch.service';
import { StockLocationService } from '../locations/stock-location.service';
import { WRITE_OFF_REASONS, WriteOffDto, WriteOffReason } from './write-off.model';
import { WriteOffService } from './write-off.service';

interface LineForm {
  key: number;
  productUid: string;
  seed: UidOption[];
  /** '' = no batch. */
  batchUid: string;
  quantity: string;
  batches: BatchChoiceDto[];
  unbatchedQty: number | null;
}

/** Create or edit a draft write-off. Routes: /admin/stock/write-offs/create and .../uid/:uid/edit. */
@Component({
  selector: 'app-write-off-edit',
  imports: [FormsModule, RouterLink, AppDatePipe, UidPickerComponent],
  templateUrl: './write-off-edit.component.html',
})
export class WriteOffEditComponent implements OnInit {
  private readonly writeOffs = inject(WriteOffService);
  private readonly batchService = inject(StockBatchService);
  private readonly context = inject(BatchContextService);
  private readonly locationService = inject(StockLocationService);
  private readonly alerts = inject(AlertService);
  private readonly router = inject(Router);

  readonly uid = input<string>();

  readonly state = signal<'loading' | 'idle' | 'error' | 'locked'>('idle');
  readonly companyId = signal('');
  readonly locations = signal<UidOption[]>([]);
  readonly locationUid = signal('');
  readonly reason = signal<WriteOffReason>('EXPIRY');
  readonly note = signal('');
  readonly lines = signal<LineForm[]>([]);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  protected readonly reasons = WRITE_OFF_REASONS;
  private nextKey = 0;

  readonly searchProducts = (q: string): Observable<readonly UidOption[]> =>
    this.context.searchProducts(this.companyId(), q);

  ngOnInit(): void {
    this.context.company().subscribe({
      next: (c) => this.companyId.set(c?.id ?? ''),
      error: () => this.error.set('Could not load the company.'),
    });
    const branchUid = this.context.activeBranchUid();
    if (branchUid) {
      this.locationService.activeForBranch(branchUid).subscribe({
        next: (rows) => {
          this.addLocations(rows.map((l) => ({ uid: l.uid, label: l.name, hint: l.code })));
          const main = rows.find((l) => l.isDefault);
          if (main && !this.uid() && !this.locationUid()) this.onLocation(main.uid);
        },
        error: () => this.error.set('Could not load the stock locations.'),
      });
    }
    const uid = this.uid();
    if (!uid) {
      this.addLine();
      return;
    }
    this.state.set('loading');
    this.writeOffs.getByUid(uid).subscribe({
      next: (doc) => this.fill(doc),
      error: () => this.state.set('error'),
    });
  }

  /** The draft's own location stays selectable even when it is not in the active branch's list. */
  private addLocations(options: UidOption[]): void {
    this.locations.update((current) => [...options, ...current.filter((c) => !options.some((o) => o.uid === c.uid))]);
  }

  private fill(doc: WriteOffDto): void {
    if (doc.status !== 'DRAFT') {
      this.state.set('locked');
      return;
    }
    if (!this.locations().some((l) => l.uid === doc.locationUid)) {
      this.addLocations([...this.locations(), { uid: doc.locationUid, label: doc.locationName }]);
    }
    this.locationUid.set(doc.locationUid);
    this.reason.set(doc.reason);
    this.note.set(doc.note ?? '');
    this.lines.set(
      doc.lines.map((l) => ({
        ...this.emptyLine(),
        productUid: l.productUid,
        seed: [{ uid: l.productUid, label: l.productName, hint: l.productCode }],
        batchUid: l.batchUid ?? '',
        quantity: String(l.quantity),
      })),
    );
    this.lines().forEach((l) => this.loadBatches(l.key));
    this.state.set('idle');
  }

  private emptyLine(): LineForm {
    return { key: this.nextKey++, productUid: '', seed: [], batchUid: '', quantity: '', batches: [], unbatchedQty: null };
  }

  addLine(): void {
    this.lines.update((list) => [...list, this.emptyLine()]);
  }

  removeLine(key: number): void {
    this.lines.update((list) => list.filter((l) => l.key !== key));
  }

  patch(key: number, change: Partial<LineForm>): void {
    this.lines.update((list) => list.map((l) => (l.key === key ? { ...l, ...change } : l)));
  }

  onProduct(key: number, productUid: string): void {
    this.patch(key, { productUid, batchUid: '', batches: [], unbatchedQty: null });
    this.loadBatches(key);
  }

  onLocation(locationUid: string): void {
    this.locationUid.set(locationUid);
    this.lines().forEach((l) => {
      this.patch(l.key, { batchUid: '', batches: [], unbatchedQty: null });
      this.loadBatches(l.key);
    });
  }

  private loadBatches(key: number): void {
    const line = this.lines().find((l) => l.key === key);
    const location = this.locationUid();
    if (!line?.productUid || !location) return;
    this.batchService.choices(line.productUid, location).subscribe({
      next: (c) => {
        const now = this.lines().find((l) => l.key === key);
        if (now?.productUid === line.productUid && this.locationUid() === location) {
          this.patch(key, { batches: c.batches, unbatchedQty: c.unbatchedQty });
        }
      },
      error: () => this.error.set('Could not load the batches.'),
    });
  }

  save(): void {
    if (this.saving()) return;
    const problem = this.problem();
    this.error.set(problem);
    if (problem) return;
    const request = {
      locationUid: this.locationUid(),
      reason: this.reason(),
      note: this.note().trim() || null,
      lines: this.lines().map((l) => ({
        productUid: l.productUid,
        batchUid: l.batchUid || null,
        quantity: l.quantity.trim().replace(/,/g, ''),
      })),
    };
    const uid = this.uid();
    this.saving.set(true);
    (uid ? this.writeOffs.update(uid, request) : this.writeOffs.create(request)).subscribe({
      next: (doc) => {
        this.saving.set(false);
        this.alerts.success('Write-off saved');
        void this.router.navigate(['/admin/stock/write-offs/uid', doc.uid]);
      },
      error: (err: unknown) => {
        this.saving.set(false);
        this.error.set(serverMessage(err, 'Could not save the write-off.'));
      },
    });
  }

  private problem(): string | null {
    if (!this.locationUid()) return 'Select a location.';
    if (this.lines().length === 0) return 'Add at least one line.';
    for (const [i, line] of this.lines().entries()) {
      if (!line.productUid) return `Line ${i + 1}: select a product.`;
      if (!(Number(line.quantity.trim().replace(/,/g, '')) > 0)) return `Line ${i + 1}: enter a quantity above zero.`;
    }
    return null;
  }
}
