import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { SessionStore } from '../../../../core/auth/session.store';
import { AlertService } from '../../../../core/feedback/alert.service';
import { ConfirmOptions, ConfirmService } from '../../../../core/feedback/confirm.service';
import { AppDatePipe } from '../../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../../shared/enum-label.pipe';
import { UidOption, UidPickerComponent } from '../../../../shared/uid-picker/uid-picker.component';
import { SupplierService } from '../../parties/supplier.service';
import { fmtMoneyOrDash, serverMessage } from '../../reporting/report-filter-options.service';
import { BatchContextService } from '../batches/batch-context.service';
import { ClaimStatus, WriteOffDto, reasonLabel } from './write-off.model';
import { WriteOffService } from './write-off.service';

/** One write-off: submit, approve or reject, supplier claim. Route: /admin/stock/write-offs/uid/:uid. */
@Component({
  selector: 'app-write-off-detail',
  imports: [FormsModule, RouterLink, AppDatePipe, EnumLabelPipe, UidPickerComponent],
  templateUrl: './write-off-detail.component.html',
})
export class WriteOffDetailComponent implements OnInit {
  private readonly writeOffs = inject(WriteOffService);
  private readonly suppliers = inject(SupplierService);
  private readonly context = inject(BatchContextService);
  private readonly confirmDialog = inject(ConfirmService);
  private readonly alerts = inject(AlertService);
  private readonly session = inject(SessionStore);

  readonly uid = input.required<string>();

  readonly doc = signal<WriteOffDto | null>(null);
  readonly state = signal<'loading' | 'idle' | 'error'>('loading');
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly decisionNote = signal('');

  readonly companyId = signal('');
  readonly claimSupplierUid = signal('');
  readonly claimSupplierSeed = signal<UidOption[]>([]);
  readonly claimStatus = signal<ClaimStatus>('NONE');
  readonly claimReference = signal('');

  protected readonly reasonLabel = reasonLabel;
  protected readonly money = fmtMoneyOrDash;

  readonly canCreate = computed(() => this.session.hasPermission('STOCK.WRITEOFF.CREATE'));

  /** The API names the submitter but gives no uid; the server has the last word. */
  readonly submittedByMe = computed(() => {
    const name = this.doc()?.submittedByName?.toLowerCase();
    const user = this.session.user();
    return !!name && [user?.displayName, user?.username].some((mine) => mine?.toLowerCase() === name);
  });

  readonly canDecide = computed(
    () =>
      this.doc()?.status === 'SUBMITTED' &&
      this.session.hasPermission('STOCK.WRITEOFF.APPROVE') &&
      !this.submittedByMe(),
  );

  readonly showValue = computed(() => this.doc()?.totalValue !== null);

  readonly searchSuppliers = (q: string): Observable<readonly UidOption[]> =>
    new Observable((subscriber) =>
      this.suppliers.list(this.companyId(), q, 0, 20).subscribe({
        next: ({ rows }) => {
          subscriber.next(rows.map((s) => ({ uid: s.uid, label: s.displayName, hint: s.code })));
          subscriber.complete();
        },
        error: (err: unknown) => subscriber.error(err),
      }),
    );

  ngOnInit(): void {
    this.context.company().subscribe({
      next: (c) => this.companyId.set(c?.id ?? ''),
      error: () => undefined,
    });
    this.load();
  }

  load(): void {
    this.writeOffs.getByUid(this.uid()).subscribe({
      next: (doc) => {
        this.doc.set(doc);
        this.claimSupplierUid.set(doc.claimSupplierUid ?? '');
        this.claimSupplierSeed.set(
          doc.claimSupplierUid ? [{ uid: doc.claimSupplierUid, label: doc.claimSupplierName ?? '' }] : [],
        );
        this.claimStatus.set(doc.claimStatus ?? 'NONE');
        this.claimReference.set(doc.claimReference ?? '');
        this.state.set('idle');
      },
      error: () => this.state.set('error'),
    });
  }

  submit(): void {
    void this.act(
      { title: 'Submit this write-off?', message: 'Another person must approve it. It can no longer be changed.', confirmLabel: 'Submit' },
      () => this.writeOffs.submit(this.uid()),
      'Write-off submitted',
    );
  }

  cancel(): void {
    void this.act(
      { title: 'Cancel this write-off?', message: 'No stock is taken out.', confirmLabel: 'Cancel write-off', cancelLabel: 'Keep it', tone: 'danger' },
      () => this.writeOffs.cancel(this.uid()),
      'Write-off cancelled',
    );
  }

  approve(): void {
    void this.act(
      { title: 'Approve this write-off?', message: 'The stock is taken out and posted to the books.', confirmLabel: 'Approve', tone: 'danger' },
      () => this.writeOffs.approve(this.uid(), this.decisionNote().trim() || null),
      'Write-off approved',
    );
  }

  reject(): void {
    if (!this.decisionNote().trim()) {
      this.error.set('Say why you are rejecting it.');
      return;
    }
    void this.act(
      { title: 'Reject this write-off?', message: 'No stock is taken out.', confirmLabel: 'Reject', tone: 'danger' },
      () => this.writeOffs.reject(this.uid(), this.decisionNote().trim()),
      'Write-off rejected',
    );
  }

  saveClaim(): void {
    const status = this.claimStatus();
    if (status !== 'NONE' && !this.claimSupplierUid()) {
      this.error.set('Select the supplier you are claiming from.');
      return;
    }
    this.run(
      this.writeOffs.claim(this.uid(), {
        supplierUid: this.claimSupplierUid() || null,
        status,
        reference: this.claimReference().trim() || null,
      }),
      'Claim saved',
    );
  }

  private async act(question: ConfirmOptions, call: () => Observable<unknown>, done: string): Promise<void> {
    if (this.busy() || !(await this.confirmDialog.confirm(question))) return;
    this.run(call(), done);
  }

  private run(call: Observable<unknown>, done: string): void {
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: () => {
        this.busy.set(false);
        this.alerts.success(done);
        this.load();
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.error.set(serverMessage(err, 'That did not work. Please try again.'));
      },
    });
  }
}
