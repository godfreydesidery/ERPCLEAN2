import { Component, OnInit, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable, map } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { todayLocal } from '../../../shared/date.util';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { serverMessage } from '../../../shared/server-message';
import { UidOption, UidPickerComponent, UidSearchFn } from '../../../shared/uid-picker/uid-picker.component';
import { PRODUCT_PICKER_SEARCH_SIZE, ProductService } from '../products/product.service';
import { PrescriptionDto, SavePrescriptionRequest, medicineLabel } from './pharmacy.model';
import { PharmacyService } from './pharmacy.service';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';

interface LineForm {
  /** Stable key for the template; not sent. */
  readonly key: number;
  productUid: string;
  qty: number | string | null;
  directions: string;
  allowEqual: boolean;
  /** Seed so an existing line shows its item name. */
  readonly seed: readonly UidOption[];
}

/**
 * Record or change a prescription (ADR-0087), as a pop-up. A patient can be added without leaving
 * the form. Changing is offered only before the first supply (the server's `editable`).
 */
@Component({
  selector: 'app-prescription-form',
  imports: [RequiredFieldsDirective, FormsModule, ModalComponent, UidPickerComponent],
  template: `
    <app-modal [title]="prescription() ? 'Change prescription' : 'New prescription'" size="lg" [busy]="saving()"
               (closed)="cancelled.emit()">
      <form appRequiredFields (ngSubmit)="save()" aria-label="Prescription">
        <h3 class="h6">Patient</h3>
        @if (!newPatient()) {
          <div class="row g-2 align-items-end mb-2">
            <div class="col-12 col-md-8">
              <label class="form-label" for="rxPatient">Patient <span class="text-danger" aria-hidden="true">*</span></label>
              <app-uid-picker id="rxPatient" name="rxPatient" placeholder="Type a name or phone"
                              [search]="searchPatients" [options]="patientSeed()" [required]="true"
                              [ngModel]="patientUid()" (ngModelChange)="patientUid.set($event)" />
            </div>
            <div class="col-12 col-md-4">
              <button type="button" class="btn btn-outline-secondary" (click)="newPatient.set(true)">
                <i class="bi bi-person-plus me-1" aria-hidden="true"></i>New patient
              </button>
            </div>
          </div>
        } @else {
          <fieldset class="row g-2 mb-2">
            <legend class="visually-hidden">New patient</legend>
            <div class="col-12 col-md-5">
              <label class="form-label" for="newPatientName">Patient’s full name <span class="text-danger" aria-hidden="true">*</span></label>
              <input id="newPatientName" required name="newPatientName" class="form-control" maxlength="200" autocomplete="off"
                     [ngModel]="newName()" (ngModelChange)="newName.set($event)" />
            </div>
            <div class="col-12 col-sm-6 col-md-3">
              <label class="form-label" for="newPatientPhone">Phone</label>
              <input id="newPatientPhone" name="newPatientPhone" type="tel" class="form-control" maxlength="40"
                     autocomplete="off" [ngModel]="newPhone()" (ngModelChange)="newPhone.set($event)" />
            </div>
            <div class="col-12 col-sm-6 col-md-4">
              <label class="form-label" for="newPatientBirth">Date of birth</label>
              <input id="newPatientBirth" name="newPatientBirth" type="date" class="form-control"
                     [ngModel]="newBirth()" (ngModelChange)="newBirth.set($event)" />
            </div>
            <div class="col-12">
              <button type="button" class="btn btn-link btn-sm p-0" (click)="newPatient.set(false)">
                Choose an existing patient instead
              </button>
            </div>
          </fieldset>
        }

        <h3 class="h6 mt-3">Prescriber</h3>
        <div class="row g-2">
          <div class="col-12 col-md-6">
            <label class="form-label" for="rxPrescriber">Prescriber’s name <span class="text-danger" aria-hidden="true">*</span></label>
            <input id="rxPrescriber" required name="rxPrescriber" class="form-control" maxlength="200" autocomplete="off"
                   [ngModel]="prescriberName()" (ngModelChange)="prescriberName.set($event)" />
          </div>
          <div class="col-12 col-md-6">
            <label class="form-label" for="rxRegNo">Prescriber’s registration number</label>
            <input id="rxRegNo" name="rxRegNo" class="form-control" maxlength="60" autocomplete="off"
                   [ngModel]="prescriberRegNo()" (ngModelChange)="prescriberRegNo.set($event)" />
          </div>
          <div class="col-12 col-md-6">
            <label class="form-label" for="rxFacility">Hospital or clinic</label>
            <input id="rxFacility" name="rxFacility" class="form-control" maxlength="200" autocomplete="off"
                   [ngModel]="facilityName()" (ngModelChange)="facilityName.set($event)" />
          </div>
          <div class="col-12 col-md-6">
            <label class="form-label" for="rxPaper">Number on the paper</label>
            <input id="rxPaper" name="rxPaper" class="form-control" maxlength="60" autocomplete="off"
                   [ngModel]="paperNumber()" (ngModelChange)="paperNumber.set($event)" />
          </div>
          <div class="col-6 col-md-3">
            <label class="form-label" for="rxOn">Written on <span class="text-danger" aria-hidden="true">*</span></label>
            <input id="rxOn" required name="rxOn" type="date" class="form-control"
                   [ngModel]="prescribedOn()" (ngModelChange)="prescribedOn.set($event)" />
          </div>
          <div class="col-6 col-md-3">
            <label class="form-label" for="rxValid">Valid until</label>
            <input id="rxValid" name="rxValid" type="date" class="form-control"
                   [ngModel]="validUntil()" (ngModelChange)="validUntil.set($event)" />
          </div>
          <div class="col-6 col-md-3">
            <label class="form-label" for="rxRepeats">Repeats</label>
            <input id="rxRepeats" name="rxRepeats" type="number" min="0" max="24" step="1" class="form-control"
                   aria-describedby="rxRepeatsHint" [ngModel]="repeats()" (ngModelChange)="repeats.set($event)" />
            <span class="hint" id="rxRepeatsHint">Extra times after the first. 0 = once only.</span>
          </div>
          <div class="col-6 col-md-3">
            <label class="form-label" for="rxInterval">Days between repeats</label>
            <input id="rxInterval" name="rxInterval" type="number" min="1" step="1" class="form-control"
                   [disabled]="!(+(repeats() ?? 0) > 0)" [ngModel]="interval()" (ngModelChange)="interval.set($event)" />
          </div>
        </div>

        <h3 class="h6 mt-3">Medicines</h3>
        @for (line of lines(); track line.key; let i = $index) {
          <fieldset class="border rounded p-2 mb-2">
            <legend class="float-none w-auto fs-6 px-1 mb-0">Medicine {{ i + 1 }}</legend>
            <div class="row g-2">
              <div class="col-12 col-md-8">
                <label class="form-label" [for]="'rxItem' + line.key">Item <span class="text-danger" aria-hidden="true">*</span></label>
                <app-uid-picker [id]="'rxItem' + line.key" [name]="'rxItem' + line.key"
                                placeholder="Type a name, code or generic name" [search]="searchItems"
                                [options]="line.seed" [required]="true"
                                [ngModel]="line.productUid" (ngModelChange)="patchLine(line.key, { productUid: $event })" />
              </div>
              <div class="col-12 col-md-4">
                <label class="form-label" [for]="'rxQty' + line.key">Quantity for one time <span class="text-danger" aria-hidden="true">*</span></label>
                <input [id]="'rxQty' + line.key" required [name]="'rxQty' + line.key" type="number" min="0" step="any"
                       class="form-control" [attr.aria-describedby]="'rxQtyHint' + line.key"
                       [ngModel]="line.qty" (ngModelChange)="patchLine(line.key, { qty: $event })" />
                <span class="hint" [id]="'rxQtyHint' + line.key">
                  In {{ unitName(line.productUid) || 'the item’s smallest unit' }}.
                </span>
              </div>
              <div class="col-12">
                <label class="form-label" [for]="'rxDir' + line.key">How to take it</label>
                <input [id]="'rxDir' + line.key" [name]="'rxDir' + line.key" class="form-control" maxlength="255"
                       autocomplete="off" [ngModel]="line.directions"
                       (ngModelChange)="patchLine(line.key, { directions: $event })" />
              </div>
              <div class="col-12 d-flex flex-wrap justify-content-between align-items-center gap-2">
                <div class="form-check">
                  <input class="form-check-input" type="checkbox" [id]="'rxEqual' + line.key" [name]="'rxEqual' + line.key"
                         [ngModel]="line.allowEqual" (ngModelChange)="patchLine(line.key, { allowEqual: $event })" />
                  <label class="form-check-label" [for]="'rxEqual' + line.key">Another brand of the same medicine may be given</label>
                </div>
                @if (lines().length > 1) {
                  <button type="button" class="btn btn-sm btn-outline-danger" (click)="removeLine(line.key)"
                          [attr.aria-label]="'Remove medicine ' + (i + 1)">Remove</button>
                }
              </div>
            </div>
          </fieldset>
        }
        <button type="button" class="btn btn-sm btn-outline-secondary" (click)="addLine()">
          <i class="bi bi-plus-lg me-1" aria-hidden="true"></i>Add a medicine
        </button>

        @if (error(); as msg) { <p class="text-danger small mt-2 mb-0" role="alert">{{ msg }}</p> }
        <div class="app-modal__actions">
          <button type="button" class="btn btn-outline-secondary" (click)="cancelled.emit()" [disabled]="saving()">Close</button>
          <button type="submit" class="btn btn-primary" [disabled]="saving()">{{ saving() ? 'Saving…' : 'Save prescription' }}</button>
        </div>
      </form>
    </app-modal>
  `,
})
export class PrescriptionFormComponent implements OnInit {
  private readonly pharmacy = inject(PharmacyService);
  private readonly products = inject(ProductService);
  protected readonly session = inject(SessionStore);

