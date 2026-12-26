import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Subject, catchError, debounceTime, distinctUntilChanged, of, switchMap } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { formatDate } from '../../../shared/date.util';
import { serverMessage } from '../../../shared/server-message';
import { EqualMedicineDto, MEDICINE_CLASS_LABELS, MedicineClass, MedicineDto } from './pharmacy.model';
import { PharmacyService } from './pharmacy.service';

const CLASSIFY = 'PHARMACY.MEDICINE.CLASSIFY';

const FORMS = ['Tablet', 'Capsule', 'Syrup', 'Suspension', 'Injection', 'Cream', 'Ointment', 'Drops', 'Inhaler', 'Sachet'];

/**
 * The medicine fields of one product (ADR-0087), placed on the product screens. Saved on its own
 * (separate endpoint and permission). Shown to someone who may set the class, or when the product
 * already carries medicine details; a shop that sells no medicines sees nothing.
 */
@Component({
  selector: 'app-medicine-card',
  imports: [FormsModule],
  template: `
    @if (visible()) {
      <div class="erp-card erp-card--overflow-visible mb-3">
        <div class="erp-card__head"><h2>Medicine</h2></div>
        <div class="erp-card__body">
          @if (loadError(); as msg) {
            <p class="text-danger small mb-0" role="alert">{{ msg }}</p>
          } @else if (!loaded()) {
            <output class="text-muted small">Loading the medicine details…</output>
          } @else {
            <form (ngSubmit)="save()" aria-label="Medicine details">
              <div class="row g-2">
                <div class="col-12 col-md-6">
                  <label class="form-label" for="medGeneric">Generic name</label>
                  <input id="medGeneric" name="medGeneric" class="form-control" maxlength="200" autocomplete="off"
                         list="medGenericList" aria-describedby="medGenericHint" [disabled]="!canEdit()"
                         [ngModel]="genericName()" (ngModelChange)="onGeneric($event)" />
                  <datalist id="medGenericList">
                    @for (n of suggestions(); track n) { <option [value]="n"></option> }
                  </datalist>
                  <span class="hint" id="medGenericHint">
                    The name of the medicine itself, not the brand. Spell it the same on every brand.
                  </span>
                </div>
                <div class="col-6 col-md-3">
                  <label class="form-label" for="medStrength">Strength</label>
                  <input id="medStrength" name="medStrength" class="form-control" maxlength="80" autocomplete="off"
                         placeholder="e.g. 500 mg" [disabled]="!canEdit()"
                         [ngModel]="strength()" (ngModelChange)="strength.set($event)" />
                </div>
                <div class="col-6 col-md-3">
                  <label class="form-label" for="medForm">Form</label>
                  <input id="medForm" name="medForm" class="form-control" maxlength="40" autocomplete="off"
                         list="medFormList" placeholder="e.g. Tablet" [disabled]="!canEdit()"
                         [ngModel]="dosageForm()" (ngModelChange)="dosageForm.set($event)" />
                  <datalist id="medFormList">
                    @for (f of forms; track f) { <option [value]="f"></option> }
                  </datalist>
                </div>
                <div class="col-12 col-md-6">
                  <label class="form-label" for="medClass">Class</label>
                  <select id="medClass" name="medClass" class="form-select" aria-describedby="medClassHint"
                          [disabled]="!canEdit()" [ngModel]="medicineClass()" (ngModelChange)="medicineClass.set($event)">
                    @for (c of classes; track c) { <option [value]="c">{{ classLabels[c] }}</option> }
                  </select>
                  <span class="hint" id="medClassHint">
                    @if (medicineClass() === 'CONTROLLED') {
                      Every movement goes into the controlled register. The item is tracked by batch, and a batch
                      number is needed when it is received.
                    } @else {
                      Ask a pharmacist which medicines need a prescription.
                    }
                  </span>
                </div>
              </div>
              @if (medicine()?.controlledSince; as since) {
                <p class="small text-muted mt-2 mb-0">In the controlled register since {{ date(since) }}.</p>
              }
              @if (error(); as msg) { <p class="text-danger small mt-2 mb-0" role="alert">{{ msg }}</p> }
              @if (canEdit()) {
                <button type="submit" class="btn btn-primary mt-3" [disabled]="saving()">
                  {{ saving() ? 'Saving…' : 'Save medicine details' }}
                </button>
              }
            </form>
            @if (equals().length > 0) {
              <h3 class="h6 mt-3">Same medicine, other items</h3>
              <ul class="list-unstyled small mb-0">
                @for (e of equals(); track e.productUid) {
                  <li>{{ e.name }} ({{ e.code }}): {{ e.inDateQty }} {{ e.baseUnitName }} in date at this branch</li>
                }
              </ul>
            }
          }
        </div>
      </div>
    }
  `,
})
export class MedicineCardComponent {
  private readonly pharmacy = inject(PharmacyService);
  private readonly session = inject(SessionStore);
  private readonly alerts = inject(AlertService);

