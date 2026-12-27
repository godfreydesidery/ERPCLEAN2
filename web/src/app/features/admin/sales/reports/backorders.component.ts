import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../../core/auth/session.store';
import { UidOption, UidPickerComponent } from '../../../../shared/uid-picker/uid-picker.component';
import { ExportFormat } from '../../reporting/models/reporting.model';
import { serverMessage } from '../../reporting/report-filter-options.service';
import { downloadBlob } from '../../reporting/reporting.utils';
import { FulfilmentPickersService } from './fulfilment-pickers.service';
import { BackorderReportDto, BackorderRowDto, FulfilmentFilter, fmtQty } from './fulfilment-report.model';
import { FulfilmentReportService } from './fulfilment-report.service';
import { AppDatePipe } from '../../../../shared/app-date.pipe';

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/**
 * Backorders (PSL-09): open sales-order lines with quantity still to deliver, next to the stock on
 * hand at the order's branch — so the office sees what could ship today and what waits for stock.
 *
 * Route: /admin/reports/sales/backorders. Gated SALES.ORDER.VIEW; export also needs REPORT.EXPORT.
 * Runs on open over every open order.
 */
@Component({
  selector: 'app-backorders',
  imports: [AppDatePipe, FormsModule, RouterLink, UidPickerComponent],
  templateUrl: './backorders.component.html',
})
export class BackordersComponent implements OnInit {
  private readonly api = inject(FulfilmentReportService);
  protected readonly pickers = inject(FulfilmentPickersService);
  protected readonly session = inject(SessionStore);
  protected readonly fmtQty = fmtQty;

  readonly branchUid = signal('');
  readonly customerUid = signal('');
  readonly branchOptions = signal<UidOption[]>([]);

  readonly report = signal<BackorderReportDto | null>(null);
  readonly state = signal<LoadState>('idle');
  readonly exporting = signal(false);
  readonly loadError = signal<string | null>(null);

  readonly canView = computed(() => this.session.hasPermission('SALES.ORDER.VIEW'));
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.report() === null);
  /** Lines the branch holds enough stock to ship in full now. */
  readonly shippableCount = computed(
    () => (this.report()?.rows ?? []).filter((r) => this.canShip(r)).length,
  );

  ngOnInit(): void {
    if (!this.canView()) return;
    this.pickers.branchOptions().subscribe((o) => this.branchOptions.set(o));
    this.run();
  }

  run(): void {
    if (!this.canView()) return;
    this.state.set('loading');
    this.loadError.set(null);
    this.api.backorders(this.currentFilter()).subscribe({
      next: (dto) => {
        this.report.set(dto);
        this.state.set('idle');
      },
      error: (err: unknown) => {
        this.report.set(null);
        this.loadError.set(serverMessage(err, 'Could not build the list. Please try again.'));
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error');
      },
    });
  }

  export(format: ExportFormat): void {
    if (!this.canView() || this.exporting()) return;
    this.exporting.set(true);
    this.api.exportBackorders(this.currentFilter(), format).subscribe({
      next: (blob) => {
        downloadBlob(blob, `backorders.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: () => this.exporting.set(false),
    });
  }

  canShip(row: BackorderRowDto): boolean {
    return row.onHandQty !== null && +row.onHandQty >= +row.outstandingQty;
  }

  private currentFilter(): FulfilmentFilter {
    return {
      branchUid: this.branchUid() || null,
      customerUid: this.customerUid() || null,
    };
  }
}