  readonly companyId = input.required<string>();
  /** The one being changed; null for a new one. */
  readonly prescription = input<PrescriptionDto | null>(null);
  readonly saved = output<PrescriptionDto>();
  readonly cancelled = output<void>();

  readonly patientUid = signal('');
  readonly patientSeed = signal<readonly UidOption[]>([]);
  readonly newPatient = signal(false);
  readonly newName = signal('');
  readonly newPhone = signal('');
  readonly newBirth = signal('');
  readonly paperNumber = signal('');
  readonly prescriberName = signal('');
  readonly prescriberRegNo = signal('');
  readonly facilityName = signal('');
  readonly prescribedOn = signal(todayLocal());
  readonly validUntil = signal('');
  readonly repeats = signal<number | string | null>(0);
  readonly interval = signal<number | string | null>(null);
  readonly lines = signal<LineForm[]>([]);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  private lineKey = 0;
  private readonly units = new Map<string, string>();

  readonly searchPatients: UidSearchFn = (q: string): Observable<readonly UidOption[]> =>
    this.pharmacy.patients(this.companyId(), q).pipe(
      map(({ rows }) =>
        rows
          .filter((p) => p.status === 'ACTIVE')
          .map((p) => ({ uid: p.uid, label: p.fullName, hint: p.phone ?? undefined })),
      ),
    );

