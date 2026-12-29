import { DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { SmsBundle, SubscriptionInvoice, localToday, serverMessage } from './subscription.model';
import { SubscriptionService } from './subscription.service';

/** Pop-up that sells a tenant one SMS bundle (ADR-0090). The parent renders it when open. */
@Component({
  selector: 'app-sms-invoice-form',
  imports: [FormsModule, DecimalPipe, RouterLink, ModalComponent],
  template: `
    <app-modal title="New SMS invoice" size="md" [busy]="saving()" (closed)="closed.emit()">
      @switch (state()) {
        @case ('loading') {
          <p class="text-muted" aria-live="polite">
            <span class="spinner-border spinner-border-sm me-2" aria-hidden="true"></span>Loading SMS bundles…
          </p>
        }
        @case ('error') {
          <p class="text-danger" role="alert">
            Could not load the SMS bundles.
            <button type="button" class="btn btn-sm btn-outline-secondary ms-2" (click)="load()">Retry</button>
          </p>
        }
        @default {
          @if (bundles().length === 0) {
            <p data-testid="no-active-bundles">
              No SMS bundle is on sale. Add one under <a routerLink="/admin/platform/sms-bundles">SMS bundles</a> first.
            </p>
            <div class="app-modal__actions">
              <button type="button" class="btn btn-outline-secondary" (click)="closed.emit()">Close</button>
            </div>
          } @else {
            <form (ngSubmit)="save()" novalidate aria-label="SMS invoice">
              <p class="text-muted">
                The messages are added to the tenant's balance when the invoice is paid in full. The invoice is emailed
                when you issue it.
              </p>
              <fieldset [disabled]="saving()">
                <legend class="sr-only">Invoice details</legend>
                <div class="row g-2 mb-3">
                  <div class="col-sm-7">
                    <label class="form-label small mb-1" for="siBundle">Bundle <span aria-hidden="true">*</span></label>
                    <select id="siBundle" name="siBundle" class="form-select" required
                            [ngModel]="bundleUid()" (ngModelChange)="bundleUid.set($event)"
                            [attr.aria-invalid]="submitted() && !bundle() ? 'true' : null">
                      <option value="">Choose a bundle</option>
                      @for (b of bundles(); track b.uid) { <option [value]="b.uid">{{ b.name }}</option> }
                    </select>
                  </div>
                  <div class="col-sm-5">
                    <label class="form-label small mb-1" for="siDue">Due date <span aria-hidden="true">*</span></label>
                    <input id="siDue" name="siDue" type="date" class="form-control" required [min]="today"
                           [ngModel]="dueOn()" (ngModelChange)="dueOn.set($event ?? '')"
                           [attr.aria-invalid]="submitted() && !dueOk() ? 'true' : null" />
                  </div>
                </div>
              </fieldset>
              <div aria-live="polite">
                @if (bundle(); as b) {
                  <p class="mb-1" data-testid="sms-chosen">
                    <strong>{{ b.messages | number }} messages</strong> for
                    <strong>{{ b.price | number: '1.2-2' }} {{ b.currencyCode }}</strong>
                  </p>
                  <p class="small text-muted">VAT is added when the invoice is issued.</p>
                }
              </div>
              @if (submitted() && errors().length > 0) {
                <div role="alert"><ul class="text-danger small mb-2">
                  @for (e of errors(); track e) { <li>{{ e }}</li> }
                </ul></div>
              }
              @if (error(); as msg) { <p class="text-danger mb-2" role="alert">{{ msg }}</p> }
              <div class="app-modal__actions">
                <button type="button" class="btn btn-outline-secondary" [disabled]="saving()" (click)="closed.emit()">Cancel</button>
                <button type="submit" class="btn btn-primary" [disabled]="saving()">{{ saving() ? 'Issuing…' : 'Issue invoice' }}</button>
              </div>
            </form>
          }
        }
      }
    </app-modal>
  `,
})
export class SmsInvoiceFormComponent implements OnInit {
  private readonly service = inject(SubscriptionService);

  /** The tenant's organisation uid. */
  readonly uid = input.required<string>();
  readonly closed = output<void>();
  readonly issued = output<SubscriptionInvoice>();

  readonly today = localToday();
  readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  /** Only those on sale. */
  readonly bundles = signal<SmsBundle[]>([]);
  readonly bundleUid = signal('');
  readonly dueOn = signal('');
  readonly submitted = signal(false);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  readonly bundle = computed(() => this.bundles().find((b) => b.uid === this.bundleUid()) ?? null);
  readonly dueOk = computed(() => this.dueOn() >= this.today);
  readonly errors = computed(() => {
    const errors: string[] = [];
    if (!this.bundle()) errors.push('Choose a bundle.');
    if (!this.dueOn()) errors.push('Enter the due date.');
    else if (!this.dueOk()) errors.push('The due date cannot be in the past.');
    return errors;
  });

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.state.set('loading');
    this.service.smsBundles().subscribe({
      next: (list) => {
        this.bundles.set(list.filter((b) => b.active));
        this.state.set('ready');
      },
      error: () => this.state.set('error'),
    });
  }

  save(): void {
    this.submitted.set(true);
    this.error.set(null);
    if (this.saving() || this.errors().length > 0) return;
    this.saving.set(true);
    this.service.issueSmsInvoice(this.uid(), { bundleUid: this.bundleUid(), dueOn: this.dueOn() }).subscribe({
      next: (inv) => {
        this.saving.set(false);
        this.issued.emit(inv);
      },
      error: (err) => {
        this.saving.set(false);
        this.error.set(serverMessage(err, 'Could not issue the invoice.'));
      },
    });
  }
}
