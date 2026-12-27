import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

/**
 * What a list shows when it has no rows. While a search or filter is on, it says that nothing
 * matches and offers Clear, so staff never read an empty search as "the records are gone" (W4).
 * With no filter it shows the list's own text (the projected content):
 *
 * ```html
 * <app-empty-list icon="bi-people" [filtered]="!!searchQ().trim()" (cleared)="clearSearch()">
 *   No customers yet. Add one above.
 * </app-empty-list>
 * ```
 */
@Component({
  selector: 'app-empty-list',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="erp-empty">
      @if (filtered()) {
        <i class="bi bi-search" aria-hidden="true"></i>
        Nothing matches your search.
        <div class="mt-2">
          <button type="button" class="btn btn-sm btn-outline-secondary" (click)="cleared.emit()">Clear</button>
        </div>
      } @else {
        <i class="bi" [class]="icon()" aria-hidden="true"></i>
        <ng-content />
      }
    </div>
  `,
})
export class EmptyListComponent {
  /** Bootstrap icon class of the list, e.g. `bi-people`. */
  readonly icon = input<string>('bi-inbox');
  /** True while any search text or filter narrows the list. */
  readonly filtered = input<boolean>(false);
  /** Clear was pressed: the list must drop its search and filters and load again. */
  readonly cleared = output<void>();
}
