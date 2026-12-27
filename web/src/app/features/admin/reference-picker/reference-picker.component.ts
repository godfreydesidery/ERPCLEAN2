import { ChangeDetectionStrategy, Component, computed, forwardRef, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { ControlValueAccessor, FormsModule, NG_VALUE_ACCESSOR } from '@angular/forms';
import { Observable, catchError, map, of, startWith, switchMap } from 'rxjs';
import { LookupFailure, LookupNoticeComponent, lookupFailure } from '../../../shared/lookup-access';
import { UidOption, UidPickerComponent } from '../../../shared/uid-picker/uid-picker.component';
import { ReferenceKind, ReferenceOption, ReferenceOptionsService, ReferenceQuery } from './reference-options.service';

type State = 'loading' | 'idle' | LookupFailure;
interface Loaded { state: State; rows: readonly ReferenceOption[] }

/** What each list is called when it cannot be shown ("You don't have access to the … list"). */
const LIST_NAMES: Record<ReferenceKind, string> = {
  account: 'account',
  branch: 'branch',
  cashAccount: 'cash and bank account',
  costCentre: 'cost centre',
  dimensionValue: 'parent value',
  fiscalPeriod: 'accounting period',
  leaveType: 'leave type',
  recipe: 'recipe',
  user: 'user',
};

/**
 * Picks an account, period, leave type, branch, cost centre, recipe or user by code and name, where
 * a form used to ask for an internal number (W8). It loads its own list and holds the id or the uid,
 * whichever the request wants:
 *
 * ```html
 * <app-reference-picker kind="account" valueKey="id" [companyId]="selectedCompanyId()"
 *                       id="lnGl" name="lnGl" [(ngModel)]="fGlAccountId" [required]="true" />
 * ```
 *
 * If the user may not read the list, it says so instead of showing an empty box. A current value
 * that is no longer active stays selected, so saving an old record does not blank it.
 */
@Component({
  selector: 'app-reference-picker',
  standalone: true,
  imports: [FormsModule, UidPickerComponent, LookupNoticeComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[attr.id]': 'null' },
  providers: [
    { provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => ReferencePickerComponent), multi: true },
  ],
  template: `
    <app-uid-picker [id]="id()" [options]="options()" [placeholder]="prompt()" [required]="required()"
                    [ngModel]="value()" (ngModelChange)="pick($event)"
                    [ngModelOptions]="{ standalone: true }"
                    [disabled]="disabled() || formDisabled() || loaded().state !== 'idle'" />
    <app-lookup-notice [state]="loaded().state" [what]="listName()" />
  `,
})
export class ReferencePickerComponent implements ControlValueAccessor {
  private readonly service = inject(ReferenceOptionsService);

  readonly kind = input.required<ReferenceKind>();
  /** Which identity the form holds. */
  readonly valueKey = input.required<'id' | 'uid'>();
  readonly companyId = input<string | null | undefined>('');
  /** The dimension (kind dimensionValue) or finished product (kind recipe) the list belongs to. */
  readonly parentUid = input<string | null | undefined>('');
  /** The finished product's numeric id (kind recipe), where the screen has no product uid. */
  readonly parentId = input<string | null | undefined>('');
  /** A row that must not be offered, e.g. a value as its own parent. */
  readonly excludeUid = input<string>('');
  readonly id = input<string | undefined>(undefined);
  readonly placeholder = input<string>('');
  readonly required = input<boolean>(false);
  readonly disabled = input<boolean>(false);

  protected readonly value = signal('');
  protected readonly formDisabled = signal(false);
  protected readonly loaded = signal<Loaded>({ state: 'loading', rows: [] });

  private readonly query = computed<ReferenceQuery>(() => ({
    kind: this.kind(),
    companyId: this.companyId() ?? '',
    parentUid: this.parentUid() ?? '',
    parentId: this.parentId() ?? '',
  }));

  protected readonly listName = computed(() => LIST_NAMES[this.kind()]);

  protected readonly prompt = computed(() => {
    if (this.kind() === 'recipe' && !this.parentUid() && !this.parentId()) return 'Choose the product first';
    if (this.loaded().state === 'loading') return 'Loading…';
    return this.placeholder() || `Select ${this.listName()}`;
  });

  protected readonly options = computed<UidOption[]>(() => {
    const key = this.valueKey();
    return this.loaded().rows
      .filter((r) => r.uid !== this.excludeUid() && (r.active || r[key] === this.value()))
      .map((r) => ({ uid: r[key], label: r.label, hint: r.hint }));
  });

  constructor() {
    toObservable(this.query)
      .pipe(switchMap((q) => this.fetch(q)), takeUntilDestroyed())
      .subscribe((l) => this.loaded.set(l));
  }

  private fetch(q: ReferenceQuery): Observable<Loaded> {
    if (q.kind === 'recipe' && !q.parentUid && !q.parentId) return of<Loaded>({ state: 'idle', rows: [] });
    // Users are not listed per company, and a dimension's values hang off the dimension.
    const ready = q.kind === 'user' || (q.kind === 'dimensionValue' ? !!q.parentUid : !!q.companyId);
    if (!ready) return of<Loaded>({ state: 'loading', rows: [] });
    return this.service.load(q).pipe(
      map((rows): Loaded => ({ state: 'idle', rows })),
      catchError((err: unknown) => of<Loaded>({ state: lookupFailure(err), rows: [] })),
      startWith<Loaded>({ state: 'loading', rows: [] }),
    );
  }

  protected pick(v: string): void {
    this.value.set(v);
    this.onChange(v);
    this.onTouched();
  }

  private onChange: (v: string) => void = () => {};
  private onTouched: () => void = () => {};

  writeValue(v: string | number | null): void {
    this.value.set(v === null || v === undefined ? '' : String(v));
  }
  registerOnChange(fn: (v: string) => void): void {
    this.onChange = fn;
  }
  registerOnTouched(fn: () => void): void {
    this.onTouched = fn;
  }
  setDisabledState(disabled: boolean): void {
    this.formDisabled.set(disabled);
  }
}
