import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { ExportFormat } from '../reporting/models/reporting.model';
import {
  ReportFilterOptionsService,
  firstOfMonthIso,
  serverMessage,
  todayIso,
} from '../reporting/report-filter-options.service';
import { downloadBlob } from '../reporting/reporting.utils';
import { ServiceReportKind } from './models/service-report.model';
import { PageState, RestaurantStateComponent, failedState } from './restaurant-page';
import {
  NO_DEPARTMENT,
  RestaurantItemFilterOptionsService,
} from './restaurant-item-filter-options.service';
import { ServiceReportService } from './service-report.service';
import { ServiceReportView } from './service-report.view';

const TABS: readonly { kind: ServiceReportKind; label: string; costOnly?: boolean }[] = [
  { kind: 'tips', label: 'Tips' },
  { kind: 'deliveries', label: 'Deliveries' },
  { kind: 'reservations', label: 'Bookings' },
  { kind: 'ingredient-use', label: 'Ingredient use', costOnly: true },
  { kind: 'food-cost', label: 'Food cost', costOnly: true },
];

/**
 * Tips, deliveries, bookings, ingredient use and food cost (ADR-0085). Route:
 * /admin/restaurant/service-reports. Gated SALES.INVOICE.VIEW; the two cost reports also need
 * INVENTORY.VALUATION.VIEW, and downloads REPORT.EXPORT.
 */
@Component({
  selector: 'app-service-reports',
  imports: [FormsModule, UidPickerComponent, RestaurantStateComponent],
  templateUrl: './service-reports.component.html',
})
export class ServiceReportsComponent implements OnInit {
  private readonly api = inject(ServiceReportService);
  private readonly options = inject(ReportFilterOptionsService);
  private readonly itemOptions = inject(RestaurantItemFilterOptionsService);
  private readonly alerts = inject(AlertService);
  private readonly session = inject(SessionStore);

  readonly kind = signal<ServiceReportKind>('tips');
  readonly from = signal(firstOfMonthIso());
  readonly to = signal(todayIso());
  readonly branchUid = signal('');
  readonly category = signal('');
  readonly branchOptions = signal<UidOption[]>([]);
  readonly categoryOptions = signal<UidOption[]>([]);

  readonly state = signal<PageState>('loading');
  readonly view = signal<ServiceReportView | null>(null);
  readonly exporting = signal(false);

  readonly canExport = computed(() => this.session.hasPermission('REPORT.EXPORT'));
  readonly tabs = computed(() => {
    const cost = this.session.hasPermission('INVENTORY.VALUATION.VIEW');
    return TABS.filter((t) => cost || !t.costOnly);
  });
  readonly datesValid = computed(() => !!this.from() && !!this.to() && this.from() <= this.to());
  readonly isEmpty = computed(() => (this.view()?.tables ?? []).every((t) => t.rows.length === 0));

  /** The report being fetched; a newer one replaces it so a slow answer never lands on another tab. */
  private running: Subscription | null = null;

  ngOnInit(): void {
    const company$ = this.options.company();
    this.options.branchOptions(company$).subscribe((o) => this.branchOptions.set(o));
    this.itemOptions
      .options(company$)
      .subscribe((o) => this.categoryOptions.set(o.departments.filter((d) => d.uid !== NO_DEPARTMENT)));
    this.run();
  }

  setKind(kind: ServiceReportKind): void {
    this.kind.set(kind);
    this.run();
  }

  run(): void {
    if (!this.datesValid()) return;
    this.running?.unsubscribe();
    this.view.set(null);
    this.state.set('loading');
    this.running = this.api.report(this.kind(), this.filter()).subscribe({
      next: (view) => {
        this.view.set(view);
        this.state.set('idle');
      },
      error: (err: unknown) => this.state.set(failedState(err)),
    });
  }

  export(format: ExportFormat): void {
    if (this.exporting() || !this.datesValid()) return;
    const kind = this.kind();
    const f = this.filter();
    this.exporting.set(true);
    this.api.export(kind, f, format).subscribe({
      next: (blob) => {
        this.exporting.set(false);
        downloadBlob(blob, `${kind}_${f.from}_${f.to}.${format.toLowerCase()}`);
      },
      error: (err: unknown) => {
        this.exporting.set(false);
        this.alerts.error('Could not download the report', serverMessage(err, 'Please try again.'));
      },
    });
  }

  private filter() {
    return { from: this.from(), to: this.to(), branchUid: this.branchUid(), category: this.category() };
  }
}
