import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { serverMessage } from '../../../shared/server-message';
import { ApService } from '../ap/ap.service';
import { PaySingleBillRequest, PaymentRunRequest } from '../ap/models/ap.model';
import { GlService } from '../gl/gl.service';
import { PostJournalRequest } from '../gl/models/gl.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { fmtMoneyOrDash } from '../reporting/report-filter-options.service';
import { documentTypeLabel } from './document-type.util';
import { PENDING_OPERATION_PERMISSION, PendingOperationDto, pendingOperationStatus } from './models/pending-operation.model';
import { PendingOperationsService } from './pending-operations.service';

/** Bills looked up by name; a longer run still shows how many there are. */
const MAX_BILLS_NAMED = 20;

/**
 * One payment or journal that needs approval (ADR-0084 B-1): what will be posted, where the approval
 * stands, Post once approved, and Cancel for the person who entered it.
 */
@Component({
  selector: 'app-pending-operation-detail',
  imports: [AppDatePipe, EnumLabelPipe, RouterLink],
  templateUrl: './pending-operation-detail.component.html',
})
export class PendingOperationDetailComponent {
  private readonly operations = inject(PendingOperationsService);
  private readonly ap = inject(ApService);
  private readonly gl = inject(GlService);
  private readonly organisationService = inject(OrganisationService);
  private readonly companyService = inject(CompanyService);
  private readonly alerts = inject(AlertService);
  private readonly confirm = inject(ConfirmService);
  private readonly session = inject(SessionStore);

  readonly uid = input.required<string>();
  readonly operation = signal<PendingOperationDto | null>(null);
  readonly state = signal<'loading' | 'idle' | 'error' | 'forbidden'>('loading');
  readonly busy = signal(false);
  readonly actionError = signal<string | null>(null);

  readonly status = computed(() => {
    const op = this.operation();
    return op ? pendingOperationStatus(op) : null;
  });
  readonly open = computed(() => this.operation()?.status === 'PENDING');
  /** An approver may read the entry; only those who may enter it can post or cancel. */
  readonly mayAct = computed(() => {
    const op = this.operation();
    return !!op && this.session.hasPermission(PENDING_OPERATION_PERMISSION[op.documentType]);
  });
  readonly canPost = computed(() => this.mayAct() && this.open() && this.operation()?.approvalStatus === 'APPROVED');
  readonly canSeeRequest = computed(() => this.session.hasPermission('APPROVALS.REQUEST.VIEW'));

  readonly journal = computed(() => {
    const op = this.operation();
    return op?.documentType === 'MANUAL_JOURNAL' && op.payload ? (op.payload as unknown as PostJournalRequest) : null;
  });
  readonly payment = computed<{ date: string; tenderType: string; reference: string | null; bills: { uid: string; amount: string | null }[] } | null>(() => {
    const op = this.operation();
    if (!op?.payload || op.documentType === 'MANUAL_JOURNAL') return null;
    if (op.documentType === 'SUPPLIER_PAYMENT') {
      const p = op.payload as unknown as PaySingleBillRequest;
      return {
        date: p.paymentDate, tenderType: p.tenderType, reference: p.bankReference ?? null,
        bills: [{ uid: p.supplierBillUid, amount: p.amount }],
      };
    }
    const p = op.payload as unknown as PaymentRunRequest;
    return {
      date: p.paymentDate, tenderType: p.tenderType, reference: p.bankReference ?? null,
      bills: (p.billUids ?? []).map((uid) => ({ uid, amount: p.billAmounts?.[uid] ?? null })),
    };
  });

  /** Names for the uids in the payload; best effort, the entry reads without them. */
  readonly names = signal<Readonly<Record<string, string>>>({});

  /** The document it became. */
  readonly postedRoute = computed(() => {
    const op = this.operation();
    if (!op?.postedUid) return null;
    return [op.documentType === 'MANUAL_JOURNAL' ? '/admin/gl/journals/uid' : '/admin/ap/payments/uid', op.postedUid];
  });

  readonly typeLabel = documentTypeLabel;
  readonly fmtMoney = fmtMoneyOrDash;

  constructor() {
    effect((onCleanup) => {
      const sub = this.operations.get(this.uid()).subscribe({
        next: (op) => {
          this.operation.set(op);
          this.state.set('idle');
          this.loadNames();
        },
        error: (err: unknown) =>
          this.state.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
      });
      onCleanup(() => sub.unsubscribe());
    });
  }

  private loadNames(): void {
    const journal = this.journal();
    if (journal) {
      this.organisationService.current().subscribe({
        next: (org) =>
          this.companyService.list(org.uid).subscribe({
            next: (companies) => {
              const company = companies.find((c) => c.uid === journal.companyUid);
              if (!company) return;
              this.gl.listAllActiveAccounts(company.id).subscribe({
                next: (accounts) => accounts.forEach((a) => this.name(a.uid, `${a.accountCode} ${a.name}`)),
                error: () => undefined,
              });
            },
            error: () => undefined,
          }),
        error: () => undefined,
      });
      return;
    }
    if (!this.session.hasPermission('AP.VIEW')) return;
    for (const bill of this.payment()?.bills.slice(0, MAX_BILLS_NAMED) ?? []) {
      this.ap.getBill(bill.uid).subscribe({
        next: (b) => this.name(b.uid, b.supplierInvoiceNo ? `${b.billNumber} (${b.supplierInvoiceNo})` : b.billNumber),
        error: () => undefined,
      });
    }
  }

  private name(uid: string, label: string): void {
    this.names.update((n) => ({ ...n, [uid]: label }));
  }

  async post(): Promise<void> {
    const op = this.operation();
    if (!op || !this.canPost() || this.busy()) return;
    const ok = await this.confirm.confirm({
      title: `Post this ${documentTypeLabel(op.documentType).toLowerCase()}?`,
      message: `${op.summary}. Amount: ${op.currency} ${fmtMoneyOrDash(op.amount)}.`,
      confirmLabel: 'Post',
    });
    if (ok) this.act(this.operations.post(op.uid), 'Posted', 'Could not post this. Please try again.');
  }

  async cancel(): Promise<void> {
    const op = this.operation();
    if (!op || !this.open() || this.busy()) return;
    const ok = await this.confirm.confirm({
      title: 'Cancel this entry?',
      message: 'It will not be posted. Enter it again if it is still needed.',
      confirmLabel: 'Cancel entry',
      tone: 'danger',
    });
    if (ok) this.act(this.operations.cancel(op.uid), 'Entry cancelled', 'Could not cancel this. Please try again.');
  }

  private act(call: Observable<PendingOperationDto>, done: string, fallback: string): void {
    this.busy.set(true);
    this.actionError.set(null);
    call.subscribe({
      next: (op) => {
        this.busy.set(false);
        this.operation.set(op);
        this.alerts.success(done, op.summary);
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.actionError.set(serverMessage(err, fallback));
      },
    });
  }
}
