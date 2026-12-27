import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { LeakageFeedService } from './leakage-feed.service';
import {
  LEAKAGE_TYPE_LABELS,
  LeakageEventDto,
  LeakageFeedDto,
  LeakageFeedFilter,
} from './models/leakage-feed.model';
import { ExportFormat } from './models/reporting.model';
import {
  ReportFilterOptionsService,
  firstOfMonthIso,
  fmtMoneyOrDash,
  serverMessage,
  todayIso,
} from './report-filter-options.service';
import { downloadBlob } from './reporting.utils';
import { AppDatePipe } from '../../../shared/app-date.pipe';

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/** Price and cost changes show "was → now"; every other type a value lost. */
const CHANGE_TYPES = new Set(['PRICE_CHANGE', 'COST_CHANGE']);

/**
 * Leakage feed (G-29) — one newest-first list of voided sales, returns, discounts, complimentary
 * items, cash paid out, till over/short, kitchen voids, product price and cost changes and stock
 * written off, for a date range and branch, with a count and value per type.
 *
 * Opens on the month to date. The type filter is applied on the server, so the totals and the
 * event cap follow it.
 *
 * Route: /admin/reports/leakage. Gated POS.CASHUP.VIEW (the cashier exceptions report's code);
 * export additionally REPORT.EXPORT.
 */
@Component({
  selector: 'app-leakage-feed',
  imports: [AppDatePipe, FormsModule, UidPickerComponent],
  templateUrl: './leakage-feed.component.html',
})
export class LeakageFeedComponent implements OnInit {
  private readonly api = inject(LeakageFeedService);
  private readonly options = inject(ReportFilterOptionsService);
  protected readonly session = inject(SessionStore);

  protected readonly fmtAmount = fmtMoneyOrDash;

  readonly fromDate = signal(firstOfMonthIso());
  readonly toDate = signal(todayIso());
  readonly branchUid = signal('');
  readonly typeFilter = signal('');
  readonly branchOptions = signal<UidOption[]>([]);

  readonly report = signal<LeakageFeedDto | null>(null);
  readonly state = signal<LoadState>('idle');
  readonly exporting = signal(false);
  readonly loadError = signal<string | null>(null);

  readonly typeLabels = LEAKAGE_TYPE_LABELS;
  readonly typeKeys = Object.keys(LEAKAGE_TYPE_LABELS);

  readonly canView = computed(() => this.session.hasPermission('POS.CASHUP.VIEW'));
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.report() === null);

  readonly datesValid = computed(() => {
    const from = String(this.fromDate() ?? '').trim();
    const to = String(this.toDate() ?? '').trim();
    return !!from && !!to && from <= to;
  });

  ngOnInit(): void {
    if (this.canView()) {
      this.options.branchOptions().subscribe((opts) => this.branchOptions.set(opts));
      this.run();
    }
  }

  run(): void {
    if (!this.canView() || !this.datesValid()) return;
    this.state.set('loading');
    this.loadError.set(null);
    this.api.feed(this.currentFilter()).subscribe({
      next: (dto) => {
        this.report.set(dto);
        this.state.set('idle');
      },
      error: (err: unknown) => {
        this.report.set(null);
        const forbidden = err instanceof HttpErrorResponse && err.status === 403;
        this.loadError.set(
          serverMessage(err, forbidden ? '' : 'Could not build the feed. Please try again.'),
        );
        this.state.set(forbidden ? 'forbidden' : 'error');
      },
    });
  }

  /** Show one type only (from the totals strip); the same type again shows every type. */
  showType(type: string): void {
    this.typeFilter.set(this.typeFilter() === type ? '' : type);
    this.run();
  }

  export(format: ExportFormat): void {
    if (!this.datesValid() || this.exporting()) return;
    const f = this.currentFilter();
    this.exporting.set(true);
    this.api.export(f, format).subscribe({
      next: (blob) => {
        downloadBlob(blob, `leakage-feed_${f.fromDate}_${f.toDate}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: () => this.exporting.set(false),
    });
  }

  label(type: string): string {
    return this.typeLabels[type] ?? type;
  }

  isChange(e: LeakageEventDto): boolean {
    return CHANGE_TYPES.has(e.type);
  }

  private currentFilter(): LeakageFeedFilter {
    return {
      fromDate: String(this.fromDate() ?? '').trim(),
      toDate: String(this.toDate() ?? '').trim(),
      branchUid: this.branchUid() || null,
      type: this.typeFilter() || null,
    };
  }
}
