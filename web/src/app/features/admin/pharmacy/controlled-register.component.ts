import { Component, DOCUMENT, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { firstOfMonthLocal, formatDate, formatDateTime, todayLocal } from '../../../shared/date.util';
import { enumLabel } from '../../../shared/enum-label.pipe';
import {
  ManagerApproval,
  ManagerApprovalDialogComponent,
} from '../../../shared/manager-approval/manager-approval-dialog.component';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { serverMessage } from '../../../shared/server-message';
import { PageState, RestaurantStateComponent, failedState } from '../restaurant/restaurant-page';
import { StockLocationDto } from '../stock/locations/stock-location.model';
import { StockLocationService } from '../stock/locations/stock-location.service';
import {
  BatchBalanceDto,
  ControlledCheckDto,
  ControlledProductDto,
  ControlledRegisterDto,
  ControlledRegisterRowDto,
  medicineLabel,
} from './pharmacy.model';
import { PharmacyService } from './pharmacy.service';

const WITNESS = 'PHARMACY.CONTROLLED.WITNESS';
const OTHER = 'other';

interface BatchBlock {
  key: string;
  title: string;
  balance: number | null;
  rows: ControlledRegisterRowDto[];
}

function batchKey(x: { locationUid: string; lotNumber: string | null }): string {
  return `${x.locationUid}|${x.lotNumber ?? ''}`;
}

/**
 * The controlled-medicine register of the active branch (ADR-0087): each batch with its running
 * balance, sales whose stock has not posted yet, and shelf counts signed by two people.
 * Gated: PHARMACY.CONTROLLED.VIEW. The counter's colleague signs with their own password.
 */
@Component({
  selector: 'app-controlled-register',
  imports: [FormsModule, ManagerApprovalDialogComponent, ModalComponent, RestaurantStateComponent],
  template: `
    <section class="admin-page">
      <header class="erp-page-head no-print">
        <div class="erp-page-head__titles">
          <h1>Controlled medicine register</h1>
          <p class="subtitle">Every movement of each batch at this branch, with the balance after it.</p>
        </div>
      </header>

      <app-restaurant-state [state]="listState()" what="controlled medicines" />
      @if (listState() === 'idle') {
        @if (products().length === 0) {
          <div class="erp-empty">
            <i class="bi bi-journal-medical" aria-hidden="true"></i>
            No medicine is marked as controlled. A pharmacist sets this on the product.
          </div>
        } @else {
          <form class="erp-toolbar no-print" (ngSubmit)="load()" aria-label="Choose the register">
            <div>
              <label class="form-label small text-muted mb-1" for="regProduct">Medicine</label>
              <select id="regProduct" name="regProduct" class="form-select"
                      [ngModel]="productUid()" (ngModelChange)="choose($event)">
                @for (p of products(); track p.productUid) {
                  <option [value]="p.productUid">{{ p.name }} ({{ p.code }})</option>
                }
              </select>
            </div>
            <div>
              <label class="form-label small text-muted mb-1" for="regFrom">From</label>
              <input id="regFrom" name="regFrom" type="date" class="form-control"
                     [ngModel]="from()" (ngModelChange)="from.set($event)" />
            </div>
            <div>
              <label class="form-label small text-muted mb-1" for="regTo">To</label>
              <input id="regTo" name="regTo" type="date" class="form-control"
                     [ngModel]="to()" (ngModelChange)="to.set($event)" />
            </div>
            <button type="submit" class="btn btn-outline-secondary">Show</button>
            <button type="button" class="btn btn-outline-secondary" (click)="print(null)" [disabled]="!register()">
              <i class="bi bi-printer me-1" aria-hidden="true"></i>Print all
            </button>
            <button type="button" class="btn btn-primary" (click)="startCount()" [disabled]="!register()" aria-haspopup="dialog">
              <i class="bi bi-clipboard-check me-1" aria-hidden="true"></i>Count the shelf
            </button>
          </form>

          <app-restaurant-state [state]="state()" what="the register" />
          @if (state() === 'idle' && register(); as reg) {
            <div class="print-area">
              <h2 class="h5">{{ reg.product.name }}</h2>
              <p class="text-muted">
                {{ medicine(reg.product) }}. {{ date(from()) }} to {{ date(to()) }}.
                In stock now: {{ reg.product.onHandQty }} {{ reg.product.baseUnitName }}.
              </p>

              @if (reg.waiting.length > 0) {
                <div class="alert alert-warning" role="status">
                  <strong>Sold but not yet taken from stock.</strong> These are not in the balances below.
                  <ul class="mb-0">
                    @for (w of reg.waiting; track w.invoiceUid) {
                      <li>{{ w.invoiceNumber }}, {{ dateTime(w.finalisedAt) }}: {{ w.qtyInBase }} {{ reg.product.baseUnitName }}</li>
                    }
                  </ul>
                </div>
              }

              @for (b of blocks(); track b.key; let i = $index) {
                <section [class.no-print]="printKey() !== null && printKey() !== b.key"
                         [attr.aria-labelledby]="'batch' + i">
                  <div class="d-flex flex-wrap justify-content-between align-items-center gap-2 mt-3 mb-1">
                    <h3 class="h6 mb-0" [id]="'batch' + i">
                      {{ b.title }}@if (b.balance !== null) {: balance {{ b.balance }}}
                    </h3>
                    <button type="button" class="btn btn-sm btn-outline-secondary no-print" (click)="print(b.key)"
                            [attr.aria-label]="'Print ' + b.title">Print</button>
                  </div>
                  @if (b.rows.length === 0) {
                    <p class="text-muted small">No movements in this period.</p>
                  } @else {
                    <div class="erp-table-wrap">
                      <table class="erp-table">
                        <caption class="visually-hidden">Movements of {{ b.title }}</caption>
                        <thead>
                          <tr>
                            <th scope="col">Date</th>
                            <th scope="col">Movement</th>
                            <th scope="col" class="num">In</th>
                            <th scope="col" class="num">Out</th>
                            <th scope="col" class="num">Balance</th>
                            <th scope="col">Patient or customer</th>
                            <th scope="col">Prescriber</th>
                            <th scope="col">Signed by</th>
                          </tr>
                        </thead>
                        <tbody>
                          @for (r of b.rows; track $index) {
                            <tr>
                              <td>{{ dateTime(r.postedAt) }}</td>
                              <td>
                                {{ label(r.movementType) }}
                                @if (r.documentNumber) { <div class="small text-muted">{{ r.documentNumber }}</div> }
                              </td>
                              <td class="num">{{ r.quantity > 0 ? r.quantity : '' }}</td>
                              <td class="num">{{ r.quantity < 0 ? -r.quantity : '' }}</td>
                              <td class="num fw-semibold">{{ r.balance }}</td>
                              <td>{{ r.patientName || r.customerName }}</td>
                              <td>
                                {{ r.prescriberName }}
                                @if (r.prescriberRegNo) { <div class="small text-muted">{{ r.prescriberRegNo }}</div> }
                                @if (r.prescriptionNumber) { <div class="small text-muted">{{ r.prescriptionNumber }}</div> }
                              </td>
                              <td>
                                {{ r.dispensedByName }}
                                @if (r.witnessedByName) { <div class="small text-muted">With {{ r.witnessedByName }}</div> }
                              </td>
                            </tr>
                          }
                        </tbody>
                      </table>
                    </div>
                  }
                </section>
              } @empty {
                <p class="text-muted">No stock and no movements in this period.</p>
              }

              <section [class.no-print]="printKey() !== null">
                <h3 class="h6 mt-4">Shelf counts</h3>
                @if (checks().length === 0) {
                  <p class="text-muted small">No count recorded yet.</p>
                } @else {
                  <div class="erp-table-wrap">
                    <table class="erp-table">
                      <caption class="visually-hidden">Shelf counts</caption>
                      <thead>
                        <tr>
                          <th scope="col">Date</th>
                          <th scope="col">Place and batch</th>
                          <th scope="col" class="num">Register says</th>
                          <th scope="col" class="num">Counted</th>
                          <th scope="col" class="num">Difference</th>
                          <th scope="col">Signed by</th>
                          <th scope="col">Note</th>
                        </tr>
                      </thead>
                      <tbody>
                        @for (c of checks(); track c.uid) {
                          <tr>
                            <td>{{ dateTime(c.createdAt) }}</td>
                            <td>{{ c.locationName }}, {{ c.lotNumber ? 'batch ' + c.lotNumber : 'no batch' }}</td>
                            <td class="num">{{ c.bookQty }}</td>
                            <td class="num">{{ c.countedQty }}</td>
                            <td class="num" [class.text-danger]="c.difference !== 0">{{ c.difference }}</td>
                            <td>{{ c.countedByName }}@if (c.witnessedByName) { and {{ c.witnessedByName }}}</td>
                            <td>{{ c.note }}</td>
                          </tr>
                        }
                      </tbody>
                    </table>
                  </div>
                }
              </section>
            </div>
          }
        }
      }

      @if (counting() && !signing()) {
        <app-modal title="Count the shelf" size="md" [busy]="saving()" (closed)="counting.set(false)">
          <form (ngSubmit)="askWitness()" aria-label="Shelf count">
            <p>Count what is on the shelf. A second person then signs with their own username and password.</p>
            <label class="form-label" for="countBatch">Place and batch</label>
            <select id="countBatch" name="countBatch" class="form-select mb-2"
                    [ngModel]="batch()" (ngModelChange)="batch.set($event)">
              <option value="">Choose a batch</option>
              @for (b of register()?.balances ?? []; track $index) {
                <option [value]="key(b)">{{ balanceLabel(b) }}</option>
              }
              <option [value]="other">A different place or batch</option>
            </select>
            @if (batch() === other) {
              <div class="row g-2 mb-2">
                <div class="col-12 col-sm-6">
                  <label class="form-label" for="countLocation">Place</label>
                  <select id="countLocation" name="countLocation" class="form-select"
                          [ngModel]="locationUid()" (ngModelChange)="locationUid.set($event)">
                    <option value="">Choose a place</option>
                    @for (l of locations(); track l.uid) { <option [value]="l.uid">{{ l.name }}</option> }
                  </select>
                </div>
                <div class="col-12 col-sm-6">
                  <label class="form-label" for="countLot">Batch number (empty if none)</label>
                  <input id="countLot" name="countLot" class="form-control" maxlength="60" autocomplete="off"
                         [ngModel]="lot()" (ngModelChange)="lot.set($event)" />
                </div>
              </div>
            }
            <label class="form-label" for="countQty">Quantity counted ({{ register()?.product?.baseUnitName }})</label>
            <input id="countQty" name="countQty" type="number" min="0" step="any" class="form-control mb-2"
                   [ngModel]="counted()" (ngModelChange)="counted.set($event)" />
            <label class="form-label" for="countNote">Note</label>
            <input id="countNote" name="countNote" class="form-control" maxlength="500" autocomplete="off"
                   [ngModel]="note()" (ngModelChange)="note.set($event)" />
            <p class="small text-muted mt-2 mb-0">
              A count changes no stock. Correct a difference with a stock count or a write-off.
            </p>
            @if (error(); as msg) { <p class="text-danger small mt-2 mb-0" role="alert">{{ msg }}</p> }
            <div class="app-modal__actions">
              <button type="button" class="btn btn-outline-secondary" (click)="counting.set(false)" [disabled]="saving()">Close</button>
              <button type="submit" class="btn btn-primary" [disabled]="saving()">Ask the second person to sign</button>
            </div>
          </form>
        </app-modal>
      }
      @if (signing()) {
        <app-manager-approval-dialog [permissionCode]="witnessPermission" title="Second person signs"
                                     reason="Count checked together."
                                     usernameLabel="Second person's username"
                                     passwordLabel="Second person's password"
                                     signInNote="They enter their own sign-in details here. You stay signed in."
                                     confirmLabel="Sign"
                                     missingMessage="Enter the second person's username and password."
                                     (approved)="onWitness($event)" (cancelled)="signing.set(false)" />
      }
    </section>
  `,
})
export class ControlledRegisterComponent {
  private readonly pharmacy = inject(PharmacyService);
  private readonly stockLocations = inject(StockLocationService);
  private readonly session = inject(SessionStore);
  private readonly alerts = inject(AlertService);
  private readonly doc = inject(DOCUMENT);

  readonly listState = signal<PageState>('loading');
  readonly products = signal<ControlledProductDto[]>([]);
  readonly productUid = signal('');
  readonly from = signal(firstOfMonthLocal());
  readonly to = signal(todayLocal());
  readonly state = signal<PageState>('loading');
  readonly register = signal<ControlledRegisterDto | null>(null);
  readonly checks = signal<ControlledCheckDto[]>([]);
  /** While printing one batch, its key; null prints everything. */
  readonly printKey = signal<string | null>(null);

  readonly counting = signal(false);
  readonly signing = signal(false);
  readonly batch = signal('');
  readonly locationUid = signal('');
  readonly lot = signal('');
  readonly counted = signal<number | string | null>(null);
  readonly note = signal('');
  readonly locations = signal<StockLocationDto[]>([]);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  /** One block per place and batch: those with a balance, and those that moved in the period. */
  readonly blocks = computed<BatchBlock[]>(() => {
    const reg = this.register();
    if (!reg) return [];
    const blocks = new Map<string, BatchBlock>();
    const block = (x: { locationUid: string; locationName: string; lotNumber: string | null; expiryDate: string | null }) => {
      const key = batchKey(x);
      let found = blocks.get(key);
      if (!found) {
        found = { key, title: this.batchTitle(x), balance: null, rows: [] };
        blocks.set(key, found);
      }
      return found;
    };
    for (const b of reg.balances) block(b).balance = b.quantity;
    // Rows come in posting order; keep it.
    for (const r of reg.rows) block(r).rows.push(r);
    return [...blocks.values()];
  });

  protected readonly witnessPermission = WITNESS;
  protected readonly other = OTHER;
  protected readonly key = batchKey;
  protected readonly date = formatDate;
  protected readonly dateTime = formatDateTime;
  protected readonly label = enumLabel;
  protected readonly medicine = medicineLabel;

  constructor() {
    this.pharmacy.controlledProducts().subscribe({
      next: (list) => {
        this.products.set(list);
        this.listState.set('idle');
        if (list.length > 0) this.choose(list[0].productUid);
      },
      error: (err: unknown) => this.listState.set(failedState(err)),
    });
  }

  choose(productUid: string): void {
    this.productUid.set(productUid);
    this.load();
  }

  load(): void {
    const uid = this.productUid();
    if (!uid || !this.from() || !this.to()) return;
    this.state.set('loading');
    this.pharmacy.controlledRegister(uid, this.from(), this.to()).subscribe({
      next: (reg) => {
        this.register.set(reg);
        this.state.set('idle');
      },
      error: (err: unknown) => {
        this.register.set(null);
        this.state.set(failedState(err));
      },
    });
    this.loadChecks(uid);
  }

  private loadChecks(uid: string): void {
    this.checks.set([]);
    this.pharmacy.controlledChecks(uid).subscribe({
      next: (list) => this.checks.set(list),
      error: (err: unknown) => this.alerts.error('Counts not loaded', serverMessage(err, 'Please try again.')),
    });
  }

  private batchTitle(x: { locationName: string; lotNumber: string | null; expiryDate: string | null }): string {
    const lot = x.lotNumber ? `batch ${x.lotNumber}` : 'no batch';
    const expiry = x.expiryDate ? `, expires ${formatDate(x.expiryDate)}` : '';
    return `${x.locationName}, ${lot}${expiry}`;
  }

  balanceLabel(b: BatchBalanceDto): string {
    return this.batchTitle(b);
  }

  print(key: string | null): void {
    this.printKey.set(key);
    const body = this.doc.body;
    body.classList.add('print-region');
    // After the screen has redrawn with the other batches marked.
    setTimeout(() => {
      this.doc.defaultView?.print();
      body.classList.remove('print-region');
      this.printKey.set(null);
    });
  }

  startCount(): void {
    this.batch.set('');
    this.locationUid.set('');
    this.lot.set('');
    this.counted.set(null);
    this.note.set('');
    this.error.set(null);
    this.counting.set(true);
    const branchUid = this.session.activeBranchUid();
    if (branchUid) {
      this.stockLocations.activeForBranch(branchUid).subscribe({
        next: (list) => this.locations.set(list),
        error: () => this.locations.set([]),
      });
    }
  }

  /** The place and batch being counted, or null when not chosen yet. */
  private target(): { locationUid: string; lotNumber: string | null } | null {
    if (this.batch() === OTHER) {
      return this.locationUid() ? { locationUid: this.locationUid(), lotNumber: this.lot().trim() || null } : null;
    }
    const found = this.register()?.balances.find((b) => batchKey(b) === this.batch());
    return found ? { locationUid: found.locationUid, lotNumber: found.lotNumber } : null;
  }

  askWitness(): void {
    const counted = this.counted();
    const problem = !this.target()
      ? 'Choose the place and batch.'
      : counted === null || counted === '' || !(Number(counted) >= 0)
        ? 'Enter the quantity counted (0 or more).'
        : null;
    this.error.set(problem);
    if (!problem) this.signing.set(true);
  }

  onWitness(approval: ManagerApproval): void {
    this.signing.set(false);
    const target = this.target();
    if (!target) return;
    const productUid = this.productUid();
    this.saving.set(true);
    this.pharmacy
      .createControlledCheck({
        productUid,
        ...target,
        countedQty: Number(this.counted()),
        note: this.note().trim() || null,
        witnessUid: approval.authoriserUid,
      })
      .subscribe({
        next: (check) => {
          this.saving.set(false);
          this.counting.set(false);
          this.alerts.success(
            'Count recorded',
            check.difference === 0 ? 'It agrees with the register.' : `Difference: ${check.difference}`,
          );
          this.loadChecks(productUid);
        },
        error: (err: unknown) => {
          this.saving.set(false);
          this.error.set(serverMessage(err, 'Could not save the count. Please try again.'));
        },
      });
  }
}
