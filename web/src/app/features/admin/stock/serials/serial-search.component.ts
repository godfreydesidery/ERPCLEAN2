import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AppDatePipe } from '../../../../shared/app-date.pipe';
import { todayLocal } from '../../../../shared/date.util';
import { SerialSaleDto, SerialSearchDto } from './stock-serial.model';
import { StockSerialService } from './stock-serial.service';

/**
 * "Where did this phone come from, and is it still under warranty?" (ADR-0078). Finds a unit by its
 * IMEI / serial number without knowing the product. Gate: STOCK.VIEW (the page's own guard).
 */
@Component({
  selector: 'app-serial-search',
  imports: [FormsModule, RouterLink, DecimalPipe, AppDatePipe],
  templateUrl: './serial-search.component.html',
})
export class SerialSearchComponent {
  private readonly serials = inject(StockSerialService);

  readonly number = signal('');
  readonly results = signal<SerialSearchDto[] | null>(null);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  search(): void {
    const n = this.number().trim();
    if (!n || this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    this.results.set(null);
    this.serials.search(n).subscribe({
      next: (rows) => {
        this.results.set(rows);
        this.busy.set(false);
      },
      error: (err: unknown) => {
        const errors = err instanceof HttpErrorResponse
          ? (err.error as { errors?: string[] } | null)?.errors : undefined;
        this.error.set(errors?.[0] ?? 'Could not search. Please try again.');
        this.busy.set(false);
      },
    });
  }

  saleLink(sale: SerialSaleDto): unknown[] {
    return [sale.documentType === 'INVOICE' ? '/admin/sales-invoices/uid' : '/admin/deliveries/uid',
      sale.documentUid];
  }

  statusLabel(unit: SerialSearchDto): string {
    if (unit.status === 'SOLD') return 'Sold';
    if (unit.status === 'OUT') return 'Not in stock';
    return unit.draft ? 'On a draft invoice' : 'In stock';
  }

  /** The warranty of one sale, in words. */
  warranty(sale: SerialSaleDto): 'none' | 'ended' | 'active' {
    if (!sale.warrantyUntil) return 'none';
    return sale.warrantyUntil < todayLocal() ? 'ended' : 'active';
  }
}
