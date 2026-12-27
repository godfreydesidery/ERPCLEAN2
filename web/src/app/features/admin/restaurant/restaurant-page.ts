import { HttpErrorResponse } from '@angular/common/http';
import { Component, Signal, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable, map, of, shareReplay, switchMap, take } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { SessionStore } from '../../../core/auth/session.store';
import { UidOption, UidSearchFn } from '../../../shared/uid-picker/uid-picker.component';
import { ProductModel } from '../models/product.model';
import { UserBranch } from '../models/user-branch.model';
import { ProductService } from '../products/product.service';
import { BatchContextService } from '../stock/batches/batch-context.service';

/** What the restaurant screens share: the branch being looked at, page states, the item search. */

export type PageState = 'loading' | 'idle' | 'error' | 'forbidden';

export function failedState(err: unknown): PageState {
  return err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error';
}

export interface BranchChoice {
  readonly branches: Signal<UserBranch[]>;
  readonly branchUid: Signal<string>;
  choose(uid: string): void;
  /** Finds the user's branches, then runs `load`; it runs again on every change of branch. */
  start(load: () => void): void;
}

/** The user's branches with the active one chosen. */
export function injectBranchChoice(): BranchChoice {
  const auth = inject(AuthService);
  const session = inject(SessionStore);
  const branches = signal<UserBranch[]>([]);
  const branchUid = signal('');
  let reload: () => void = () => undefined;
  return {
    branches,
    branchUid,
    choose: (uid) => {
      branchUid.set(uid);
      reload();
    },
    start: (load) => {
      reload = load;
      auth.myBranches().subscribe({
        next: (list) => {
          branches.set(list);
          const active = session.activeBranchUid();
          const pick =
            list.find((b) => b.branchUid === active) ?? list.find((b) => b.isDefault) ?? list[0];
          branchUid.set(pick?.branchUid ?? '');
          load();
        },
        // The server falls back to the active branch from the session header.
        error: () => load(),
      });
    },
  };
}

/** How many items one search asks for when only some of them are offered. */
const FILTERED_SEARCH_SIZE = 100;

/** A server-side item search that offers only the items `keep` accepts. */
export function injectItemSearch(keep: (p: ProductModel) => boolean): UidSearchFn {
  const products = inject(ProductService);
  const company$ = inject(BatchContextService).company().pipe(shareReplay(1));
  return (q: string): Observable<readonly UidOption[]> =>
    company$.pipe(
      take(1),
      switchMap((company) =>
        company
          ? products.list(company.id, q, 0, FILTERED_SEARCH_SIZE).pipe(
              map(({ rows }) =>
                rows
                  .filter((p) => p.status === 'ACTIVE' && keep(p))
                  .map((p) => ({ uid: p.uid, label: p.name, hint: p.code })),
              ),
            )
          : of([]),
      ),
    );
}

/** The branch drop-down; nothing when the user has one branch. */
@Component({
  selector: 'app-restaurant-branch',
  imports: [FormsModule],
  template: `
    @if (choice().branches().length > 1) {
      <div style="max-width: 320px">
        <label class="form-label small text-muted mb-1" [for]="fieldId()">Branch</label>
        <select class="form-select" [id]="fieldId()" [name]="fieldId()"
                [ngModel]="choice().branchUid()" (ngModelChange)="choice().choose($event)">
          @for (b of choice().branches(); track b.branchUid) {
            <option [value]="b.branchUid">{{ b.branchName }}</option>
          }
        </select>
      </div>
    }
  `,
})
export class RestaurantBranchComponent {
  readonly fieldId = input.required<string>();
  readonly choice = input.required<BranchChoice>();
}

/** Loading, failed or not allowed; nothing once the page is ready. */
@Component({
  selector: 'app-restaurant-state',
  template: `
    @switch (state()) {
      @case ('loading') {
        <output class="text-muted d-flex align-items-center gap-2">
          <span class="spinner-border spinner-border-sm" aria-hidden="true"></span>Loading {{ what() }}…
        </output>
      }
      @case ('error') {
        <p class="text-danger" role="alert">
          <i class="bi bi-exclamation-circle me-1" aria-hidden="true"></i>Could not load {{ what() }}. Please try again.
        </p>
      }
      @case ('forbidden') {
        <p class="text-muted">
          <i class="bi bi-shield-lock me-1" aria-hidden="true"></i>You don't have permission to see {{ what() }} for this branch.
        </p>
      }
    }
  `,
})
export class RestaurantStateComponent {
  readonly state = input.required<PageState>();
  readonly what = input.required<string>();
}
