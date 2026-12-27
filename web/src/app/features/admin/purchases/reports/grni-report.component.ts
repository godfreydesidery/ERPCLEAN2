import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../../core/auth/session.store';
import { UidOption, UidPickerComponent } from '../../../../shared/uid-picker/uid-picker.component';
import { formatReportAddress, ReportCompanyHeaderDto } from '../../models/report-company-header.model';
import { ExportFormat } from '../../reporting/models/reporting.model';
import { downloadBlob } from '../../reporting/reporting.utils';
import { GrniFilter, GrniReportDto, fmtMoney, fmtQty } from './models/purchase-report.model';
import { PurchaseReportPickersService } from './purchase-report-pickers.service';
import { PurchaseReportService } from './purchase-report.service';
import { serverMessage } from './purchase-report.utils';
import { AppDatePipe } from '../../../../shared/app-date.pipe';

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/** The codes the GRNI endpoint requires (route guard and nav use the same pair). */
export const GRNI_PERMISSIONS = ['PURCHASE.GOODS_RECEIPT.VIEW', 'AP.VIEW'] as const;

/**
 * Goods Received Not Invoiced — GRNI (B-15 / F-18): goods received on a GRN that no supplier bill
 * has claimed yet, line by line, so the accountant can chase the bills (and the input VAT only a bill
 * can claim) and reconcile GRNI at month end.
 *
 * Billed = what supplier bills past DRAFT claim against the receipt line. Values (unit cost, unbilled
 * value) come back only for a holder of INVENTORY.VALUATION.VIEW; otherwise the columns are hidden.
 *
 * Route: /admin/reports/purchases/grni. Gated PURCHASE.GOODS_RECEIPT.VIEW + AP.VIEW; export also
 * needs REPORT.EXPORT. Runs on open over every outstanding receipt.
 */
@Component({
  selector: 'app-grni-report',
  imports: [AppDatePipe, FormsModule, RouterLink, UidPickerComponent],
  templateUrl: './grni-report.component.html',
  styleUrl: './purchase-reports.scss',
})
export class GrniReportComponent implements OnInit {
  private readonly reports = inject(PurchaseReportService);
  protected readonly pickers = inject(PurchaseReportPickersService);
  protected readonly session = inject(SessionStore);

  protected readonly fmtMoney = fmtMoney;
  protected readonly fmtQty = fmtQty;

  /** Optional received-date window; blank = every outstanding receipt. */
  readonly fromDate = signal('');
  readonly toDate = signal('');
  readonly branchUid = signal('');
  readonly supplierUid = signal('');
  readonly branchOptions = signal<UidOption[]>([]);
  readonly supplierOptions = signal<UidOption[]>([]);

  readonly report = signal<GrniReportDto | null>(null);
  readonly state = signal<LoadState>('idle');
  readonly exporting = signal(false);
  readonly loadError = signal<string | null>(null);

  readonly canView = computed(() => GRNI_PERMISSIONS.every((p) => this.session.hasPermission(p)));
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.report() === null);
  /** Lines older than 30 days — the ones most worth chasing. */
  readonly staleCount = computed(() => this.report()?.rows.filter((r) => r.ageDays > 30).length ?? 0);

  ngOnInit(): void {
    if (!this.canView()) return;
    this.pickers.branchOptions().subscribe((o) => this.branchOptions.set(o));
    this.pickers.supplierSeed().subscribe((o) => this.supplierOptions.set(o));
    this.run();
  }

  run(): void {
    if (!this.canView()) return;
    this.state.set('loading');
    this.loadError.set(null);
    this.reports.grni(this.currentFilter()).subscribe({
      next: (dto) => {
        this.report.set(dto);
        this.state.set('idle');
      },
      error: (err: unknown) => {
        this.report.set(null);
        this.loadError.set(serverMessage(err));
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error');
      },
    });
  }

  export(format: ExportFormat): void {
    if (!this.canView() || this.exporting()) return;
    const f = this.currentFilter();
    this.exporting.set(true);
    this.reports.exportGrni(f, format).subscribe({
      next: (blob) => {
        downloadBlob(blob, `grni_${f.toDate ?? 'today'}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: () => this.exporting.set(false),
    });
  }

  private currentFilter(): GrniFilter {
    return {
      fromDate: String(this.fromDate() ?? '').trim() || null,
      toDate: String(this.toDate() ?? '').trim() || null,
      branchUid: this.branchUid() || null,
      supplierUid: this.supplierUid() || null,
    };
  }

  addressLine(c: ReportCompanyHeaderDto): string {
    return formatReportAddress(c);
  }
}
