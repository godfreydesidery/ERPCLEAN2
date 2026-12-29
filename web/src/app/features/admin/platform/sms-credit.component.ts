import { DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { SmsCredit, SmsCreditMove, serverMessage, toNumber } from './subscription.model';
import { SubscriptionService } from './subscription.service';

/** One tenant's prepaid SMS messages, the latest changes, and correcting them by hand (ADR-0090). */
@Component({
  selector: 'app-sms-credit',
  imports: [AppDatePipe, DecimalPipe, FormsModule, ModalComponent],
  template: `
    <div class="erp-card mb-3" aria-labelledby="smsCreditTitle">
      <div class="erp-card__head d-flex justify-content-between align-items-center flex-wrap gap-2">
        <h2 id="smsCreditTitle">SMS messages</h2>
        <div class="d-flex gap-2">
          @if (canEdit() && credit()) {
            <button type="button" class="btn btn-sm btn-outline-secondary" (click)="open()">Correct balance</button>
          }
          <button type="button" class="btn btn-sm btn-outline-secondary" [disabled]="loading()"
                  aria-label="Refresh SMS messages" (click)="load()">Refresh</button>
        </div>
      </div>
      <div class="erp-card__body">
        @if (failed()) {
          <p class="text-danger mb-0" role="alert">Could not load the SMS messages. Please try again.</p>
        } @else if (credit()) {
          @let c = credit()!;
          <p class="mb-2" aria-live="polite" data-testid="sms-balance">
            Messages left: <strong>{{ c.balance | number }}</strong>
            @if (c.balance > 0 && c.low) { <span class="status-tag status-tag--warn ms-2">Low</span> }
            @if (c.balance <= 0 && c.moves.length > 0) { <span class="status-tag status-tag--danger ms-2">None left</span> }
          </p>
          @if (c.moves.length === 0) {
            <p class="text-muted mb-0" data-testid="no-sms-moves">No messages bought yet.</p>
          } @else {
            <div class="erp-table-wrap">
              <table class="erp-table" data-testid="sms-moves">
                <caption class="sr-only">Latest changes to the SMS messages, newest first</caption>
                <thead>
                  <tr>
                    <th scope="col">When</th><th scope="col">Change</th><th scope="col">Messages</th>
                    <th scope="col">Reason</th><th scope="col">By</th>
                  </tr>
                </thead>
                <tbody>
                  @for (m of c.moves; track m.uid) {
                    <tr>
                      <td>{{ m.createdAt | appDate: 'datetime' }}</td>
                      <td>{{ kinds[m.kind] }}</td>
                      <td>{{ m.messages > 0 ? '+' : '' }}{{ m.messages | number }}</td>
                      <td>{{ m.reason || '—' }}</td>
                      <td>{{ m.createdBy || '—' }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
          <p class="small text-muted mt-2 mb-0">Messages are added a few seconds after an SMS invoice is paid. Press Refresh to see them.</p>
        } @else {
          <p class="text-muted mb-0">Loading…</p>
        }
      </div>
    </div>

    @if (editing()) {
      <app-modal title="Correct balance" size="md" [busy]="saving()" (closed)="editing.set(false)">
        <form (ngSubmit)="save()" novalidate aria-label="Correct balance">
          <p>There are {{ credit()?.balance | number }} messages left now. The tenant is not charged for a correction.</p>
          <label class="form-label small mb-1" for="scMessages">Messages to add or take away <span aria-hidden="true">*</span></label>
          <input id="scMessages" name="scMessages" type="number" step="1" min="-10000000" max="10000000" class="form-control" required
                 placeholder="100 or -100" aria-describedby="scMessagesHelp" [disabled]="saving()"
                 [ngModel]="messages()" (ngModelChange)="messages.set(toNumber($event))"
                 [attr.aria-invalid]="submitted() && !messagesOk() ? 'true' : null" />
          <p id="scMessagesHelp" class="small text-muted">To take messages away, put a minus sign in front.</p>
          <label class="form-label small mb-1" for="scReason">Reason <span aria-hidden="true">*</span></label>
          <input id="scReason" name="scReason" type="text" maxlength="300" class="form-control mb-3" required
                 placeholder="Free messages for a new customer" [disabled]="saving()"
                 [ngModel]="reason()" (ngModelChange)="reason.set($event ?? '')"
                 [attr.aria-invalid]="submitted() && !reason().trim() ? 'true' : null" />
          @if (submitted() && errors().length > 0) {
            <div role="alert"><ul class="text-danger small mb-2">
              @for (e of errors(); track e) { <li>{{ e }}</li> }
            </ul></div>
          }
          @if (saveError(); as msg) { <p class="text-danger mb-2" role="alert">{{ msg }}</p> }
          <div class="app-modal__actions">
            <button type="button" class="btn btn-outline-secondary" [disabled]="saving()" (click)="editing.set(false)">Cancel</button>
            <button type="submit" class="btn btn-primary" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save' }}</button>
          </div>
        </form>
      </app-modal>
    }
  `,
})
export class SmsCreditComponent {
  private readonly service = inject(SubscriptionService);

  /** The tenant's organisation uid. */
  readonly uid = input.required<string>();
  /** Any change reads the balance again. */
  readonly version = input<unknown>();
  readonly canEdit = input(false);

  readonly kinds: Record<SmsCreditMove['kind'], string> = {
    PURCHASE: 'Bought',
    REVERSAL: 'Payment cancelled',
    ADJUSTMENT: 'Correction',
  };
  readonly toNumber = toNumber;
  readonly credit = signal<SmsCredit | null>(null);
  readonly loading = signal(false);
  readonly failed = signal(false);

  readonly editing = signal(false);
  readonly messages = signal<number | null>(null);
  readonly reason = signal('');
  readonly submitted = signal(false);
  readonly saving = signal(false);
  readonly saveError = signal<string | null>(null);

  readonly messagesOk = computed(() => {
    const n = this.messages();
    return n !== null && Number.isInteger(n) && n !== 0 && Math.abs(n) <= 10_000_000;
  });
  readonly errors = computed(() => {
    const errors: string[] = [];
    if (!this.messagesOk()) errors.push('Enter a whole number other than 0, up to 10,000,000.');
    if (!this.reason().trim()) errors.push('Enter the reason for this correction.');
    return errors;
  });

  private reading?: Subscription;

  constructor() {
    effect(() => {
      this.uid();
      this.version();
      untracked(() => this.load());
    });
  }

  load(): void {
    this.reading?.unsubscribe(); // an older answer must not replace a newer one
    this.loading.set(true);
    this.reading = this.service.smsCredit(this.uid()).subscribe({
      next: (c) => {
        this.credit.set(c);
        this.loading.set(false);
        this.failed.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.failed.set(true);
      },
    });
  }

  open(): void {
    this.messages.set(null);
    this.reason.set('');
    this.submitted.set(false);
    this.saveError.set(null);
    this.editing.set(true);
  }

  save(): void {
    this.submitted.set(true);
    this.saveError.set(null);
    const messages = this.messages();
    if (this.saving() || messages === null || this.errors().length > 0) return;
    this.saving.set(true);
    this.service.adjustSmsCredit(this.uid(), messages, this.reason().trim()).subscribe({
      next: (c) => {
        this.reading?.unsubscribe();
        this.loading.set(false);
        this.failed.set(false);
        this.saving.set(false);
        this.editing.set(false);
        this.credit.set(c);
      },
      error: (err) => {
        this.saving.set(false);
        this.saveError.set(serverMessage(err, 'Could not correct the balance.'));
      },
    });
  }
}
