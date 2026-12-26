import { Component, computed, input, output } from '@angular/core';
import { FormsModule } from '@angular/forms';

/** One number per line; blanks dropped, upper case (as the server stores them). */
export function parseSerials(raw: string | null | undefined): string[] {
  return (raw ?? '')
    .split(/[\n,;]+/)
    .map((s) => s.trim().toUpperCase())
    .filter((s) => s.length > 0);
}

/**
 * Where a set of numbers falls short for `expected` units, in words for the user; null when fine.
 * The server checks again, including that each unit is in stock.
 */
export function serialsProblem(product: string, expected: number, serials: readonly string[]): string | null {
  const repeated = serials.find((s, i) => serials.indexOf(s) !== i);
  if (repeated) return `IMEI / serial number ${repeated} is entered twice for ${product}.`;
  if (!Number.isInteger(expected)) return `${product} is tracked by IMEI / serial number, so its quantity must be whole.`;
  if (serials.length !== expected) {
    return `Enter ${expected} IMEI / serial number${expected === 1 ? '' : 's'} for ${product} (${serials.length} entered).`;
  }
  return null;
}

/**
 * IMEI / serial number entry for one line (ADR-0078): one number per line of text, so a scanner that
 * sends Enter after each code fills it by itself. `expected` null means "any count".
 */
@Component({
  selector: 'app-serial-numbers',
  imports: [FormsModule],
  template: `
    <label class="form-label small text-muted mb-1" [for]="fieldId()">
      IMEI / serial numbers<span class="visually-hidden"> for {{ product() }}</span>
      <span class="fw-normal">(one per line)</span>
    </label>
    <textarea class="form-control form-control-sm mono" rows="3" style="min-width:200px;max-width:320px"
              autocomplete="off" spellcheck="false"
              [id]="fieldId()" [name]="fieldId()"
              [attr.aria-describedby]="fieldId() + '-count'"
              [ngModel]="value()" (ngModelChange)="valueChange.emit($event)"
              [ngModelOptions]="{ standalone: true }"
              [disabled]="disabled()"></textarea>
    <div class="form-text small" [id]="fieldId() + '-count'" aria-live="polite">{{ countText() }}</div>
  `,
})
export class SerialNumbersComponent {
  readonly fieldId = input.required<string>();
  readonly product = input.required<string>();
  readonly value = input('');
  readonly expected = input<number | null>(null);
  readonly disabled = input(false);
  readonly valueChange = output<string>();

  readonly countText = computed(() => {
    const n = parseSerials(this.value()).length;
    const expected = this.expected();
    return expected === null ? `${n} entered` : `${n} of ${expected} entered`;
  });
}