  readonly searchItems: UidSearchFn = (q: string): Observable<readonly UidOption[]> =>
    this.products
      .list(this.companyId(), q, 0, PRODUCT_PICKER_SEARCH_SIZE, false, undefined, true)
      .pipe(
        map(({ rows }) =>
          rows
            .filter((p) => p.status === 'ACTIVE')
            .map((p) => {
              this.units.set(p.uid, p.baseUnitName);
              const medicine = p.medicine ? medicineLabel(p.medicine) : '';
              return { uid: p.uid, label: p.name, hint: medicine || p.code };
            }),
        ),
      );

  ngOnInit(): void {
    const rx = this.prescription();
    if (!rx) {
      this.addLine();
      return;
    }
    this.patientUid.set(rx.patientUid);
    this.patientSeed.set([{ uid: rx.patientUid, label: rx.patientName }]);
    this.paperNumber.set(rx.paperNumber ?? '');
    this.prescriberName.set(rx.prescriberName);
    this.prescriberRegNo.set(rx.prescriberRegNo ?? '');
    this.facilityName.set(rx.facilityName ?? '');
    this.prescribedOn.set(rx.prescribedOn);
    this.validUntil.set(rx.validUntil ?? '');
    this.repeats.set(rx.repeatsAllowed);
    this.interval.set(rx.repeatIntervalDays);
    this.lines.set(
      rx.lines.map((l) => {
        if (l.baseUnitName) this.units.set(l.productUid, l.baseUnitName);
        return {
          key: ++this.lineKey,
          productUid: l.productUid,
          qty: l.qtyInBase,
          directions: l.directions ?? '',
          allowEqual: l.allowEqual,
          seed: [{ uid: l.productUid, label: l.productName }],
        };
      }),
    );
  }

