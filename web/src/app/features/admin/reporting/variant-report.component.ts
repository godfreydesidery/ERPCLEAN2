import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { ExportFormat } from './models/reporting.model';
import {
  VariantReportDto,
  VariantReportFilter,
  VariantReportRowDto,
  VariantReportValueOptionDto,
} from './models/variant-report.model';
import {
  ReportFilterOptionsService,
  firstOfMonthIso,
  fmtMoneyOrDash,
  fmtQuantity,
  serverMessage,
  todayIso,
} from './report-filter-options.service';
import { downloadBlob } from './reporting.utils';
import { VariantReportService } from './variant-report.service';
import { AppDatePipe } from '../../../shared/app-date.pipe';

type LoadState = 'idle' | 'loading' | 'error' | 'forbidden';

/**
 * Stock and Sales by Variant (#489): each variant group with its total and the split per variant,
 * with a filter by attribute value (all "64GB", all "Black").
 *
 * Stock needs STOCK.VIEW, sales need SALES.INVOICE.VIEW; either opens the screen and the other
 * side's columns are left out. The server decides (`stockVisible` / `salesVisible`) and never sends
 * the withheld figures. A dash is a group total that cannot be added up (different units).
 *
 * Route: /admin/reports/variants. Export additionally needs REPORT.EXPORT.
 */
@Component({
  selector: 'app-variant-report',
  imports: [AppDatePipe, FormsModule, UidPickerComponent],
  templateUrl: './variant-report.component.html',
  styleUrl: './variant-report.component.scss',
})
export class VariantReportComponent implements OnInit {
  private readonly api = inject(VariantReportService);
  private readonly options = inject(ReportFilterOptionsService);
  protected readonly session = inject(SessionStore);

  protected readonly fmtAmount = fmtMoneyOrDash;

  readonly fromDate = signal(firstOfMonthIso());
  readonly toDate = signal(todayIso());
  readonly branchUid = signal('');
  readonly groupSearch = signal('');
  readonly attributeValueUid = signal('');
  readonly branchOptions = signal<UidOption[]>([]);
  readonly valueOptions = signal<readonly VariantReportValueOptionDto[]>([]);

  readonly report = signal<VariantReportDto | null>(null);
  readonly state = signal<LoadState>('idle');
  readonly exporting = signal(false);
  readonly loadError = signal<string | null>(null);
  readonly exportError = signal<string | null>(null);

  readonly canSeeSales = computed(() => this.session.hasPermission('SALES.INVOICE.VIEW'));
  readonly canView = computed(() => this.canSeeSales() || this.session.hasPermission('STOCK.VIEW'));
  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));

  /** Dates belong to the sales side only; stock is always the present moment. */
  readonly datesValid = computed(() => {
    if (!this.canSeeSales()) return true;
    const from = String(this.fromDate() ?? '').trim();
    const to = String(this.toDate() ?? '').trim();
    return !!from && !!to && from <= to;
  });

  readonly columnCount = computed(() => {
    const r = this.report();
    return 3 + (r?.stockVisible ? 1 : 0) + (r?.salesVisible ? 2 : 0);
  });

  readonly hasMixedUnits = computed(() => this.report()?.groups.some((g) => g.mixedUnits) ?? false);

  /** The value filter's choices under their attribute: Colour, then Storage. */
  readonly valueGroups = computed(() => {
    const byAttribute = new Map<string, VariantReportValueOptionDto[]>();
    for (const o of this.valueOptions()) {
      byAttribute.set(o.attributeName, [...(byAttribute.get(o.attributeName) ?? []), o]);
    }
    return [...byAttribute].map(([name, values]) => ({ name, values }));
  });

  ngOnInit(): void {
    if (this.canView()) {
      this.options.branchOptions().subscribe((opts) => this.branchOptions.set(opts));
      this.run();
    }
  }

  run(): void {
    if (!this.datesValid() || this.state() === 'loading') return;
    this.state.set('loading');
    this.loadError.set(null);
    this.exportError.set(null);
    this.api.report(this.currentFilter()).subscribe({
      next: (dto) => {
        this.report.set(dto);
        this.valueOptions.set(dto.attributeOptions);
        this.state.set('idle');
      },
      error: (err: unknown) => {
        this.report.set(null);
        const forbidden = err instanceof HttpErrorResponse && err.status === 403;
        this.loadError.set(
          serverMessage(err, forbidden ? '' : 'Could not build this report. Please try again.'),
        );
        this.state.set(forbidden ? 'forbidden' : 'error');
      },
    });
  }

  export(format: ExportFormat): void {
    if (!this.datesValid() || this.exporting()) return;
    this.exporting.set(true);
    this.exportError.set(null);
    this.api.export(this.currentFilter(), format).subscribe({
      next: (blob) => {
        downloadBlob(blob, `stock-sales-by-variant_${todayIso()}.${format.toLowerCase()}`);
        this.exporting.set(false);
      },
      error: () => {
        this.exportError.set('Could not export the report. Please try again.');
        this.exporting.set(false);
      },
    });
  }

  /** One builder, so run() and export() can never disagree about what was asked for. */
  private currentFilter(): VariantReportFilter {
    const sales = this.canSeeSales();
    return {
      fromDate: sales ? String(this.fromDate() ?? '').trim() : null,
      toDate: sales ? String(this.toDate() ?? '').trim() : null,
      branchUid: this.branchUid() || null,
      groupSearch: this.groupSearch().trim() || null,
      attributeValueUid: this.attributeValueUid() || null,
    };
  }

  /** A quantity, or a dash when there is none to show (never 0, which would be a statement). */
  protected fmtQty(v: number | null): string {
    return v === null || v === undefined ? '—' : fmtQuantity(v);
  }

  protected values(row: VariantReportRowDto): string {
    return row.attributes.map((a) => a.value).join(' / ');
  }
}
