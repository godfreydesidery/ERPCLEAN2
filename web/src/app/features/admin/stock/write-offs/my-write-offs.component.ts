import { Component, inject, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, map, of, switchMap } from 'rxjs';
import { SessionStore } from '../../../../core/auth/session.store';
import { AppDatePipe } from '../../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../../shared/enum-label.pipe';
import { WriteOffDto, reasonLabel } from './write-off.model';
import { WriteOffService } from './write-off.service';

const SHOWN = 10;
/** Someone who sees everyone's write-offs gets a longer page, to find their own in it. */
const SEARCHED = 50;

/** The signed-in person's own latest write-offs and what became of them. */
@Component({
  selector: 'app-my-write-offs',
  imports: [RouterLink, AppDatePipe, EnumLabelPipe],
  templateUrl: './my-write-offs.component.html',
})
export class MyWriteOffsComponent {
  private readonly writeOffs = inject(WriteOffService);
  /** Without this permission the server returns only the caller's own documents. */
  private readonly seesAll = inject(SessionStore).hasPermission('INVENTORY.EXPIRY.VIEW');

  /** Change it to read the list again. */
  readonly version = input(0);

  /** undefined while loading, null when the list could not be read. */
  readonly rows = toSignal<WriteOffDto[] | null | undefined>(
    toObservable(this.version).pipe(
      switchMap(() =>
        this.writeOffs
          .list({ status: '', reason: '', from: '', to: '' }, 0, this.seesAll ? SEARCHED : SHOWN)
          .pipe(
            map(({ rows }) => (this.seesAll ? rows.filter((r) => r.submittedByMe) : rows).slice(0, SHOWN)),
            catchError(() => of(null)),
          ),
      ),
    ),
  );

  protected readonly reasonLabel = reasonLabel;
}
