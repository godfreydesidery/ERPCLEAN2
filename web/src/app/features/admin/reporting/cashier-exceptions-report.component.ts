import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { CashierExceptionsService } from './cashier-exceptions.service';
import {
  CashierExceptionsFilter,
  CashierExceptionsReportDto,
  EXCEPTION_TYPE_LABELS,
} from './models/cashier-exceptions.model';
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

/**
 * Cashier exceptions (G-29) — voided sales, returns, discounts, complimentary tenders, cash paid
 * out, till over/short and kitchen voids per cashier, with the events behind the totals, so an
 * owner can see where money leaks.
 *
 * Opens on the month to date. The cashier picker is filled from the report itself (everyone with
 * an exception in the period): the full user list needs USER.VIEW.
 *
 * Route: /admin/reports/cashier-exceptions. Gated POS.CASHUP.VIEW (managers, like the cash-up);
 * export additionally REPORT.EXPORT.
 */
@Component({
  selector: 'app-cashier-exceptions-report',
  imports: [AppDatePipe, FormsModule, UidPickerComponent],
  templateUrl: './cashier-exceptions-report.component.html',
})
export class CashierExceptionsReportComponent implements OnInit {
  private readonly api = inject(CashierExceptionsService);
  private readonly options = inject(ReportFilterOptionsService);
  protected readonly session = inject(SessionStore);

  protected readonly fmtAmount = fmtMoneyOrDash;

  readonly fromDate = signal(firstOfMonthIso());
  readonly toDate = signal(todayIso());
  readonly branchUid = signal('');
  readonly cashierUid = signal('');
  readonly typeFilter = signal('');
  readonly branchOptions = signal<UidOption[]>([]);
  readonly cashierOptions = signal<UidOption[]>([]);

  readonly report = signal<CashierExceptionsReportDto | null>(null);
  readonly state = signal<LoadState>('idle');
  readonly exporting = signal(false);
  readonly loadError = signal<string | null>(null);

  readonly typeLabels = EXCEPTION_TYPE_LABELS;
  readonly typeKeys = Object.keys(EXCEPTION_TYPE_LABELS);

  readonly canView = computed(() => this.session.hasPermission('POS.CASHUP.VIEW'));
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.report() === null);

  readonly datesValid = computed(() => {
    const from = String(this.fromDate() ?? '').trim();
    const to = String(this.toDate() ?? '').trim();
    return !!from && !!to && from <= to;
  });

  /** The event list, narrowed on screen by the type picker. */
  readonly visibleEvents = computed(() => {
    const events = this.report()?.events ?? [];
    const type = this.typeFilter();
    return type ? events.filter((e) => e.type === type) : events;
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
    this.api.report(this.currentFilter()).subscribe({
      next: (dto) => {
        this.report.set(dto);
        this.cashierOptions.set(dto.cashiers.map((c) => ({ uid: c.uid, label: c.name })));
        this.state.set('idle');
      },
      error: (err: unknown) => {
        this.report.set(null);
        const forbidden = err instanceof HttpErrorResponse && err.status === 403;
        this.loadError.set(
          serverMessage(err, forbidden ? '' : 'Could not build the report. Please try again.'),
        );
        this.state.set(forbidden ? 'forbidden' : 'error');
      },
    });
  }

  export(format: ExportFormat, detail: boolean): void {
    if (!this.datesValid() || this.exporting()) return;
    const f = this.currentFilter();
    this.exporting.set(true);
    this.api.export(f, format, detail).subscribe({
      next: (blob) => {
        const name = detail ? 'cashier-exception-events' : 'cashier-exceptions';
        downloadBlob(blob, `${name}_${f.fromDate}_${f.toDate}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: () => this.exporting.set(false),
    });
  }

  label(type: string): string {
    return this.typeLabels[type] ?? type;
  }

  private currentFilter(): CashierExceptionsFilter {
    return {
      fromDate: String(this.fromDate() ?? '').trim(),
      toDate: String(this.toDate() ?? '').trim(),
      branchUid: this.branchUid() || null,
      cashierUid: this.cashierUid() || null,
    };
  }
}
