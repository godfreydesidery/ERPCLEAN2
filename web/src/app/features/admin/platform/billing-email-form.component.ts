import { Component, effect, input, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import { serverMessage } from './subscription.model';

/** Where a tenant's invoices are emailed (ADR-0089). Used by the operator and by the tenant's administrator. */
@Component({
  selector: 'app-billing-email-form',
  imports: [FormsModule],
  template: `
    <form (ngSubmit)="submit()" novalidate aria-label="Billing email">
      <label class="form-label small mb-1" for="billingEmail">Billing email</label>
      <div class="d-flex flex-wrap gap-2">
        <input id="billingEmail" name="billingEmail" type="email" maxlength="160" class="form-control" style="max-width: 24rem"
               placeholder="e.g. accounts@company.co.tz" autocomplete="off" [disabled]="!canEdit() || saving()"
               aria-describedby="billingEmailHelp" [attr.aria-invalid]="error() ? 'true' : null"
               [ngModel]="value()" (ngModelChange)="edited($event)" />
        @if (canEdit()) {
          <button type="submit" class="btn btn-outline-primary" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save email' }}</button>
        }
      </div>
      <p id="billingEmailHelp" class="small text-muted mb-0">One address for invoices and payment confirmations. Left empty, they go to the administrators.</p>
      @if (error(); as msg) { <p class="text-danger small mb-0" role="alert">{{ msg }}</p> }
      <div aria-live="polite">
        @if (saved()) { <p class="text-success small mb-0" role="status">Billing email saved.</p> }
      </div>
    </form>
  `,
})
export class BillingEmailFormComponent {
  readonly email = input<string | null>(null);
  readonly canEdit = input(true);
  readonly saveWith = input.required<(email: string | null) => Observable<void>>();
  readonly changed = output<string | null>();

  readonly value = signal('');
  readonly saving = signal(false);
  readonly saved = signal(false);
  readonly error = signal<string | null>(null);

  constructor() {
    effect(() => {
      const email = this.email();
      untracked(() => this.value.set(email ?? ''));
    });
  }

  edited(value: string | null): void {
    this.value.set(value ?? '');
    this.saved.set(false);
  }

  submit(): void {
    if (this.saving() || !this.canEdit()) return;
    const email = this.value().trim() || null;
    this.saved.set(false);
    this.error.set(null);
    if (email && !/^[^\s@,;]+@[^\s@,;]+\.[^\s@,;]+$/.test(email)) {
      this.error.set('Enter one email address, such as accounts@company.co.tz.');
      return;
    }
    this.saving.set(true);
    this.saveWith()(email).subscribe({
      next: () => {
        this.saving.set(false);
        this.saved.set(true);
        this.changed.emit(email);
      },
      error: (err) => {
        this.saving.set(false);
        this.error.set(serverMessage(err, 'Could not save the billing email.'));
      },
    });
  }
}
