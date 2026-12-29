import { Component, effect, inject, input, signal, untracked } from '@angular/core';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { BillingEmail } from './subscription.model';
import { SubscriptionService } from './subscription.service';

/** The invoice and payment emails sent to one tenant, and how each one ended (ADR-0089). */
@Component({
  selector: 'app-billing-emails',
  imports: [AppDatePipe],
  template: `
    <div class="erp-card mb-3" aria-labelledby="billingEmailsTitle">
      <div class="erp-card__head d-flex justify-content-between align-items-center">
        <h2 id="billingEmailsTitle">Invoice and payment emails</h2>
        <button type="button" class="btn btn-sm btn-outline-secondary" [disabled]="loading()" (click)="load()">Refresh</button>
      </div>
      <div class="erp-card__body">
        @if (failed()) {
          <p class="text-danger mb-0" role="alert">Could not load the emails. Please try again.</p>
        } @else if (emails().length === 0) {
          <p class="text-muted mb-0" data-testid="no-emails">{{ loading() ? 'Loading…' : 'No emails sent yet.' }}</p>
        } @else {
          <div class="erp-table-wrap">
            <table class="erp-table" data-testid="emails">
              <caption class="sr-only">Emails sent to this tenant, newest first</caption>
              <thead>
                <tr>
                  <th scope="col">When</th><th scope="col">About</th><th scope="col">Sent to</th>
                  <th scope="col">Result</th><th scope="col">Asked by</th>
                </tr>
              </thead>
              <tbody>
                @for (e of emails(); track e.uid) {
                  <tr>
                    <td>{{ e.createdAt | appDate: 'datetime' }}</td>
                    <td>{{ about[e.kind] }}{{ e.invoiceNo ? ' ' + e.invoiceNo : '' }}</td>
                    <td>{{ e.sentTo || 'Nobody' }}</td>
                    <td>
                      <span [class]="'status-tag ' + tag(e)">{{ label(e) }}</span>
                      @if (e.problem) { <div class="small text-muted">{{ e.problem }}</div> }
                    </td>
                    <td>{{ e.requestedBy || 'Automatic' }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <p class="small text-muted mt-2 mb-0">"Unclear" means the mail server gave no clear answer. Ask the tenant before you send it again.</p>
        }
      </div>
    </div>
  `,
})
export class BillingEmailsComponent {
  private readonly service = inject(SubscriptionService);

  readonly uid = input.required<string>();
  /** Any change reloads the list. */
  readonly version = input<unknown>();

  readonly about: Record<BillingEmail['kind'], string> = {
    INVOICE: 'Invoice',
    PAYMENT: 'Payment received',
    REMINDER: 'Reminder',
  };
  readonly emails = signal<BillingEmail[]>([]);
  readonly loading = signal(false);
  readonly failed = signal(false);

  constructor() {
    effect(() => {
      this.uid();
      this.version();
      untracked(() => this.load());
    });
  }

  load(): void {
    this.loading.set(true);
    this.service.billingEmails(this.uid()).subscribe({
      next: (list) => {
        this.emails.set(list);
        this.loading.set(false);
        this.failed.set(false);
      },
      error: () => {
        this.loading.set(false);
        this.failed.set(true);
      },
    });
  }

  label(e: BillingEmail): string {
    switch (e.status) {
      case 'SENT': return 'Sent';
      case 'FAILED': return 'Not sent';
      case 'UNKNOWN': return 'Unclear';
      default: return 'Sending';
    }
  }

  tag(e: BillingEmail): string {
    switch (e.status) {
      case 'SENT': return 'status-tag--ok';
      case 'FAILED': return 'status-tag--danger';
      case 'UNKNOWN': return 'status-tag--warn';
      default: return 'status-tag--info';
    }
  }
}