  unitName(productUid: string): string {
    return this.units.get(productUid) ?? '';
  }

  addLine(): void {
    this.lines.update((list) => [
      ...list,
      { key: ++this.lineKey, productUid: '', qty: null, directions: '', allowEqual: true, seed: [] },
    ]);
  }

  removeLine(key: number): void {
    this.lines.update((list) => list.filter((l) => l.key !== key));
  }

  patchLine(key: number, change: Partial<LineForm>): void {
    this.lines.update((list) => list.map((l) => (l.key === key ? { ...l, ...change } : l)));
  }

  private problem(): string | null {
    if (this.newPatient() ? !this.newName().trim() : !this.patientUid()) return 'Choose the patient.';
    if (!this.prescriberName().trim()) return 'Enter the prescriber’s name.';
    if (!this.prescribedOn()) return 'Enter the date the prescription was written.';
    if (this.validUntil() && this.validUntil() < this.prescribedOn()) {
      return '“Valid until” cannot be before the date it was written.';
    }
    const repeats = Number(this.repeats() || 0);
    if (!Number.isInteger(repeats) || repeats < 0 || repeats > 24) return 'Repeats must be a whole number from 0 to 24.';
    const interval = this.interval();
    if (repeats > 0 && interval !== null && interval !== '' && !(Number.isInteger(Number(interval)) && Number(interval) > 0)) {
      return 'Days between repeats must be a whole number above 0.';
    }
    if (this.lines().some((l) => !l.productUid)) return 'Choose the item on every medicine line.';
    if (this.lines().some((l) => !(Number(l.qty) > 0))) return 'Enter a quantity above 0 on every medicine line.';
    return null;
  }

  save(): void {
    if (this.saving()) return;
    const problem = this.problem();
    this.error.set(problem);
    if (problem) return;
    this.saving.set(true);
    if (!this.newPatient()) {
      this.send(this.patientUid());
      return;
    }
    this.pharmacy
      .createPatient({
        companyId: this.companyId(),
        fullName: this.newName().trim(),
        phone: this.newPhone().trim() || null,
        birthDate: this.newBirth() || null,
        status: 'ACTIVE',
      })
      .subscribe({
        next: (p) => {
          // Kept chosen, so a refused prescription does not add the patient twice.
          this.patientUid.set(p.uid);
          this.patientSeed.set([{ uid: p.uid, label: p.fullName }]);
          this.newPatient.set(false);
          this.send(p.uid);
        },
        error: (err: unknown) => this.fail(err),
      });
  }

  private send(patientUid: string): void {
    const repeats = Number(this.repeats() || 0);
    const request: SavePrescriptionRequest = {
      companyId: this.companyId(),
      patientUid,
      paperNumber: this.paperNumber().trim() || null,
      prescriberName: this.prescriberName().trim(),
      prescriberRegNo: this.prescriberRegNo().trim() || null,
      facilityName: this.facilityName().trim() || null,
      prescribedOn: this.prescribedOn(),
      validUntil: this.validUntil() || null,
      repeatsAllowed: repeats,
      repeatIntervalDays: repeats > 0 && this.interval() ? Number(this.interval()) : null,
      lines: this.lines().map((l) => ({
        productUid: l.productUid,
        directions: l.directions.trim() || null,
        qtyInBase: Number(l.qty),
        allowEqual: l.allowEqual,
      })),
    };
    const existing = this.prescription();
    const call = existing
      ? this.pharmacy.updatePrescription(existing.uid, request)
      : this.pharmacy.createPrescription(request);
    call.subscribe({
      next: (rx) => {
        this.saving.set(false);
        this.saved.emit(rx);
      },
      error: (err: unknown) => this.fail(err),
    });
  }

  private fail(err: unknown): void {
    this.saving.set(false);
    this.error.set(serverMessage(err, 'Could not save. Please try again.'));
  }
}
