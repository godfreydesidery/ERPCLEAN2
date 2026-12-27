import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { SessionStore } from '../../../core/auth/session.store';
import { Company } from '../models/company.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { UidPickerComponent, UidOption } from '../../../shared/uid-picker/uid-picker.component';
import { BranchService } from '../branch/branch.service';
import { Branch } from '../models/branch.model';
import { CreatePosTillRequest, PosTillDto, UpdatePosTillRequest } from './models/pos.model';
import { PosService } from './pos.service';
import { TakingsAccountsComponent } from './takings-accounts.component';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { LookupFailure, LookupNoticeComponent, lookupFailure } from '../../../shared/lookup-access';
import { CashbankService } from '../cashbank/cashbank.service';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';
/**
 * POS Till management screen.
 * Lists tills for the selected company + branch.
 * Create and edit in a pop-up: name, branch (new till only) and the safe (ADR-0084 A-1). Deactivate, and Activate for a deactivated till.
 * Gated: POS.TILL.VIEW / POS.TILL.MANAGE.
 */
@Component({
  selector: 'app-pos-till-list',
  imports: [RequiredFieldsDirective, EnumLabelPipe, LookupNoticeComponent, ModalComponent, FormsModule, UidPickerComponent, TakingsAccountsComponent],
  templateUrl: './pos-till-list.component.html',
  styleUrl: './pos-till-list.component.scss',
})
export class PosTillListComponent {
  private readonly posService = inject(PosService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly branchService = inject(BranchService);
  private readonly cashbankService = inject(CashbankService);
  private readonly alerts = inject(AlertService);
  private readonly confirmDialog = inject(ConfirmService);
  protected readonly session = inject(SessionStore);

  // ── Company context ────────────────────────────────────────────────────────
  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly selectedCompanyUid = computed(
    () => this.companies().find((c) => c.id === this.selectedCompanyId())?.uid ?? '',
  );
  readonly companyState = signal<'loading' | 'idle' | 'error'>('loading');

  // ── Branch context ─────────────────────────────────────────────────────────
  readonly branches = signal<Branch[]>([]);
  readonly selectedBranchId = signal('');

  readonly branchOptions = computed<UidOption[]>(() =>
    this.branches().map((b) => ({ uid: b.uid, label: b.name, hint: b.code })),
  );

  // ── List state ─────────────────────────────────────────────────────────────
  readonly rows = signal<PosTillDto[]>([]);
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('idle');

  // ── Create form ────────────────────────────────────────────────────────────
  readonly showCreateForm = signal(false);
  /** The till being edited; null while the form makes a new one. */
  readonly editing = signal<PosTillDto | null>(null);
  readonly newName = signal('');
  readonly newBranchUid = signal('');
  readonly newSafeUid = signal('');
  readonly safeOptions = signal<UidOption[]>([]);
  readonly safeState = signal<'idle' | LookupFailure>('idle');
  readonly saving = signal(false);
  readonly formError = signal<string | null>(null);

  // ── Row busy (deactivate) ──────────────────────────────────────────────────
  readonly rowBusyUid = signal<string | null>(null);

  readonly canView = computed(() => this.session.hasPermission('POS.TILL.VIEW'));
  readonly canManage = computed(() => this.session.hasPermission('POS.TILL.MANAGE'));
  readonly isEmpty = computed(() => this.state() === 'idle' && this.rows().length === 0);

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
              this.loadBranches(list[0].uid);
            }
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  private loadBranches(companyUid: string): void {
    this.branchService.list(companyUid).subscribe({
      next: (list) => {
        this.branches.set(list);
        if (list.length > 0) {
          this.selectedBranchId.set(list[0].id);
          this.load();
        }
      },
      error: () => { /* non-fatal: can load tills without branch filter */ this.load(); },
    });
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    this.rows.set([]);
    const company = this.companies().find((c) => c.id === id);
    if (company) this.loadBranches(company.uid);
  }

  onBranchChange(id: string): void {
    this.selectedBranchId.set(id);
    this.load();
  }

