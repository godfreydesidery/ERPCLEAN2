import { Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';

/** Why a margin is negative, as the server worked it out (issue #598). */
export type MarginNote = 'GIVEN_FREE' | 'COST_MAY_INCLUDE_VAT' | 'BELOW_COST';

const LABELS: Record<MarginNote, string> = {
  GIVEN_FREE: 'given free',
  COST_MAY_INCLUDE_VAT: 'cost may include VAT',
  BELOW_COST: 'sold below cost',
};

/** The reason, in small print under one negative figure. Renders nothing without a reason. */
@Component({
  selector: 'app-margin-note',
  template: `@if (note(); as n) {<div class="small text-danger">{{ labels[n] }}</div>}`,
})
export class MarginNoteComponent {
  readonly note = input<MarginNote | null | undefined>(null);
  protected readonly labels = LABELS;
}

/** How the margin is worked out, and what to do about the negative ones. */
@Component({
  selector: 'app-margin-basis',
  imports: [RouterLink],
  template: `
    <p class="text-muted small mb-2">{{ word() }} = sales without VAT, less cost.</p>
    @if (summary(); as text) {
      <div class="alert alert-warning py-2 px-3 small mb-3" role="note">
        <strong>Some figures are negative:</strong> {{ text }}.
        @if (vatSuspected()) {
          If you type costs with VAT in them, normal sales look like losses. Type costs without VAT,
          or, if the business is not registered for VAT, say so on the company.
        }
        @if (canOpenSetupCheck()) {
          <a routerLink="/admin/setup-check">Open the Set-up check</a>.
        }
      </div>
    }
  `,
})
export class MarginBasisComponent {
  private readonly session = inject(SessionStore);

  readonly word = input('Margin');
  readonly rows = input<readonly { marginNote?: MarginNote | null }[]>([]);

  readonly summary = computed(() =>
    (Object.keys(LABELS) as MarginNote[])
      .map((n) => ({ n, count: this.rows().filter((r) => r.marginNote === n).length }))
      .filter((x) => x.count > 0)
      .map((x) => `${LABELS[x.n]} (${x.count} ${x.count === 1 ? 'item' : 'items'})`)
      .join(', '),
  );
  readonly vatSuspected = computed(() =>
    this.rows().some((r) => r.marginNote === 'COST_MAY_INCLUDE_VAT'),
  );
  /** The page opens for other codes too; these two own the lines about VAT and costs. */
  readonly canOpenSetupCheck = computed(
    () => this.session.hasPermission('COMPANY.MANAGE') || this.session.hasPermission('PRODUCT.MANAGE'),
  );
}
