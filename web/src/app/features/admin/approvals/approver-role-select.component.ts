import { ChangeDetectionStrategy, Component, computed, inject, input, output } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, map, of } from 'rxjs';
import { LookupFailure, LookupNoticeComponent, lookupFailure } from '../../../shared/lookup-access';
import { ApprovalsService } from './approvals.service';
import { ApproverRoleDto } from './models/approvals.model';

interface RoleList {
  rows: ApproverRoleDto[];
  state: 'loading' | 'idle' | LookupFailure;
}

/** Picks the role that approves one step, by its name (#563 W19). The value is the role's code. */
@Component({
  selector: 'app-approver-role-select',
  imports: [LookupNoticeComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <select class="form-select form-select-sm" required
            [attr.aria-label]="'Step ' + step() + ' approver role'"
            [disabled]="disabled() || list().state === 'loading'"
            (change)="valueChange.emit($any($event.target).value)">
      <option value="" [selected]="!value()">
        {{ list().state === 'loading' ? 'Loading roles…' : 'Choose a role' }}
      </option>
      @for (r of options(); track r.code) {
        <option [value]="r.code" [selected]="r.code === value()">{{ r.name }}</option>
      }
    </select>
    <app-lookup-notice [state]="list().state" what="role" />
  `,
  styles: ':host { flex: 1 1 auto; min-width: 0; }',
})
export class ApproverRoleSelectComponent {
  readonly value = input('');
  readonly step = input.required<string | number>();
  readonly disabled = input(false);
  readonly valueChange = output<string>();

  protected readonly list = toSignal(
    inject(ApprovalsService).listApproverRoles().pipe(
      map((rows): RoleList => ({ rows, state: 'idle' })),
      catchError((err: unknown) => of<RoleList>({ rows: [], state: lookupFailure(err) })),
    ),
    { initialValue: { rows: [], state: 'loading' } as RoleList },
  );

  /** Active roles, plus the one already chosen whatever became of it. */
  protected readonly options = computed(() => {
    const chosen = this.value();
    const rows = this.list().rows.filter((r) => r.active || r.code === chosen);
    return chosen && !rows.some((r) => r.code === chosen)
      ? [{ code: chosen, name: chosen, active: false }, ...rows]
      : rows;
  });
}