  readonly productUid = input.required<string>();
  /** Used only for the generic-name suggestions. */
  readonly companyId = input<string>('');
  /** True when the product already carries medicine details (ProductModel.medicine). */
  readonly hasDetails = input(false);

  readonly canEdit = computed(() => this.session.hasPermission(CLASSIFY));
  readonly visible = computed(() => this.canEdit() || this.hasDetails());

  readonly medicine = signal<MedicineDto | null>(null);
  readonly loaded = signal(false);
  readonly loadError = signal<string | null>(null);
  readonly genericName = signal('');
  readonly strength = signal('');
  readonly dosageForm = signal('');
  readonly medicineClass = signal<MedicineClass>('GENERAL');
  readonly suggestions = signal<string[]>([]);
  readonly equals = signal<EqualMedicineDto[]>([]);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  protected readonly classes: MedicineClass[] = ['GENERAL', 'PRESCRIPTION', 'CONTROLLED'];
  protected readonly classLabels = MEDICINE_CLASS_LABELS;
  protected readonly forms = FORMS;
  protected readonly date = formatDate;

  private readonly typed = new Subject<string>();

  constructor() {
    this.typed
      .pipe(
        debounceTime(250),
        distinctUntilChanged(),
        switchMap((q) =>
          q.trim() && this.companyId()
            ? this.pharmacy.genericNames(this.companyId(), q.trim()).pipe(catchError(() => of([] as string[])))
            : of([] as string[]),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((names) => this.suggestions.set(names));
    effect(() => {
      const uid = this.productUid();
      if (this.visible()) untracked(() => this.load(uid));
    });
  }

  onGeneric(value: string): void {
    this.genericName.set(value);
    this.typed.next(value);
  }

  private load(uid: string): void {
    this.loaded.set(false);
    this.loadError.set(null);
    this.pharmacy.medicine(uid).subscribe({
      next: (m) => this.show(m),
      error: (err: unknown) => this.loadError.set(serverMessage(err, 'Could not load the medicine details.')),
    });
  }

  private show(m: MedicineDto): void {
    this.medicine.set(m);
    this.genericName.set(m.genericName ?? '');
    this.strength.set(m.strength ?? '');
    this.dosageForm.set(m.dosageForm ?? '');
    this.medicineClass.set(m.medicineClass ?? 'GENERAL');
    this.loaded.set(true);
    this.equals.set([]);
    if (m.genericName) {
      // Extra information only: a failure leaves the list out.
      this.pharmacy.equalMedicines(m.productUid).subscribe({
        next: (list) => this.equals.set((list ?? []).filter((e) => e.productUid !== m.productUid)),
        error: () => this.equals.set([]),
      });
    }
  }

  save(): void {
    if (!this.canEdit() || this.saving()) return;
    this.saving.set(true);
    this.error.set(null);
    this.pharmacy
      .saveMedicine(this.productUid(), {
        genericName: this.genericName().trim() || null,
        strength: this.strength().trim() || null,
        dosageForm: this.dosageForm().trim() || null,
        medicineClass: this.medicineClass(),
      })
      .subscribe({
        next: (m) => {
          this.saving.set(false);
          this.show(m);
          this.alerts.success('Medicine details saved', m.productName);
        },
        error: (err: unknown) => {
          this.saving.set(false);
          this.error.set(serverMessage(err, 'Could not save. Please try again.'));
        },
      });
  }
}
