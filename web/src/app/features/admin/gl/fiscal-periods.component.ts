import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { Company } from '../models/company.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import {
  CLOSE_REASON_MAX,
  FiscalPeriodDto,
  FiscalYearDto,
  OpenFiscalYearRequest,
  PeriodCloseCheckDto,
} from './models/gl.model';
import { GlService } from './gl.service';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';
type LoadState = 'idle' | 'loading' | 'error';

/**
 * Fiscal periods screen. Gated GL.VIEW (list), GL.PERIOD.CLOSE (close/reopen), GL.MANAGE (open year).
 * Lists periods with status badges + close/reopen actions.
 *
 * G-32 (owner ruling 2026-12-23), enforced by the server, mirrored here:
 *  - Close shows the pre-close checklist; any warning blocks the close unless the user ticks
 *    "Close anyway" and types a reason (audited with the warnings).
 *  - Reopen needs a second person: a colleague who may reopen periods types their own username and
 *    password. The person who closed the period cannot be that second person. Root may reopen alone.
 * Small "Open fiscal year" form (yearCode, startMonth, calendarYear) gated GL.MANAGE.
 */
@Component({
  selector: 'app-fiscal-periods',
  imports: [RequiredFieldsDirective, AppDatePipe, EnumLabelPipe, FormsModule, ModalComponent],
  templateUrl: './fiscal-periods.component.html',
  styleUrl: './fiscal-periods.component.scss',
})
export class FiscalPeriodsComponent {
  private readonly glService = inject(GlService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly alerts = inject(AlertService);
  protected readonly session = inject(SessionStore);

  // ── Company context ────────────────────────────────────────────────────────
  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  // ── Periods ────────────────────────────────────────────────────────────────
  readonly periods = signal<FiscalPeriodDto[]>([]);
  readonly periodsState = signal<LoadState>('idle');
  readonly rowBusyUid = signal<string | null>(null);

  // ── Close dialog (G-32): checklist; warnings block unless "Close anyway" + reason ──
  readonly closeCheckTarget = signal<FiscalPeriodDto | null>(null);
  readonly closeCheck = signal<PeriodCloseCheckDto | null>(null);
  readonly closeCheckState = signal<'loading' | 'idle' | 'error'>('idle');
  readonly closeAnyway = signal(false);
  readonly closeReason = signal('');
  readonly closing = signal(false);
  readonly closeError = signal<string | null>(null);
  readonly closeReasonMax = CLOSE_REASON_MAX;

  /** Warnings on screen; an unloaded checklist counts as "unknown" and offers the override too. */
  readonly closeHasWarnings = computed(() => (this.closeCheck()?.warnings ?? 0) > 0);
  readonly closeNeedsOverride = computed(
    () => this.closeHasWarnings() || this.closeCheckState() === 'error',
  );
  readonly canSubmitClose = computed(() => {
    if (this.closing() || this.closeCheckState() === 'loading') return false;
    if (this.closeHasWarnings() && !this.closeAnyway()) return false;
    return !this.overrideMissingReason();
  });

  /** "Close anyway" is ticked but no reason typed yet. */
  private overrideMissingReason(): boolean {
    return this.closeNeedsOverride() && this.closeAnyway() && this.closeReason().trim().length === 0;
  }

  // ── Reopen dialog (G-32): a second person approves ──────────────────────────
  readonly reopenTarget = signal<FiscalPeriodDto | null>(null);
  readonly approverUsername = signal('');
  readonly approverPassword = signal('');
  readonly reopening = signal(false);
  readonly reopenError = signal<string | null>(null);
  /** Root may reopen without a second person (audited as a root reopen). */
  readonly isRoot = computed(() => this.session.user()?.isRoot === true);

  // ── Fiscal years ──────────────────────────────────────────────────────────
  readonly fiscalYears = signal<FiscalYearDto[]>([]);
  readonly fiscalYearsState = signal<LoadState>('idle');

  // ── Open year form ─────────────────────────────────────────────────────────
  readonly showOpenYearForm = signal(false);
  readonly newYearCode = signal('');
  readonly newStartMonth = signal('1');
  readonly newCalendarYear = signal(String(new Date().getFullYear()));
  readonly openingYear = signal(false);
  readonly openYearError = signal<string | null>(null);

  readonly canView = computed(() => this.session.hasPermission('GL.VIEW'));
  readonly canClose = computed(() => this.session.hasPermission('GL.PERIOD.CLOSE'));
  readonly canManage = computed(() => this.session.hasPermission('GL.MANAGE'));

  readonly months = [
    { value: '1', label: 'January' }, { value: '2', label: 'February' },
    { value: '3', label: 'March' }, { value: '4', label: 'April' },
    { value: '5', label: 'May' }, { value: '6', label: 'June' },
    { value: '7', label: 'July' }, { value: '8', label: 'August' },
    { value: '9', label: 'September' }, { value: '10', label: 'October' },
    { value: '11', label: 'November' }, { value: '12', label: 'December' },
  ];

  constructor() {
    this.loadCompanies();
  }

  private loadCompanies(): void {
    this.companyState.set('loading');
    this.organisationService.current().subscribe({
      next: (org) => {
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.companyState.set('idle');
            if (list.length > 0) {
              this.selectedCompanyId.set(list[0].id);
              this.loadPeriods(list[0].id);
              this.loadFiscalYears(list[0].id);
            }
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  private loadPeriods(companyId: string): void {
    this.periodsState.set('loading');
    this.glService.listPeriods(companyId).subscribe({
      next: (list) => {
        this.periods.set(list);
        this.periodsState.set('idle');
      },
      error: () => this.periodsState.set('error'),
    });
  }

  private loadFiscalYears(companyId: string): void {
    this.fiscalYearsState.set('loading');
    this.glService.listFiscalYears(companyId).subscribe({
      next: (list) => {
        this.fiscalYears.set(list);
        this.fiscalYearsState.set('idle');
      },
      error: () => this.fiscalYearsState.set('error'),
    });
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    this.periods.set([]);
    this.fiscalYears.set([]);
    if (id) {
      this.loadPeriods(id);
      this.loadFiscalYears(id);
    }
  }

  // ── Period actions ─────────────────────────────────────────────────────────

  /** Opens the close dialog and runs the pre-close checklist (G-32 / INT-G26 / F-05). */
  closePeriod(period: FiscalPeriodDto): void {
    this.closeCheckTarget.set(period);
    this.closeCheck.set(null);
    this.closeCheckState.set('loading');
    this.closeAnyway.set(false);
    this.closeReason.set('');
    this.closeError.set(null);
    this.glService.getCloseCheck(period.uid).subscribe({
      next: (c) => {
        if (this.closeCheckTarget()?.uid !== period.uid) return;
        this.closeCheck.set(c);
        this.closeCheckState.set('idle');
      },
      error: () => {
        if (this.closeCheckTarget()?.uid !== period.uid) return;
        this.closeCheckState.set('error');
      },
    });
  }

  cancelClose(): void {
    if (this.closing()) return;
    this.closeCheckTarget.set(null);
    this.closeCheck.set(null);
    this.closeCheckState.set('idle');
    this.closeAnyway.set(false);
    this.closeReason.set('');
    this.closeError.set(null);
  }

  /**
   * Closes the period. With warnings the server refuses unless "Close anyway" is ticked with a
   * reason; the dialog checks the same thing first so the user is told before the round trip.
   * When the checklist could not be loaded the server still runs it, and its refusal is shown here.
   */
  confirmClose(): void {
    const period = this.closeCheckTarget();
    if (!period || this.closing()) return;
    const reason = this.closeReason().trim();
    if (this.closeHasWarnings() && !this.closeAnyway()) {
      this.closeError.set('This period has warnings. Clear them first, or tick "Close anyway" and give a reason.');
      return;
    }
    if (this.overrideMissingReason()) {
      this.closeError.set('Give a reason for closing anyway.');
      return;
    }
    const overriding = this.closeNeedsOverride() && this.closeAnyway();
    this.closing.set(true);
    this.closeError.set(null);
    this.rowBusyUid.set(period.uid);
    this.glService
      .closePeriod(period.uid, overriding ? { closeAnyway: true, reason } : {})
      .subscribe({
        next: (updated) => {
          this.closing.set(false);
          this.rowBusyUid.set(null);
          this.cancelClose();
          this.alerts.success(
            `Period ${updated.periodNo} closed`,
            overriding ? 'Closed despite warnings; the reason is kept in the audit log.' : undefined,
          );
          this.loadPeriods(this.selectedCompanyId());
        },
        error: (err) => {
          this.closing.set(false);
          this.rowBusyUid.set(null);
          this.closeError.set(this.messageFrom(err, 'Could not close the period. Please try again.'));
        },
      });
  }

  /** Opens the reopen dialog: a second person must approve (G-32). */
  reopenPeriod(period: FiscalPeriodDto): void {
    this.reopenTarget.set(period);
    this.approverUsername.set('');
    this.approverPassword.set('');
    this.reopenError.set(null);
  }

  cancelReopen(): void {
    if (this.reopening()) return;
    this.reopenTarget.set(null);
    this.approverUsername.set('');
    this.approverPassword.set('');
    this.reopenError.set(null);
  }

  confirmReopen(): void {
    const period = this.reopenTarget();
    if (!period || this.reopening()) return;
    const approverUsername = this.approverUsername().trim();
    const approverPassword = this.approverPassword();
    const hasApprover = approverUsername.length > 0 && approverPassword.length > 0;
    if (!hasApprover && !this.isRoot()) {
      this.reopenError.set('Enter the second person’s username and password.');
      return;
    }
    this.reopening.set(true);
    this.reopenError.set(null);
    this.rowBusyUid.set(period.uid);
    this.glService
      .reopenPeriod(period.uid, hasApprover ? { approverUsername, approverPassword } : {})
      .subscribe({
        next: (updated) => {
          this.reopening.set(false);
          this.rowBusyUid.set(null);
          this.cancelReopen();
          this.alerts.success(`Period ${updated.periodNo} reopened`);
          this.loadPeriods(this.selectedCompanyId());
        },
        error: (err) => {
          this.reopening.set(false);
          this.rowBusyUid.set(null);
          // Never keep a password around after a failed attempt.
          this.approverPassword.set('');
          this.reopenError.set(this.messageFrom(err, 'Could not reopen the period. Please try again.'));
        },
      });
  }

  // ── Open fiscal year ───────────────────────────────────────────────────────

  toggleOpenYearForm(): void {
    this.showOpenYearForm.update((v) => !v);
    this.openYearError.set(null);
  }

  openFiscalYear(): void {
    const companyId = this.selectedCompanyId();
    const yearCode = String(this.newYearCode() ?? '').trim();
    const startMonth = parseInt(String(this.newStartMonth() ?? '1'), 10);
    const calendarYear = parseInt(String(this.newCalendarYear() ?? ''), 10);

    if (!companyId || !yearCode) {
      this.openYearError.set('Year code is required.');
      return;
    }
    if (!calendarYear || calendarYear < 2000 || calendarYear > 2100) {
      this.openYearError.set('Enter a valid 4-digit calendar year (2000–2100).');
      return;
    }

    const company = this.companies().find((c) => c.id === companyId);
    if (!company) {
      this.openYearError.set('Could not resolve selected company.');
      return;
    }

    this.openingYear.set(true);
    this.openYearError.set(null);

    const request: OpenFiscalYearRequest = {
      companyUid: company.uid,
      yearCode,
      startMonth,
      calendarYear,
    };

    this.glService.openFiscalYear(request).subscribe({
      next: (fy) => {
        this.openingYear.set(false);
        this.showOpenYearForm.set(false);
        this.alerts.success('Fiscal year opened', fy.yearCode);
        this.newYearCode.set('');
        this.loadFiscalYears(companyId);
        this.loadPeriods(companyId);
      },
      error: (err) => {
        this.openYearError.set(this.messageFrom(err, 'Could not open fiscal year.'));
        this.openingYear.set(false);
      },
    });
  }

  // ── Display helpers ────────────────────────────────────────────────────────

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
