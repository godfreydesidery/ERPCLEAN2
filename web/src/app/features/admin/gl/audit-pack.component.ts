import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { firstOfMonthLocal, todayLocal } from '../../../shared/date.util';
import { CompanyService } from '../company/company.service';
import { Company } from '../models/company.model';
import { OrganisationService } from '../organisation/organisation.service';
import { exportErrorMessage } from '../reporting/ledger-export.util';
import { downloadBlob } from '../reporting/reporting.utils';
import { GlService } from './gl.service';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';

/** One section of the pack and the permission(s) that bring it in — mirrors the server's list. */
interface PackSection {
  title: string;
  basis: string;
  permissions: string[];
}

/**
 * Audit pack (G-59, PF-12). Route: /admin/gl/audit-pack — gated GL.VIEW AND REPORT.EXPORT, the same
 * pair as GET /api/v1/gl/audit-pack/export and the nav entry.
 *
 * Downloads one Excel workbook for a period: a Contents sheet, then one sheet per report. Every
 * figure comes from the report's own screen and all of them are read as one snapshot of the books.
 * A section the user has no view permission for is left out, and the Contents sheet says so.
 */
@Component({
  selector: 'app-audit-pack',
  imports: [EnumLabelPipe, FormsModule],
  templateUrl: './audit-pack.component.html',
})
export class AuditPackComponent {
  private readonly glService = inject(GlService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  protected readonly session = inject(SessionStore);

  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  readonly fromDate = signal(firstOfMonthLocal());
  readonly toDate = signal(todayLocal());
  readonly downloading = signal(false);
  readonly error = signal<string | null>(null);

  readonly canExport = computed(
    () => this.session.hasPermission('GL.VIEW') && this.session.hasPermission('REPORT.EXPORT'),
  );

  readonly sections: PackSection[] = [
    { title: 'Trial balance', basis: 'Opening, movement and closing balances for the period.', permissions: ['GL.VIEW'] },
    { title: 'Journal day book', basis: 'Every journal line posted in the period.', permissions: ['GL.VIEW'] },
    { title: 'AR control reconciliation', basis: 'Customer balances against the AR control account, as at the end date.', permissions: ['AR.VIEW'] },
    { title: 'AP control reconciliation', basis: 'Supplier balances against the AP control account, as at the end date.', permissions: ['AP.VIEW'] },
    { title: 'Fixed asset reconciliation', basis: 'Asset register against the GL. Current figures.', permissions: ['FA.VIEW'] },
    { title: 'Inventory valuation vs GL', basis: 'Stock value against the inventory account. Current figures.', permissions: ['INVENTORY.VALUATION.VIEW'] },
    { title: 'Payroll to GL reconciliation', basis: 'Payroll runs paid in the period against their journals.', permissions: ['HR.PAYROLL.VIEW', 'GL.VIEW'] },
    { title: 'Posting exceptions', basis: 'Automatic postings in the period that failed.', permissions: ['GL.VIEW'] },
  ];

  constructor() {
    if (this.canExport()) this.loadCompanies();
  }

  /** True when this user's pack will carry the section. */
  included(s: PackSection): boolean {
    return s.permissions.every((p) => this.session.hasPermission(p));
  }

  private loadCompanies(): void {
    this.companyState.set('loading');
    this.organisationService.current().subscribe({
      next: (org) => {
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.companyState.set('idle');
            if (list.length > 0) this.selectedCompanyId.set(list[0].id);
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  download(): void {
    const companyId = this.selectedCompanyId();
    const from = String(this.fromDate() ?? '').trim();
    const to = String(this.toDate() ?? '').trim();
    if (!companyId || !from || !to || this.downloading()) return;
    if (to < from) {
      this.error.set('The end date must be on or after the start date.');
      return;
    }
    this.downloading.set(true);
    this.error.set(null);
    this.glService.exportAuditPack(companyId, from, to).subscribe({
      next: (blob) => {
        downloadBlob(blob, `audit-pack_${from}_${to}.xlsx`);
        this.downloading.set(false);
      },
      error: (err: unknown) => {
        this.downloading.set(false);
        this.error.set(exportErrorMessage(err));
      },
    });
  }
}
