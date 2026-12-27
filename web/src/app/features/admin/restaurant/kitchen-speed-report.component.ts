import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { ExportFormat } from '../reporting/models/reporting.model';
import {
  ReportFilterOptionsService,
  firstOfMonthIso,
  serverMessage,
  todayIso,
} from '../reporting/report-filter-options.service';
import { downloadBlob } from '../reporting/reporting.utils';
import { KitchenSpeedService } from './kitchen-speed.service';
import { KitchenSpeedDto, KitchenSpeedFilter, KitchenSpeedRowDto } from './models/kitchen-speed.model';
import { AppDatePipe } from '../../../shared/app-date.pipe';

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/**
 * Kitchen speed (RST-G27): minutes from an item being sent to the kitchen or bar until the station
 * marked it ready — average, median and slowest, per prep station and per day.
 *
 * Route: /admin/restaurant/kitchen-speed. Gated SALES.INVOICE.VIEW like the other restaurant
 * reports; export additionally REPORT.EXPORT.
 */
@Component({
  selector: 'app-kitchen-speed-report',
  imports: [AppDatePipe, FormsModule, UidPickerComponent],
  templateUrl: './kitchen-speed-report.component.html',
})
export class KitchenSpeedReportComponent implements OnInit {
  private readonly api = inject(KitchenSpeedService);
  private readonly options = inject(ReportFilterOptionsService);
  protected readonly session = inject(SessionStore);

  readonly fromDate = signal(firstOfMonthIso());
  readonly toDate = signal(todayIso());
  readonly branchUid = signal('');
  readonly branchOptions = signal<UidOption[]>([]);

  readonly report = signal<KitchenSpeedDto | null>(null);
  readonly state = signal<LoadState>('idle');
  readonly exporting = signal(false);
  readonly loadError = signal<string | null>(null);

  readonly canView = computed(() => this.session.hasPermission('SALES.INVOICE.VIEW'));
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.report() === null);
  readonly datesValid = computed(() => {
    const from = String(this.fromDate() ?? '').trim();
    const to = String(this.toDate() ?? '').trim();
    return !!from && !!to && from <= to;
  });

  ngOnInit(): void {
    if (!this.canView()) return;
    this.options.branchOptions().subscribe((o) => this.branchOptions.set(o));
    this.run();
  }

  run(): void {
    if (!this.canView() || !this.datesValid()) return;
    this.state.set('loading');
    this.loadError.set(null);
    this.api.report(this.currentFilter()).subscribe({
      next: (dto) => {
        this.report.set(dto);
        this.state.set('idle');
      },
      error: (err: unknown) => {
        this.report.set(null);
        this.loadError.set(serverMessage(err, 'Could not build the report. Please try again.'));
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error');
      },
    });
  }

  export(format: ExportFormat): void {
    if (!this.datesValid() || this.exporting()) return;
    const f = this.currentFilter();
    this.exporting.set(true);
    this.api.export(f, format).subscribe({
      next: (blob) => {
        downloadBlob(blob, `kitchen-speed_${f.fromDate}_${f.toDate}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: () => this.exporting.set(false),
    });
  }

  /** Minutes to one decimal place, or a dash when nothing was timed. */
  fmtMin(v: number | null | undefined): string {
    if (v === null || v === undefined) return '—';
    const n = +v;
    return Number.isFinite(n) ? n.toLocaleString('en-US', { maximumFractionDigits: 1 }) : '—';
  }

  notMarked(r: KitchenSpeedRowDto): number {
    return Math.max(0, +r.linesSent - +r.linesReady);
  }

  private currentFilter(): KitchenSpeedFilter {
    return {
      fromDate: String(this.fromDate() ?? '').trim(),
      toDate: String(this.toDate() ?? '').trim(),
      branchUid: this.branchUid() || null,
    };
  }
}
