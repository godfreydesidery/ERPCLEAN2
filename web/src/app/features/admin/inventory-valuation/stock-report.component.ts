import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';
import { formatReportAddress, ReportCompanyHeaderDto } from '../models/report-company-header.model';
import { ExportFormat } from '../reporting/models/reporting.model';
import { downloadBlob } from '../reporting/reporting.utils';
import { StockReportDto } from './models/stock-report.model';
import { StockReportService } from './stock-report.service';
import { todayLocal } from '../../../shared/date.util';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { FormsModule } from '@angular/forms';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { ReportFilterOptionsService } from '../reporting/report-filter-options.service';

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/**
 * Stock Report screen (SAM Electronix go-live). Gated INVENTORY.VALUATION.VIEW.
 *
 * Company header + a per-product table (Code | Description | Qty On Hand | Buying Price |
 * Selling Price | Value) with a bold total-value row, and PDF/Excel/CSV export. Distinct from the
 * Stock Valuation Report (avg-cost + GL reconciliation) at /admin/stock/valuation — this is the
 * plain operational print report SAM asked for at go-live.
 */
@Component({
  selector: 'app-stock-report',
  imports: [FormsModule, UidPickerComponent, AppDatePipe, RouterLink],
  templateUrl: './stock-report.component.html',
  styleUrl: './stock-report.component.scss',
})
export class StockReportComponent implements OnInit {
  private readonly stockReportService = inject(StockReportService);
  private readonly filterOptions = inject(ReportFilterOptionsService);
  protected readonly session = inject(SessionStore);

  readonly report = signal<StockReportDto | null>(null);
  readonly state = signal<LoadState>('idle');
  readonly exporting = signal(false);

  /** Empty = every branch the caller may see. */
  readonly branchUid = signal('');
  readonly branchOptions = signal<UidOption[]>([]);

  readonly canView = computed(() => this.session.hasPermission('INVENTORY.VALUATION.VIEW'));
  /** The export endpoint is gated REPORT.EXPORT server-side — distinct from the view permission. */
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.report() === null);

  ngOnInit(): void {
    if (this.canView()) {
      this.filterOptions.activeCompanyBranchOptions().subscribe((o) => this.branchOptions.set(o));
      this.load();
    }
  }

  onBranchChange(uid: string): void {
    this.branchUid.set(uid ?? '');
    this.load();
  }

  load(): void {
    this.state.set('loading');
    this.report.set(null);
    this.stockReportService.report(this.branchUid()).subscribe({
      next: (dto) => {
        this.report.set(dto);
        this.state.set('idle');
      },
      error: (err) =>
        this.state.set(
          err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error',
        ),
    });
  }

  export(format: ExportFormat): void {
    if (this.exporting()) return;
    this.exporting.set(true);
    this.stockReportService.export(format, this.branchUid()).subscribe({
      next: (blob) => {
        downloadBlob(blob, `stock-report_${this.today()}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: () => this.exporting.set(false),
    });
  }

  // ── Display helpers ────────────────────────────────────────────────────────

  /** Numeric-money guard — BigDecimal arrives as a JSON number; never call string methods on it. */
  fmtMoney(v: number | string | null | undefined): string {
    const n = +(v ?? 0);
    return Number.isFinite(n)
      ? n.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
      : '0.00';
  }

  /**
   * Quantity, in the product's BASE unit.
   *
   * K4: this used to round to 0 decimal places, so under a carton base unit 20 loose pieces
   * (0.4166… cartons) printed as "0" and the shop read it as out of stock. Up to 3 dp now — whole
   * numbers still print clean ("120", not "120.000"), and a fractional holding can no longer
   * disappear. 3 dp is the same precision the backend export uses for the movement report, so a
   * printed page and this screen agree.
   */
  fmtQty(v: number | string | null | undefined): string {
    const n = +(v ?? 0);
    return Number.isFinite(n)
      ? n.toLocaleString('en-US', { minimumFractionDigits: 0, maximumFractionDigits: 3 })
      : '0';
  }

  addressLine(c: ReportCompanyHeaderDto): string {
    return formatReportAddress(c);
  }

  private today(): string {
    return todayLocal();
  }
}
