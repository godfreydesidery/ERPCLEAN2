import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { AppDatePipe } from '../../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../../shared/enum-label.pipe';
import { UidOption, UidPickerComponent } from '../../../../shared/uid-picker/uid-picker.component';
import { serverMessage } from '../../reporting/report-filter-options.service';
import { ProductService } from '../../products/product.service';
import { BatchContextService } from './batch-context.service';
import { BatchTraceDto } from './stock-batch.model';
import { StockBatchService } from './stock-batch.service';

/** Where a batch came from and who received it. Route: /admin/stock/batches/trace?productUid&lotNumber. */
@Component({
  selector: 'app-batch-trace',
  imports: [FormsModule, RouterLink, AppDatePipe, EnumLabelPipe, UidPickerComponent],
  templateUrl: './batch-trace.component.html',
})
export class BatchTraceComponent implements OnInit {
  private readonly batchService = inject(StockBatchService);
  private readonly context = inject(BatchContextService);
  private readonly productService = inject(ProductService);
  private readonly router = inject(Router);

  /** Query parameters, bound by the router. */
  readonly productUid = input<string>();
  readonly lotNumber = input<string>();

  readonly companyId = signal('');
  readonly fProductUid = signal('');
  readonly fLotNumber = signal('');
  readonly productSeed = signal<UidOption[]>([]);
  readonly trace = signal<BatchTraceDto | null>(null);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  readonly productName = computed(() => {
    const product = this.trace()?.product;
    if (!product) return '';
    if (typeof product === 'string') return product;
    return [product.code, product.name].filter(Boolean).join(' ');
  });

  readonly searchProducts = (q: string): Observable<readonly UidOption[]> =>
    this.context.searchProducts(this.companyId(), q);

  ngOnInit(): void {
    this.context.company().subscribe({
      next: (c) => this.companyId.set(c?.id ?? ''),
      error: () => undefined,
    });
    const uid = this.productUid() ?? '';
    const lot = this.lotNumber() ?? '';
    this.fProductUid.set(uid);
    this.fLotNumber.set(lot);
    if (uid) {
      this.productService.getByUid(uid).subscribe({
        next: (p) => this.productSeed.set([{ uid: p.uid, label: p.name, hint: p.code }]),
        error: () => undefined,
      });
    }
    if (uid && lot) this.load(uid, lot);
  }

  search(): void {
    const uid = this.fProductUid();
    const lot = this.fLotNumber().trim();
    if (!uid || !lot) {
      this.error.set('Select a product and enter the batch number.');
      return;
    }
    void this.router.navigate([], { queryParams: { productUid: uid, lotNumber: lot }, replaceUrl: true });
    this.load(uid, lot);
  }

  private load(uid: string, lot: string): void {
    this.busy.set(true);
    this.error.set(null);
    this.trace.set(null);
    this.batchService.trace(uid, lot).subscribe({
      next: (t) => {
        this.trace.set(t);
        this.busy.set(false);
      },
      error: (err: unknown) => {
        this.error.set(
          err instanceof HttpErrorResponse && err.status === 404
            ? 'No batch with this number for this product.'
            : serverMessage(err, 'Could not load the batch.'),
        );
        this.busy.set(false);
      },
    });
  }

  print(): void {
    window.print();
  }
}
