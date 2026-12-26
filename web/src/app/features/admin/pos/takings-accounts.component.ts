import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { BranchService } from '../branch/branch.service';
import { CashbankService } from '../cashbank/cashbank.service';
import { CashAccountOptionDto } from '../cashbank/models/cashbank.model';
import { Branch } from '../models/branch.model';
import { MappableTender, PosTenderAccountDto, PosTillDto } from './models/pos.model';
import { PosService } from './pos.service';

const TENDER_LABELS: Record<MappableTender, string> = {
  CARD: 'Card',
  MOBILE_MONEY: 'Mobile money',
  CHEQUE: 'Cheque',
};

/**
 * "Card and mobile money takings" (ADR-0077): which bank or mobile money account the tills' card,
 * mobile money and cheque payments go to. Shown on POS Tills and on Cash & Bank Accounts, because
 * whoever may change it (CASH.ACCOUNT.MANAGE) often cannot open the tills screen.
 */
@Component({
  selector: 'app-takings-accounts',
  imports: [FormsModule, ModalComponent],
  templateUrl: './takings-accounts.component.html',
})
export class TakingsAccountsComponent {
  private readonly posService = inject(PosService);
  private readonly cashbankService = inject(CashbankService);
  private readonly branchService = inject(BranchService);
  private readonly alerts = inject(AlertService);
  private readonly confirmDialog = inject(ConfirmService);
  private readonly session = inject(SessionStore);

  readonly companyId = input.required<string>();
  readonly companyUid = input.required<string>();

  readonly tenders = Object.keys(TENDER_LABELS) as MappableTender[];

  readonly rows = signal<PosTenderAccountDto[]>([]);
  readonly state = signal<'loading' | 'idle' | 'error'>('loading');
  readonly removingUid = signal<string | null>(null);

  readonly showForm = signal(false);
  readonly saving = signal(false);
  readonly formError = signal<string | null>(null);
  readonly accounts = signal<CashAccountOptionDto[]>([]);
  readonly branches = signal<Branch[]>([]);
  readonly tills = signal<PosTillDto[]>([]);
  readonly tender = signal<MappableTender>('CARD');
  readonly branchUid = signal('');
  readonly tillUid = signal('');
  readonly accountUid = signal('');

  readonly canManage = computed(() => this.session.hasPermission('CASH.ACCOUNT.MANAGE'));

  /** Card and mobile money with no company-wide account. Cheques are left out on purpose. */
  readonly unset = computed(() =>
    (['CARD', 'MOBILE_MONEY'] as MappableTender[]).filter(
      (t) => !this.rows().some((r) => r.tenderType === t && !r.branchUid && !r.tillUid),
    ),
  );
  readonly unsetText = computed(() =>
    this.unset().map((t) => TENDER_LABELS[t].toLowerCase()).join(' and '),
  );

  constructor() {
    effect(() => {
      this.companyId();
      untracked(() => {
        this.showForm.set(false);
        this.rows.set([]);
        this.load();
      });
    });
  }

  load(): void {
    const companyId = this.companyId();
    this.state.set('loading');
    this.posService.listTenderAccounts(companyId).subscribe({
      next: (rows) => {
        if (companyId !== this.companyId()) return;
        this.rows.set(rows);
        this.state.set('idle');
      },
      error: () => {
        if (companyId === this.companyId()) this.state.set('error');
      },
    });
  }

  tenderLabel(tender: MappableTender): string {
    return TENDER_LABELS[tender];
  }

  scopeLabel(row: PosTenderAccountDto): string {
    if (row.tillUid) return `${row.tillName ?? 'One till'} (${row.branchName ?? 'branch'})`;
    if (row.branchUid) return row.branchName ?? 'One branch';
    return 'Whole company';
  }

  openForm(): void {
    this.tender.set(this.unset()[0] ?? 'CARD');
    this.branchUid.set('');
    this.tillUid.set('');
    this.accountUid.set('');
    this.tills.set([]);
    this.accounts.set([]);
    this.branches.set([]);
    this.formError.set(null);
    this.showForm.set(true);
    this.cashbankService.listAccountOptions(this.companyId()).subscribe({
      next: (list) => this.accounts.set(list),
      error: () => this.formError.set('Could not load the accounts. Close this and try again.'),
    });
    // Without the branch list the whole-company setting still works.
    this.branchService.list(this.companyUid()).subscribe({
      next: (list) => this.branches.set(list),
      error: () => this.branches.set([]),
    });
  }

  closeForm(): void {
    this.showForm.set(false);
  }

  onBranchChange(uid: string): void {
    this.branchUid.set(uid);
    this.tillUid.set('');
    this.tills.set([]);
    const branch = this.branches().find((b) => b.uid === uid);
    if (!branch || !this.session.hasPermission('POS.TILL.VIEW')) return;
    this.posService.listTills(this.companyId(), branch.id).subscribe({
      next: (list) => {
        if (this.branchUid() === uid) this.tills.set(list.filter((t) => t.status === 'ACTIVE'));
      },
      error: () => this.tills.set([]),
    });
  }

  save(): void {
    if (this.saving()) return;
    if (!this.accountUid()) {
      this.formError.set('Choose the account.');
      return;
    }
    this.saving.set(true);
    this.formError.set(null);
    this.posService
      .setTenderAccount({
        companyUid: this.companyUid(),
        branchUid: this.branchUid() || null,
        tillUid: this.tillUid() || null,
        tenderType: this.tender(),
        cashBankAccountUid: this.accountUid(),
      })
      .subscribe({
        next: (row) => {
          this.saving.set(false);
          this.showForm.set(false);
          this.alerts.success('Account set', `${this.tenderLabel(row.tenderType)}: ${row.accountName ?? ''}`);
          this.load();
        },
        error: (err: unknown) => {
          this.saving.set(false);
          this.formError.set(this.messageFrom(err, 'Could not save. Please try again.'));
        },
      });
  }

  async remove(row: PosTenderAccountDto): Promise<void> {
    if (this.removingUid() !== null) return;
    const ok = await this.confirmDialog.confirm({
      title: `Remove the ${this.tenderLabel(row.tenderType).toLowerCase()} account?`,
      message: `${this.scopeLabel(row)}: new payments will follow the wider setting, or go to Cash if there is none. Past sales do not change.`,
      confirmLabel: 'Remove',
      tone: 'danger',
    });
    if (!ok) return;
    this.removingUid.set(row.uid);
    this.posService.clearTenderAccount(row.uid).subscribe({
      next: () => {
        this.removingUid.set(null);
        this.load();
      },
      error: (err: unknown) => {
        this.removingUid.set(null);
        this.alerts.error('Could not remove', this.messageFrom(err, 'Please try again.'));
      },
    });
  }

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}
