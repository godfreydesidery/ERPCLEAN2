import { DecimalPipe } from '@angular/common';
import { Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { OneOffItem, OneOffLine, SubscriptionInvoice, localToday, serverMessage } from './subscription.model';
import { SubscriptionService } from './subscription.service';

interface LineForm {
  id: number;
  item: OneOffItem | '';
  description: string;
  quantity: number | null;
  unitPrice: number | null;
}

const ITEMS: { code: OneOffItem; label: string; example: string }[] = [
  { code: 'SETUP', label: 'Setup', example: 'Setup and first stock entry' },
  { code: 'TRAINING', label: 'Training', example: 'Two days of staff training' },
  { code: 'DEVICE', label: 'Device', example: 'Receipt printer, 80 mm' },
  { code: 'OTHER', label: 'Other', example: 'What you are charging for' },
];

const hasTwoDecimals = (n: number): boolean => Math.abs(n * 100 - Math.round(n * 100)) < 1e-4;

/** Pop-up for an invoice with the operator's own lines (ADR-0089). The parent renders it when open. */
@Component({
  selector: 'app-one-off-invoice-form',
  imports: [FormsModule, DecimalPipe, ModalComponent],
  template: `
    <app-modal title="New one-off invoice" [busy]="saving()" (closed)="closed.emit()">
      <form (ngSubmit)="save()" novalidate aria-label="One-off invoice">
        <p class="text-muted">
          For charges outside the plan, such as setup, training or devices. It can be paid in parts and never limits
          the tenant's access. The invoice is emailed when you issue it.
        </p>
        <fieldset [disabled]="saving()">
          <legend class="sr-only">Invoice details</legend>
          <div class="row g-2 mb-3">
            <div class="col-sm-4">
              <label class="form-label small mb-1" for="ooCurrency">Currency <span aria-hidden="true">*</span></label>
              <input id="ooCurrency" name="ooCurrency" type="text" maxlength="3" class="form-control" placeholder="TZS"
                     required [ngModel]="currency()" (ngModelChange)="currency.set($event ?? '')"
                     [attr.aria-invalid]="submitted() && !currencyOk() ? 'true' : null" />
            </div>
            <div class="col-sm-4">
              <label class="form-label small mb-1" for="ooDue">Due date <span aria-hidden="true">*</span></label>
              <input id="ooDue" name="ooDue" type="date" class="form-control" required [min]="today"
                     [ngModel]="dueOn()" (ngModelChange)="dueOn.set($event ?? '')"
                     [attr.aria-invalid]="submitted() && !dueOk() ? 'true' : null" />
            </div>
          </div>

          @for (l of lines(); track l.id; let i = $index) {
            <fieldset class="border rounded p-2 mb-2" data-testid="one-off-line">
              <legend class="small fw-semibold mb-1">Line {{ i + 1 }}</legend>
              <div class="row g-2">
                <div class="col-sm-4">
                  <label class="form-label small mb-1" [for]="'ooItem' + l.id">For <span aria-hidden="true">*</span></label>
                  <select [id]="'ooItem' + l.id" [name]="'ooItem' + l.id" class="form-select" required
                          [ngModel]="l.item" (ngModelChange)="patch(l.id, { item: $event })"
                          [attr.aria-invalid]="submitted() && !l.item ? 'true' : null">
                    <option value="">Choose</option>
                    @for (o of items; track o.code) { <option [value]="o.code">{{ o.label }}</option> }
                  </select>
                </div>
                <div class="col-sm-8">
                  <label class="form-label small mb-1" [for]="'ooDesc' + l.id">Description <span aria-hidden="true">*</span></label>
                  <input [id]="'ooDesc' + l.id" [name]="'ooDesc' + l.id" type="text" maxlength="200" class="form-control"
                         required [placeholder]="example(l.item)"
                         [ngModel]="l.description" (ngModelChange)="patch(l.id, { description: $event ?? '' })"
                         [attr.aria-invalid]="submitted() && !l.description.trim() ? 'true' : null" />
                </div>
                <div class="col-sm-3">
                  <label class="form-label small mb-1" [for]="'ooQty' + l.id">Quantity <span aria-hidden="true">*</span></label>
                  <input [id]="'ooQty' + l.id" [name]="'ooQty' + l.id" type="number" min="0.01" step="0.01"
                         class="form-control" required placeholder="1"
                         [ngModel]="l.quantity" (ngModelChange)="patch(l.id, { quantity: toNumber($event) })"
                         [attr.aria-invalid]="submitted() && !quantityOk(l) ? 'true' : null" />
                </div>
                <div class="col-sm-4">
                  <label class="form-label small mb-1" [for]="'ooPrice' + l.id">Unit price, before VAT <span aria-hidden="true">*</span></label>
                  <input [id]="'ooPrice' + l.id" [name]="'ooPrice' + l.id" type="number" min="0" step="0.01"
                         class="form-control" required placeholder="250000"
                         [ngModel]="l.unitPrice" (ngModelChange)="patch(l.id, { unitPrice: toNumber($event) })"
                         [attr.aria-invalid]="submitted() && !priceOk(l) ? 'true' : null" />
                </div>
                <div class="col-sm-5 d-flex align-items-end justify-content-between gap-2">
                  <span class="small">Amount: {{ amount(l) | number: '1.2-2' }}</span>
                  @if (lines().length > 1) {
                    <button type="button" class="btn btn-sm btn-outline-danger" (click)="removeLine(l.id)"
                            [attr.aria-label]="'Remove line ' + (i + 1)">Remove</button>
                  }
                </div>
              </div>
            </fieldset>
          }
          <button type="button" id="ooAddLine" class="btn btn-sm btn-outline-secondary" [disabled]="lines().length >= 50"
                  (click)="addLine()">Add line</button>
        </fieldset>

        <p class="mt-3 mb-1" aria-live="polite">
          Subtotal: <strong data-testid="one-off-subtotal">{{ subtotal() | number: '1.2-2' }} {{ currency().trim().toUpperCase() }}</strong>
        </p>
        <p class="small text-muted">VAT is added when the invoice is issued.</p>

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
    </app-modal>
  `,
})
export class OneOffInvoiceFormComponent {
  private readonly service = inject(SubscriptionService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private nextId = 1;

  /** The tenant's organisation uid. */
  readonly uid = input.required<string>();
  readonly closed = output<void>();
  readonly issued = output<SubscriptionInvoice>();

  readonly items = ITEMS;
  readonly today = localToday();
  readonly currency = signal('TZS');
  readonly dueOn = signal('');
  readonly lines = signal<LineForm[]>([this.blank()]);
  readonly submitted = signal(false);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  readonly subtotal = computed(() => this.lines().reduce((sum, l) => sum + this.amount(l), 0));
  readonly currencyOk = computed(() => /^[A-Za-z]{3}$/.test(this.currency().trim()));
  readonly dueOk = computed(() => this.dueOn() >= this.today);

  readonly errors = computed(() => {
    const errors: string[] = [];
    if (!this.currencyOk()) errors.push('Enter a 3-letter currency, such as TZS.');
    if (!this.dueOn()) errors.push('Enter the due date.');
    else if (!this.dueOk()) errors.push('The due date cannot be in the past.');
    this.lines().forEach((l, i) => {
      const at = `Line ${i + 1}: `;
      if (!l.item) errors.push(at + 'choose what it is for.');
      if (!l.description.trim()) errors.push(at + 'enter a description.');
      if (!this.quantityOk(l)) errors.push(at + 'enter a quantity of more than 0, up to 100,000, with at most 2 decimals.');
      if (!this.priceOk(l)) errors.push(at + 'enter a price of 0 or more, with at most 2 decimals.');
    });
    if (errors.length === 0 && this.subtotal() <= 0) errors.push('The invoice total must be more than 0.');
    return errors;
  });

  quantityOk(l: LineForm): boolean {
    return l.quantity !== null && l.quantity >= 0.01 && l.quantity <= 100_000 && hasTwoDecimals(l.quantity);
  }

  priceOk(l: LineForm): boolean {
    return l.unitPrice !== null && l.unitPrice >= 0 && l.unitPrice <= 10_000_000_000 && hasTwoDecimals(l.unitPrice);
  }

  /** Rounded to cents, as the server does. */
  amount(l: LineForm): number {
    return Math.round((Math.round((l.quantity ?? 0) * 100) * Math.round((l.unitPrice ?? 0) * 100)) / 100) / 100;
  }

  example(item: OneOffItem | ''): string {
    return ITEMS.find((i) => i.code === item)?.example ?? 'What you are charging for';
  }

  patch(id: number, change: Partial<LineForm>): void {
    this.lines.update((all) => all.map((l) => (l.id === id ? { ...l, ...change } : l)));
  }

  addLine(): void {
    const line = this.blank();
    this.lines.update((all) => [...all, line]);
    this.focus(`#ooItem${line.id}`);
  }

  removeLine(id: number): void {
    this.lines.update((all) => all.filter((l) => l.id !== id));
    this.focus('#ooAddLine');
  }

  toNumber(v: unknown): number | null {
    if (v === null || v === undefined || v === '') return null;
    const n = Number(v);
    return Number.isNaN(n) ? null : n;
  }

  save(): void {
    this.submitted.set(true);
    this.error.set(null);
    if (this.saving() || this.errors().length > 0) return;
    this.saving.set(true);
    this.service
      .issueOneOffInvoice(this.uid(), {
        currencyCode: this.currency().trim().toUpperCase(),
        dueOn: this.dueOn(),
        // errors() is empty, so every field is filled in.
        lines: this.lines().map((l) => ({ ...l, id: undefined, description: l.description.trim() }) as OneOffLine),
      })
      .subscribe({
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

  private blank(): LineForm {
    return { id: this.nextId++, item: '', description: '', quantity: 1, unitPrice: null };
  }

  /** After the change has rendered, so the keyboard user is not dropped at the top of the page. */
  private focus(selector: string): void {
    setTimeout(() => this.host.nativeElement.querySelector<HTMLElement>(selector)?.focus());
  }
}
