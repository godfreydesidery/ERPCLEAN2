import { Signal, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { Observable, catchError, debounceTime, distinctUntilChanged, of, switchMap, tap } from 'rxjs';
import { PendingOperationType } from './models/pending-operation.model';
import { PendingOperationsService } from './pending-operations.service';

/**
 * Tells a payment or journal form whether what is on screen must be sent for approval instead of
 * being posted (ADR-0084 B-1). It follows the amount as it is typed.
 *
 * The answer can go stale between asking and saving, so the server's refusal (409) is the rule:
 * call {@link recheck} on one and let the button change. If the question itself fails, the form
 * keeps its normal button and the server still decides.
 *
 * Call from a field initialiser or constructor.
 */
export function approvalCheck(
  documentType: PendingOperationType,
  amount: Signal<number>,
  branchUid: Signal<string> = signal(''),
): { required: Signal<boolean>; recheck: () => Observable<boolean> } {
  const service = inject(PendingOperationsService);
  const required = signal(false);
  const question = computed(() => `${amount()}|${branchUid()}`);

  const ask = (): Observable<boolean> =>
    (amount() > 0 ? service.isRequired(documentType, amount(), branchUid() || undefined) : of(false)).pipe(
      catchError(() => of(false)),
      tap((answer) => required.set(answer)),
    );

  toObservable(question)
    .pipe(debounceTime(300), distinctUntilChanged(), switchMap(ask), takeUntilDestroyed())
    .subscribe();

  return { required: required.asReadonly(), recheck: ask };
}
