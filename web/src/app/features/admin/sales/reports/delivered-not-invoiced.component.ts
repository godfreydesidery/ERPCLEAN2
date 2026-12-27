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
import { DeliveredNotInvoicedDto, FulfilmentFilter, fmtQty } from './fulfilment-report.model';
import { FulfilmentReportService } from './fulfilment-report.service';
import { AppDatePipe } from '../../../../shared/app-date.pipe';

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/**
 * Delivered but not invoiced (S-02): confirmed deliveries whose goods have left but are not all
 * billed — delivered − invoiced per delivery line, the balance "Invoice this delivery" would bill.
 *
 * Route: /admin/reports/sales/delivered-not-invoiced. Gated SALES.DELIVERY.VIEW; export also needs
 * REPORT.EXPORT. Runs on open over every outstanding delivery.
 */
@Component({
  selector: 'app-delivered-not-invoiced',
  imports: [AppDatePipe, FormsModule, RouterLink, UidPickerComponent],
  templateUrl: './delivered-not-invoiced.component.html',
})
export class DeliveredNotInvoicedComponent implements OnInit {
  private readonly api = inject(FulfilmentReportService);
  protected readonly pickers = inject(FulfilmentPickersService);
  protected readonly session = inject(SessionStore);
  protected readonly fmtQty = fmtQty;

  readonly fromDate = signal('');
  readonly toDate = signal('');
  readonly branchUid = signal('');
  readonly customerUid = signal('');
  readonly branchOptions = signal<UidOption[]>([]);

  readonly report = signal<DeliveredNotInvoicedDto | null>(null);
  readonly state = signal<LoadState>('idle');
  readonly exporting = signal(false);
  readonly loadError = signal<string | null>(null);

  readonly canView = computed(() => this.session.hasPermission('SALES.DELIVERY.VIEW'));
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.report() === null);

  ngOnInit(): void {
    if (!this.canView()) return;
    this.pickers.branchOptions().subscribe((o) => this.branchOptions.set(o));
    this.run();
  }

  run(): void {
    if (!this.canView()) return;
    this.state.set('loading');
    this.loadError.set(null);
    this.api.deliveredNotInvoiced(this.currentFilter()).subscribe({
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
    this.api.exportDeliveredNotInvoiced(this.currentFilter(), format).subscribe({
      next: (blob) => {
        downloadBlob(blob, `delivered-not-invoiced.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: () => this.exporting.set(false),
    });
  }

  private currentFilter(): FulfilmentFilter {
    return {
      fromDate: String(this.fromDate() ?? '').trim() || null,
      toDate: String(this.toDate() ?? '').trim() || null,
      branchUid: this.branchUid() || null,
      customerUid: this.customerUid() || null,
    };
  }
}