  load(): void {
    const companyId = this.selectedCompanyId();
    if (!companyId) return;
    this.state.set('loading');
    const branchId = this.selectedBranchId() || undefined;
    this.posService.listTills(companyId, branchId).subscribe({
      next: (rows) => {
        this.rows.set(rows);
        this.state.set('idle');
      },
      error: (err: unknown) =>
        this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
    });
  }

  // ── Create ─────────────────────────────────────────────────────────────────

  toggleCreateForm(): void {
    this.showCreateForm.update((v) => !v);
    this.formError.set(null);
    if (this.showCreateForm()) this.loadSafeOptions();
    else this.resetCreateForm();
  }

  openEditForm(till: PosTillDto): void {
    this.editing.set(till);
    this.newName.set(till.name);
    this.newSafeUid.set(till.safeAccountUid ?? '');
    this.formError.set(null);
    this.showCreateForm.set(true);
    this.loadSafeOptions();
  }

  submitForm(): void {
    if (this.editing()) this.update();
    else this.create();
  }

  /** Cash accounts only: a bank or mobile money account cannot be a safe. */
  private loadSafeOptions(): void {
    const companyId = this.selectedCompanyId();
    this.safeState.set('idle');
    this.safeOptions.set(this.currentSafeOption());
    this.cashbankService.listAccountOptions(companyId).subscribe({
      next: (accounts) => {
        const cash = accounts
          .filter((a) => a.accountType === 'CASH')
          .map((a) => ({ uid: a.uid, label: a.name, hint: a.code }));
        const current = this.currentSafeOption().filter((c) => !cash.some((a) => a.uid === c.uid));
        this.safeOptions.set([...current, ...cash]);
      },
      error: (err: unknown) => this.safeState.set(lookupFailure(err)),
    });
  }

  /** The till's own safe, so it stays shown when the account list leaves it out or cannot load. */
  private currentSafeOption(): UidOption[] {
    const till = this.editing();
    return till?.safeAccountUid
      ? [{ uid: till.safeAccountUid, label: till.safeAccountName ?? 'Current safe' }]
      : [];
  }

  private update(): void {
    const till = this.editing();
    const name = this.newName().trim();
    if (!till || this.saving()) return;
    if (!name) { this.formError.set('Till name is required.'); return; }

    const request: UpdatePosTillRequest = { name, safeAccountUid: this.newSafeUid() || null };
    this.saving.set(true);
    this.formError.set(null);
    this.posService.updateTill(till.uid, request).subscribe({
      next: (updated) => {
        this.saving.set(false);
        this.toggleCreateForm();
        this.alerts.success('Till saved', updated.name);
        this.load();
      },
      error: (err: unknown) => {
        this.formError.set(this.messageFrom(err, 'Could not save till.'));
        this.saving.set(false);
      },
    });
  }

  private resetCreateForm(): void {
    this.newName.set('');
    this.newBranchUid.set('');
    this.newSafeUid.set('');
    this.editing.set(null);
  }

  create(): void {
    const name = this.newName().trim();
    const branchUid = this.newBranchUid().trim();

    if (!name) { this.formError.set('Till name is required.'); return; }
    if (!branchUid) { this.formError.set('Branch is required.'); return; }

    const company = this.companies().find((c) => c.id === this.selectedCompanyId());
    if (!company) { this.formError.set('Could not resolve selected company.'); return; }

    const branch = this.branches().find((b) => b.uid === branchUid);
    if (!branch) { this.formError.set('Could not resolve selected branch.'); return; }

    this.saving.set(true);
    this.formError.set(null);

    const request: CreatePosTillRequest = {
      companyUid: company.uid,
      branchId: branch.id,
      name,
      ...(this.newSafeUid() ? { safeAccountUid: this.newSafeUid() } : {}),
    };

    this.posService.createTill(request).subscribe({
      next: (created) => {
        this.saving.set(false);
        this.resetCreateForm();
        this.showCreateForm.set(false);
        this.alerts.success('Till created', created.name);
        this.load();
      },
      error: (err: unknown) => {
        this.formError.set(this.messageFrom(err, 'Could not create till.'));
        this.saving.set(false);
      },
    });
  }

