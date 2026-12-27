import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { environment } from '../../../../environments/environment';
import { blobErrorMessage } from '../../../core/api/blob-error';
import { AlertService } from '../../../core/feedback/alert.service';
import { CompanyService } from '../company/company.service';
import { Company } from '../models/company.model';
import { OrganisationService } from '../organisation/organisation.service';
import { serverMessage, todayIso } from './report-filter-options.service';
import { downloadBlob } from './reporting.utils';

/** One person who can do both halves of something that should take two people. */
export interface DutyConflictDto {
  userUid: string;
  username: string;
  displayName: string | null;
  conflictCode: string;
  title: string;
  permissionA: string;
  permissionB: string;
  viaRoles: string[];
}

/**
 * Conflicting duties (ADR-0084 B-4): GET /reports/access/duty-conflicts and its CSV. AUDIT.VIEW.
 * It only informs; nothing is blocked.
 */
@Component({
  selector: 'app-duty-conflicts-report',
  imports: [FormsModule],
  templateUrl: './duty-conflicts-report.component.html',
})
export class DutyConflictsReportComponent {
  private readonly http = inject(HttpClient);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly alerts = inject(AlertService);
  private readonly url = `${environment.apiBaseUrl}/reports/access/duty-conflicts`;

  readonly companies = signal<Company[]>([]);
  readonly companyId = signal('');
  readonly search = signal('');
  readonly rows = signal<DutyConflictDto[]>([]);
  readonly state = signal<'loading' | 'idle' | 'error'>('loading');
  readonly loadError = signal('');
  readonly exporting = signal(false);

  readonly visible = computed(() => {
    const q = this.search().trim().toLowerCase();
    if (!q) return this.rows();
    return this.rows().filter((r) =>
      [r.displayName, r.username, r.title, ...r.viaRoles].some((t) => t?.toLowerCase().includes(q)),
    );
  });
  readonly people = computed(() => new Set(this.rows().map((r) => r.userUid)).size);

  constructor() {
    this.organisationService.current().subscribe({
      next: (org) =>
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.load(list[0]?.id ?? '');
          },
          error: (err: unknown) => this.failed(err),
        }),
      error: (err: unknown) => this.failed(err),
    });
  }

  load(companyId: string): void {
    this.companyId.set(companyId);
    if (!companyId) {
      this.state.set('idle');
      return;
    }
    this.state.set('loading');
    this.http.get<DutyConflictDto[]>(this.url, { params: { companyId } }).subscribe({
      next: (rows) => {
        if (companyId !== this.companyId()) return;
        this.rows.set(rows);
        this.state.set('idle');
      },
      error: (err: unknown) => this.failed(err),
    });
  }

  private failed(err: unknown): void {
    const forbidden = err instanceof HttpErrorResponse && err.status === 403;
    this.loadError.set(
      forbidden
        ? "You don't have permission to view this report."
        : serverMessage(err, 'Could not load the report. Please try again.'),
    );
    this.state.set('error');
  }

  exportCsv(): void {
    if (this.exporting() || !this.companyId()) return;
    this.exporting.set(true);
    this.http
      .get(`${this.url}/export`, { params: { companyId: this.companyId() }, responseType: 'blob' })
      .subscribe({
        next: (blob) => {
          this.exporting.set(false);
          downloadBlob(blob, `conflicting-duties_${todayIso()}.csv`);
        },
        error: (err: unknown) => {
          this.exporting.set(false);
          void blobErrorMessage(err, 'Could not download the report. Please try again.').then((message) =>
            this.alerts.error('Download failed', message),
          );
        },
      });
  }
}