  // ── Deactivate ─────────────────────────────────────────────────────────────

  async deactivate(till: PosTillDto): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: `Deactivate till ${till.name}?`,
      message: 'The till can no longer be used to open sessions or take sales.',
      confirmLabel: 'Deactivate till',
      tone: 'danger',
    });
    if (!ok) return;
    if (this.rowBusyUid() !== null) return;
    this.rowBusyUid.set(till.uid);
    this.posService.deleteTill(till.uid).subscribe({
      next: () => {
        this.rowBusyUid.set(null);
        this.alerts.success('Till deactivated', till.name);
        this.load();
      },
      error: (err: unknown) => {
        this.rowBusyUid.set(null);
        this.alerts.error('Could not deactivate till', this.messageFrom(err, 'Unknown error.'));
      },
    });
  }

  // ── Reactivate ─────────────────────────────────────────────────────────────

  reactivate(till: PosTillDto): void {
    if (this.rowBusyUid() !== null) return;
    this.rowBusyUid.set(till.uid);
    this.posService.reactivateTill(till.uid).subscribe({
      next: () => {
        this.rowBusyUid.set(null);
        this.alerts.success('Till activated', till.name);
        this.load();
      },
      error: (err: unknown) => {
        this.rowBusyUid.set(null);
        this.alerts.error('Could not activate till', this.messageFrom(err, 'Unknown error.'));
      },
    });
  }

  // ── Offline selling (ADR-0068) ─────────────────────────────────────────────

  toggleOffline(till: PosTillDto): void {
    if (this.rowBusyUid() !== null || !this.canManage()) return;
    const next = !till.offlineAllowed;
    this.rowBusyUid.set(till.uid);
    this.posService.setTillOffline(till.uid, next).subscribe({
      next: (updated) => {
        this.rowBusyUid.set(null);
        this.rows.update((rows) =>
          rows.map((r) =>
            r.uid === till.uid
              ? {
                  ...r,
                  offlineAllowed: updated.offlineAllowed ?? next,
                  // A till that may no longer work offline stops being the main till.
                  restaurantOfflineMain: next && !!r.restaurantOfflineMain,
                }
              : r,
          ),
        );
        this.alerts.success(next ? 'Offline selling allowed' : 'Offline selling turned off', till.name);
      },
      error: (err: unknown) => {
        this.rowBusyUid.set(null);
        this.alerts.error('Could not change offline selling', this.messageFrom(err, 'Unknown error.'));
      },
    });
  }

  // ── Main till without internet (ADR-0085) ──────────────────────────────────

  toggleMainTill(till: PosTillDto, input: HTMLInputElement): void {
    if (this.rowBusyUid() !== null || !this.canManage()) return;
    const next = !till.restaurantOfflineMain;
    this.rowBusyUid.set(till.uid);
    this.posService.setTillRestaurantOffline(till.uid, next).subscribe({
      next: () => {
        this.rowBusyUid.set(null);
        // A branch has one main till: choosing this one clears the others of its branch.
        this.rows.update((rows) =>
          rows.map((r) => {
            if (r.uid === till.uid) return { ...r, restaurantOfflineMain: next };
            return next && r.branchId === till.branchId ? { ...r, restaurantOfflineMain: false } : r;
          }),
        );
        this.alerts.success(next ? 'Main till without internet set' : 'Main till without internet removed', till.name);
      },
      error: (err: unknown) => {
        this.rowBusyUid.set(null);
        input.checked = !!till.restaurantOfflineMain;
        this.alerts.error('Could not change the main till', this.messageFrom(err, 'Unknown error.'));
      },
    });
  }

  // ── Display helpers ────────────────────────────────────────────────────────

  branchName(branchId: string): string {
    return this.branches().find((b) => b.id === branchId)?.name ?? branchId;
  }

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
