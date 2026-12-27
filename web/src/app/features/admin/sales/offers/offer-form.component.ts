import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable, map } from 'rxjs';
import { SessionStore } from '../../../../core/auth/session.store';
import { todayLocal, addDays } from '../../../../shared/date.util';
import { ModalComponent } from '../../../../shared/modal/modal.component';
import { formatMoney } from '../../../../shared/money.util';
import { serverMessage } from '../../../../shared/server-message';
import { UidOption, UidPickerComponent, UidSearchFn } from '../../../../shared/uid-picker/uid-picker.component';
import { BranchService } from '../../branch/branch.service';
import { Branch } from '../../models/branch.model';
import { UnitOfMeasureDto } from '../../models/product.model';
import { CustomerService } from '../../parties/customer.service';
import { PRODUCT_PICKER_SEARCH_SIZE, ProductService } from '../../products/product.service';
import { OfferProduct, OfferSegment, OfferTarget, PromotionDto, SaveOfferRequest } from './offer.model';
import {
  DAY_NAMES,
  EVERY_DAY,
  OFFER_KINDS,
  OfferKind,
  SEGMENT_LABELS,
  effectOf,
  kindOf,
  listText,
  offerSentence,
} from './offer-text';
import { OfferService } from './offer.service';
import { RequiredFieldsDirective } from '../../../../shared/required-fields/required-fields.directive';

const BELOW_COST = 'SALES.BELOW_COST.OVERRIDE';

type Who = 'ALL' | 'SEGMENT' | 'CUSTOMER';

/**
 * Create or change an offer (ADR-0086), as a pop-up: the type first, then only the fields that type
 * needs, with a plain sentence reading the offer back. After saving, the items it takes below cost
 * are listed; someone with SALES.BELOW_COST.OVERRIDE may allow them there.
 */
@Component({
  selector: 'app-offer-form',
  imports: [RequiredFieldsDirective, FormsModule, ModalComponent, UidPickerComponent],
  template: `
    <app-modal [title]="existing() ? 'Change offer' : 'New offer'" size="lg" [busy]="saving()" (closed)="close()">
      @if (belowCost(); as saved) {
        <p role="status">The offer is saved. It sells these items below what they cost you:</p>
        <ul>
          @for (i of saved.belowCostItems; track i.productUid) {
            <li>{{ i.productName }}: {{ money(i.offerUnitPrice) }} per {{ i.unitName || 'unit' }}</li>
          }
        </ul>
        @if (canAllowBelowCost) {
          <p>
            If you mean to do this, allow it. The till then sells these items at the offer price, unless the
            cashier adds a discount.
          </p>
        } @else {
          <p>
            You cannot allow this. Ask a manager who may sell below cost to open this offer and allow it. Until
            then your below-cost setting applies at the till.
          </p>
        }
        @if (error(); as msg) { <p class="text-danger small" role="alert">{{ msg }}</p> }
        <div class="app-modal__actions">
          <button type="button" class="btn btn-outline-secondary" (click)="close()" [disabled]="saving()">
            {{ canAllowBelowCost ? 'Leave as it is' : 'Close' }}
          </button>
          @if (canAllowBelowCost) {
            <button type="button" class="btn btn-danger" (click)="allowBelowCost()" [disabled]="saving()">
              Allow below cost
            </button>
          }
        </div>
      } @else {
        <form appRequiredFields (ngSubmit)="save()" aria-label="Offer">
          <fieldset class="mb-3">
            <legend class="fs-6 fw-semibold">What kind of offer?</legend>
            <div class="row g-1">
              @for (k of kinds; track k.kind) {
                <div class="col-12 col-md-6">
                  <div class="form-check">
                    <input class="form-check-input" type="radio" name="offerKind" [id]="'kind' + k.kind" [value]="k.kind"
                           [ngModel]="kind()" (ngModelChange)="chooseKind($event)" />
                    <label class="form-check-label" [for]="'kind' + k.kind">
                      {{ k.label }} <span class="d-block small text-muted">{{ k.hint }}</span>
                    </label>
                  </div>
                </div>
              }
            </div>
          </fieldset>

          @if (kind(); as k) {
            <div class="row g-2">
              <div class="col-12 col-md-8">
                <label class="form-label" for="offerName">Name of the offer <span class="text-danger" aria-hidden="true">*</span></label>
                <input id="offerName" required name="offerName" class="form-control" maxlength="120" autocomplete="off"
                       aria-describedby="offerNameHint" [ngModel]="name()" (ngModelChange)="name.set($event)" />
                <span class="hint" id="offerNameHint">Printed on the receipt.</span>
              </div>
              <div class="col-12 col-md-4">
                <label class="form-label" for="offerCode">Code <span class="text-danger" aria-hidden="true">*</span></label>
                <input id="offerCode" required name="offerCode" class="form-control" maxlength="30" autocomplete="off"
                       [disabled]="!!existing()" [ngModel]="code()" (ngModelChange)="code.set($event)" />
              </div>

              <!-- Only what this kind needs -->
              @if (k === 'BUY_GET') {
                <div class="col-6 col-md-3">
                  <label class="form-label" for="buyQty">Buy this many</label>
                  <input id="buyQty" name="buyQty" type="number" min="0" step="any" class="form-control"
                         [ngModel]="buyQty()" (ngModelChange)="buyQty.set($event)" />
                </div>
                <div class="col-6 col-md-3">
                  <label class="form-label" for="getQty">Get this many</label>
                  <input id="getQty" name="getQty" type="number" min="0" step="any" class="form-control"
                         [ngModel]="getQty()" (ngModelChange)="getQty.set($event)" />
                </div>
                <div class="col-12 col-md-6">
                  <label class="form-label" for="offerValue">Percent off the ones they get</label>
                  <input id="offerValue" name="offerValue" type="number" min="0" max="100" step="any" class="form-control"
                         aria-describedby="offerValueHint" [ngModel]="value()" (ngModelChange)="value.set($event)" />
                  <span class="hint" id="offerValueHint">100 = free. The cheapest ones are the ones given.</span>
                </div>
              } @else {
                @if (k === 'N_FOR') {
                  <div class="col-6 col-md-3">
                    <label class="form-label" for="buyQty">How many</label>
                    <input id="buyQty" name="buyQty" type="number" min="2" step="any" class="form-control"
                           [ngModel]="buyQty()" (ngModelChange)="buyQty.set($event)" />
                  </div>
                }
                @if (k === 'SPEND') {
                  <div class="col-6 col-md-3">
                    <label class="form-label" for="minSpend">Spend at least</label>
                    <input id="minSpend" name="minSpend" type="number" min="0" step="any" class="form-control"
                           [ngModel]="minSpend()" (ngModelChange)="minSpend.set($event)" />
                  </div>
                }
                <div class="col-6 col-md-3">
                  <label class="form-label" for="offerValue">{{ valueLabel() }}</label>
                  <input id="offerValue" name="offerValue" type="number" min="0" step="any" class="form-control"
                         [attr.aria-describedby]="k === 'PRICE' ? 'vatBasisHint' : null"
                         [ngModel]="value()" (ngModelChange)="value.set($event)" />
                </div>
                @if (k === 'PRICE') {
                  <p class="col-12 hint mb-0" id="vatBasisHint">{{ vatBasis() }}</p>
                }
              }

              <div class="col-12 col-md-6">
                <label class="form-label" for="offerTarget">Which items</label>
                <select id="offerTarget" name="offerTarget" class="form-select"
                        [ngModel]="target()" (ngModelChange)="chooseTarget($event)">
                  <option value="PRODUCT">One item</option>
                  <option value="PRODUCTS">A list of items</option>
                  <option value="CATEGORY">A category</option>
                  <option value="ALL">Every item</option>
                </select>
              </div>
              @if (target() === 'PRODUCT') {
                <div class="col-12 col-md-6">
                  <label class="form-label" for="offerItem">Item <span class="text-danger" aria-hidden="true">*</span></label>
                  <app-uid-picker id="offerItem" name="offerItem" placeholder="Type a name or code"
                                  [search]="searchItems" [options]="itemSeed()" [required]="true"
                                  [ngModel]="itemUid()" (ngModelChange)="chooseItem($event)" />
                </div>
                @if (units().length > 1) {
                  <div class="col-12 col-md-6">
                    <label class="form-label" for="offerUnit">Unit</label>
                    <select id="offerUnit" name="offerUnit" class="form-select"
                            [ngModel]="unitUid()" (ngModelChange)="unitUid.set($event)">
                      <option value="">{{ k === 'PERCENT' || k === 'SPEND' ? 'Any unit' : 'The smallest unit' }}</option>
                      @for (u of units(); track u.uid) { <option [value]="u.uid">{{ u.name }}</option> }
                    </select>
                  </div>
                }
              }
              @if (target() === 'PRODUCTS') {
                <div class="col-12 col-md-6">
                  <label class="form-label" for="offerAddItem">Add an item <span class="text-danger" aria-hidden="true">*</span></label>
                  <app-uid-picker id="offerAddItem" name="offerAddItem" placeholder="Type a name or code"
                                  [search]="searchItems" [ngModel]="adding()" (ngModelChange)="addItem($event)" />
                </div>
                <div class="col-12">
                  @if (items().length === 0) {
                    <p class="small text-muted mb-0">No items chosen yet.</p>
                  } @else {
                    <ul class="list-inline mb-0" aria-label="Chosen items">
                      @for (i of items(); track i.uid) {
                        <li class="list-inline-item badge text-bg-light border mb-1">
                          {{ i.name }}
                          <button type="button" class="btn btn-link btn-sm p-0 ms-1" (click)="removeItem(i.uid)"
                                  [attr.aria-label]="'Remove ' + i.name"><i class="bi bi-x-lg" aria-hidden="true"></i></button>
                        </li>
                      }
                    </ul>
                  }
                </div>
              }
              @if (target() === 'CATEGORY') {
                <div class="col-12 col-md-6">
                  <label class="form-label" for="offerCategory">Category <span class="text-danger" aria-hidden="true">*</span></label>
                  <select id="offerCategory" name="offerCategory" class="form-select"
                          [ngModel]="category()" (ngModelChange)="category.set($event)">
                    <option value="">Choose a category</option>
                    @for (c of categories(); track c) { <option [value]="c">{{ c }}</option> }
                  </select>
                </div>
              }

              <div class="col-6 col-md-3">
                <label class="form-label" for="offerFrom">First day <span class="text-danger" aria-hidden="true">*</span></label>
                <input id="offerFrom" required name="offerFrom" type="date" class="form-control"
                       [ngModel]="from()" (ngModelChange)="from.set($event)" />
              </div>
              <div class="col-6 col-md-3">
                <label class="form-label" for="offerTo">Last day <span class="text-danger" aria-hidden="true">*</span></label>
                <input id="offerTo" required name="offerTo" type="date" class="form-control"
                       [ngModel]="to()" (ngModelChange)="to.set($event)" />
              </div>
              <div class="col-6 col-md-3">
                <label class="form-label" for="offerStart">From time</label>
                <input id="offerStart" name="offerStart" type="time" class="form-control" aria-describedby="offerHoursHint"
                       [ngModel]="startTime()" (ngModelChange)="startTime.set($event)" />
              </div>
              <div class="col-6 col-md-3">
                <label class="form-label" for="offerEnd">Until time</label>
                <input id="offerEnd" name="offerEnd" type="time" class="form-control" aria-describedby="offerHoursHint"
                       [ngModel]="endTime()" (ngModelChange)="endTime.set($event)" />
              </div>
              <p class="col-12 hint mb-0" id="offerHoursHint">Leave both times empty for all day.</p>
              <fieldset class="col-12">
                <legend class="form-label fs-6 mb-1">Days of the week</legend>
                @for (d of dayNames; track d; let i = $index) {
                  <div class="form-check form-check-inline">
                    <input type="checkbox" class="form-check-input" [id]="'day' + i" [name]="'day' + i"
                           [ngModel]="hasDay(i)" (ngModelChange)="setDay(i, $event)" />
                    <label class="form-check-label" [for]="'day' + i">{{ d }}</label>
                  </div>
                }
              </fieldset>

              <div class="col-12 col-md-6">
                <label class="form-label" for="offerBranch">Branch</label>
                <select id="offerBranch" name="offerBranch" class="form-select"
                        [ngModel]="branchUid()" (ngModelChange)="branchUid.set($event)">
                  <option value="">All branches</option>
                  @for (b of branches(); track b.uid) { <option [value]="b.uid">{{ b.name }}</option> }
                </select>
              </div>
              <div class="col-12 col-md-6">
                <label class="form-label" for="offerWho">Who gets it</label>
                <select id="offerWho" name="offerWho" class="form-select" [ngModel]="who()" (ngModelChange)="who.set($event)">
                  <option value="ALL">Every customer</option>
                  <option value="SEGMENT">One kind of customer</option>
                  <option value="CUSTOMER">One customer</option>
                </select>
              </div>
              @if (who() === 'SEGMENT') {
                <div class="col-12 col-md-6">
                  <label class="form-label" for="offerSegment">Kind of customer</label>
                  <select id="offerSegment" name="offerSegment" class="form-select"
                          [ngModel]="segment()" (ngModelChange)="segment.set($event)">
                    <option value="RETAIL">Retail</option>
                    <option value="WHOLESALE">Wholesale</option>
                    <option value="GOVERNMENT">Government</option>
                    <option value="OTHER">Other</option>
                  </select>
                </div>
              }
              @if (who() === 'CUSTOMER') {
                <div class="col-12 col-md-6">
                  <label class="form-label" for="offerCustomer">Customer</label>
                  <app-uid-picker id="offerCustomer" name="offerCustomer" placeholder="Type a name or code"
                                  [search]="searchCustomers" [options]="customerSeed()"
                                  [ngModel]="customerUid()" (ngModelChange)="customerUid.set($event)" />
                </div>
              }
              <div class="col-6 col-md-3">
                <label class="form-label" for="offerLimit">Stop after this many uses</label>
                <input id="offerLimit" name="offerLimit" type="number" min="1" step="1" class="form-control"
                       aria-describedby="offerLimitHint" [ngModel]="usageLimit()" (ngModelChange)="usageLimit.set($event)" />
                <span class="hint" id="offerLimitHint">Empty = no limit.</span>
              </div>
              <div class="col-6 col-md-3">
                <label class="form-label" for="offerPriority">Priority</label>
                <input id="offerPriority" name="offerPriority" type="number" min="0" step="1" class="form-control"
                       aria-describedby="offerPriorityHint" [ngModel]="priority()" (ngModelChange)="priority.set($event)" />
                <span class="hint" id="offerPriorityHint">Used only when two offers save the same.</span>
              </div>
            </div>

            <div class="alert alert-info mt-3 mb-0" role="status" aria-live="polite">
              <strong>This offer says:</strong> <span class="offer-sentence">{{ sentence() }}</span>
              <span class="d-block small">One offer per item: the customer gets whichever price is cheapest.</span>
            </div>
            @if (existing()?.belowCostAllowed && !canAllowBelowCost) {
              <p class="alert alert-warning mt-2 mb-0">
                This offer was allowed to sell below cost. Saving it removes that permission.
              </p>
            }
          }

          @if (error(); as msg) { <p class="text-danger small mt-2 mb-0" role="alert">{{ msg }}</p> }
          <div class="app-modal__actions">
            <button type="button" class="btn btn-outline-secondary" (click)="close()" [disabled]="saving()">Close</button>
            <button type="submit" class="btn btn-primary" [disabled]="saving() || !kind()">
              {{ saving() ? 'Saving…' : 'Save offer' }}
            </button>
          </div>
        </form>
      }
    </app-modal>
  `,
})
export class OfferFormComponent implements OnInit {
  private readonly offers = inject(OfferService);
  private readonly products = inject(ProductService);
  private readonly customers = inject(CustomerService);
  private readonly branchService = inject(BranchService);

  readonly companyId = input.required<string>();
  readonly companyUid = input.required<string>();
  /** The offer being changed (read with GET by uid); null for a new one. */
  readonly existing = input<PromotionDto | null>(null);
  /** Something was saved: reload the list. */
  readonly saved = output<void>();
  readonly closed = output<void>();

  readonly canAllowBelowCost = inject(SessionStore).hasPermission(BELOW_COST);

  readonly kind = signal<OfferKind | null>(null);
  readonly name = signal('');
  readonly code = signal('');
  readonly value = signal<number | string | null>(null);
  readonly buyQty = signal<number | string | null>(null);
  readonly getQty = signal<number | string | null>(null);
  readonly minSpend = signal<number | string | null>(null);
  readonly target = signal<OfferTarget>('PRODUCT');
  readonly itemUid = signal('');
  readonly itemSeed = signal<readonly UidOption[]>([]);
  readonly items = signal<OfferProduct[]>([]);
  readonly adding = signal('');
  readonly category = signal('');
  readonly categories = signal<string[]>([]);
  readonly units = signal<UnitOfMeasureDto[]>([]);
  readonly unitUid = signal('');
  readonly from = signal(todayLocal());
  readonly to = signal(addDays(todayLocal(), 30));
  readonly startTime = signal('');
  readonly endTime = signal('');
  readonly runDays = signal(EVERY_DAY);
  readonly branchUid = signal('');
  readonly branches = signal<Branch[]>([]);
  readonly who = signal<Who>('ALL');
  readonly segment = signal<OfferSegment>('RETAIL');
  readonly customerUid = signal('');
  readonly customerSeed = signal<readonly UidOption[]>([]);
  readonly usageLimit = signal<number | string | null>(null);
  readonly priority = signal<number | string | null>(0);
  readonly vatBasis = signal('The price is read the same way as your price list reads its prices.');

  readonly saving = signal(false);
  readonly error = signal<string | null>(null);
  /** Set after a save that found items below cost. */
  readonly belowCost = signal<PromotionDto | null>(null);
  private lastRequest: SaveOfferRequest | null = null;

  protected readonly kinds = OFFER_KINDS;
  protected readonly dayNames = DAY_NAMES;
  protected readonly money = formatMoney;

  private readonly names = new Map<string, string>();

  readonly valueLabel = computed(() => {
    switch (this.kind()) {
      case 'AMOUNT':
        return 'Money off each';
      case 'PRICE':
        return 'Offer price each';
      case 'N_FOR':
        return 'Price for all of them';
      default:
        return 'Percent off';
    }
  });

  readonly sentence = computed(() => {
    const kind = this.kind();
    if (!kind) return '';
    return offerSentence({
      kind,
      value: toNumber(this.value()),
      buyQty: toNumber(this.buyQty()),
      getQty: toNumber(this.getQty()),
      minSpend: toNumber(this.minSpend()),
      what: this.what(),
      unitName: this.target() === 'PRODUCT' ? (this.units().find((u) => u.uid === this.unitUid())?.name ?? null) : null,
      runDays: this.runDays(),
      startTime: this.startTime() || null,
      endTime: this.endTime() || null,
      from: this.from(),
      to: this.to(),
      branch: this.branches().find((b) => b.uid === this.branchUid())?.name ?? null,
      who:
        this.who() === 'SEGMENT'
          ? SEGMENT_LABELS[this.segment()]
          : this.who() === 'CUSTOMER'
            ? 'one customer'
            : null,
    });
  });

  readonly searchItems: UidSearchFn = (q: string): Observable<readonly UidOption[]> =>
    this.products.list(this.companyId(), q, 0, PRODUCT_PICKER_SEARCH_SIZE).pipe(
      map(({ rows }) =>
        rows
          .filter((p) => p.status === 'ACTIVE' && p.sellable)
          .map((p) => {
            this.names.set(p.uid, p.name);
            return { uid: p.uid, label: p.name, hint: p.code };
          }),
      ),
    );

  readonly searchCustomers: UidSearchFn = (q: string): Observable<readonly UidOption[]> =>
    this.customers
      .list(this.companyId(), q, 0, 25)
      .pipe(map(({ rows }) => rows.map((c) => ({ uid: c.uid, label: c.displayName, hint: c.code }))));

  ngOnInit(): void {
    // Each of these only fills a choice; a failure leaves that list empty.
    this.branchService.list(this.companyUid()).subscribe({
      next: (list) => this.branches.set(list.filter((b) => b.status === 'ACTIVE')),
      error: () => this.branches.set([]),
    });
    this.products.listCategories(this.companyId()).subscribe({
      next: (list) => this.categories.set(list),
      error: () => this.categories.set([]),
    });
    this.products.listPriceLists(this.companyId()).subscribe({
      next: (lists) => {
        const list = lists.find((l) => l.isDefault);
        if (!list) return;
        this.vatBasis.set(
          list.priceIncludesVat
            ? `Type the price with VAT included, as in your price list “${list.name}”.`
            : `Type the price without VAT, as in your price list “${list.name}”. VAT is added on top.`,
        );
      },
      error: () => undefined,
    });
    const offer = this.existing();
    if (offer) this.fill(offer);
  }

  private fill(o: PromotionDto): void {
    this.kind.set(kindOf(o.effect, o.minThreshold));
    this.name.set(o.name);
    this.code.set(o.code);
    this.value.set(o.effectValue);
    this.buyQty.set(o.buyQty);
    this.getQty.set(o.getQty);
    this.minSpend.set(o.minThreshold);
    this.target.set(o.target);
    const products = o.targetProducts ?? [];
    for (const p of products) this.names.set(p.uid, p.name);
    if (o.target === 'PRODUCT' && products[0]) {
      this.itemUid.set(products[0].uid);
      this.itemSeed.set([{ uid: products[0].uid, label: products[0].name }]);
      this.loadUnits(products[0].uid);
    }
    if (o.target === 'PRODUCTS') this.items.set(products);
    this.category.set(o.targetCategory ?? '');
    if (o.targetCategory) this.categories.update((c) => (c.includes(o.targetCategory!) ? c : [...c, o.targetCategory!]));
    this.unitUid.set(o.unitUid ?? '');
    this.from.set(o.effectiveFrom);
    this.to.set(o.effectiveTo);
    this.startTime.set(o.startTime?.slice(0, 5) ?? '');
    this.endTime.set(o.endTime?.slice(0, 5) ?? '');
    this.runDays.set(o.runDays ?? EVERY_DAY);
    this.branchUid.set(o.targetBranchUid ?? '');
    if (o.targetCustomerUid) {
      const uid = o.targetCustomerUid;
      this.who.set('CUSTOMER');
      this.customerUid.set(uid);
      this.customerSeed.set([{ uid, label: 'The chosen customer' }]);
      this.customers.getByUid(uid).subscribe({
        next: (c) => this.customerSeed.set([{ uid, label: c.displayName, hint: c.code }]),
        error: () => undefined,
      });
    } else if (o.targetSegment) {
      this.who.set('SEGMENT');
      this.segment.set(o.targetSegment);
    }
    this.usageLimit.set(o.usageLimit);
    this.priority.set(o.priority);
  }

  private what(): string {
    switch (this.target()) {
      case 'ALL':
        return 'every item';
      case 'CATEGORY':
        return this.category() ? `everything in ${this.category()}` : 'a category';
      case 'PRODUCTS':
        return this.items().length ? listText(this.items().map((i) => i.name)) : 'the items you choose';
      case 'PRODUCT':
        return this.names.get(this.itemUid()) ?? 'the item you choose';
    }
  }

  chooseKind(kind: OfferKind): void {
    // The value means something different for each kind, so it does not carry over.
    if (kind !== this.kind()) this.value.set(kind === 'BUY_GET' ? 100 : null);
    this.kind.set(kind);
    this.error.set(null);
  }

  chooseTarget(target: OfferTarget): void {
    this.target.set(target);
    if (target !== 'PRODUCT') this.unitUid.set('');
  }

  chooseItem(uid: string): void {
    this.itemUid.set(uid);
    this.unitUid.set('');
    this.units.set([]);
    if (uid) this.loadUnits(uid);
  }

  private loadUnits(uid: string): void {
    this.products.listProductUnits(uid).subscribe({
      next: (units) => this.units.set(units),
      error: () => this.units.set([]),
    });
  }

  addItem(uid: string): void {
    if (uid && !this.items().some((i) => i.uid === uid)) {
      this.items.update((list) => [...list, { id: '', uid, name: this.names.get(uid) ?? 'Item' }]);
    }
    // Emptied a tick later, so the picker sees the change and is ready for the next item.
    this.adding.set(uid);
    setTimeout(() => this.adding.set(''));
  }

  removeItem(uid: string): void {
    this.items.update((list) => list.filter((i) => i.uid !== uid));
  }

  hasDay(index: number): boolean {
    return (this.runDays() & (1 << index)) !== 0;
  }

  setDay(index: number, on: boolean): void {
    this.runDays.update((d) => (on ? d | (1 << index) : d & ~(1 << index)));
  }

  private problem(kind: OfferKind): string | null {
    const value = toNumber(this.value());
    const buy = toNumber(this.buyQty());
    const get = toNumber(this.getQty());
    if (!this.name().trim()) return 'Give the offer a name.';
    if (!this.existing() && !this.code().trim()) return 'Give the offer a code.';
    if (kind === 'BUY_GET') {
      if (!(buy! > 0) || !(get! > 0)) return 'Say how many to buy and how many they get.';
      if (value === null || !(value > 0 && value <= 100)) return 'The percent off must be above 0, up to 100 (free).';
    } else if (kind === 'N_FOR') {
      if (!(buy! > 1)) return 'Say how many are sold together (2 or more).';
      if (value === null || !(value >= 0)) return 'Enter the price for all of them.';
    } else if (kind === 'PERCENT' || kind === 'SPEND') {
      if (value === null || !(value > 0 && value <= 100)) return 'The percent off must be above 0, up to 100.';
      if (kind === 'SPEND' && !(toNumber(this.minSpend())! > 0)) return 'Enter how much they must spend.';
    } else if (value === null || !(value > 0 || (kind === 'PRICE' && value === 0))) {
      return 'Enter the amount.';
    }
    if (this.target() === 'PRODUCT' && !this.itemUid()) return 'Choose the item.';
    if (this.target() === 'PRODUCTS' && this.items().length === 0) return 'Add at least one item.';
    if (this.target() === 'CATEGORY' && !this.category()) return 'Choose the category.';
    if (!this.from() || !this.to()) return 'Enter the first and last day.';
    if (this.to() < this.from()) return 'The last day cannot be before the first day.';
    if (!this.startTime() !== !this.endTime()) return 'Enter both times, or leave both empty.';
    if (this.startTime() && this.startTime() === this.endTime()) return 'The two times cannot be the same.';
    if (this.runDays() === 0) return 'Tick at least one day of the week.';
    if (this.who() === 'CUSTOMER' && !this.customerUid()) return 'Choose the customer.';
    const limit = toNumber(this.usageLimit());
    if (limit !== null && !(Number.isInteger(limit) && limit > 0)) return 'The number of uses must be a whole number above 0.';
    return null;
  }

  private request(kind: OfferKind): SaveOfferRequest {
    const target = this.target();
    const offer = this.existing();
    return {
      ...(offer ? {} : { companyUid: this.companyUid(), code: this.code().trim() }),
      name: this.name().trim(),
      target,
      targetProductUid: target === 'PRODUCT' ? this.itemUid() : null,
      targetProductUids: target === 'PRODUCTS' ? this.items().map((i) => i.uid) : null,
      targetCategory: target === 'CATEGORY' ? this.category() : null,
      effect: effectOf(kind),
      effectValue: Number(this.value()),
      effectiveFrom: this.from(),
      effectiveTo: this.to(),
      priority: Number(this.priority() || 0),
      targetCustomerUid: this.who() === 'CUSTOMER' ? this.customerUid() : null,
      targetBranchUid: this.branchUid() || null,
      targetSegment: this.who() === 'SEGMENT' ? this.segment() : null,
      minThreshold: kind === 'SPEND' ? Number(this.minSpend()) : null,
      usageLimit: toNumber(this.usageLimit()),
      couponCode: offer?.couponCode ?? null,
      combinable: offer?.combinable ?? false,
      runDays: this.runDays(),
      startTime: this.startTime() || null,
      endTime: this.endTime() || null,
      unitUid: target === 'PRODUCT' ? this.unitUid() || null : null,
      buyQty: kind === 'BUY_GET' || kind === 'N_FOR' ? Number(this.buyQty()) : null,
      getQty: kind === 'BUY_GET' ? Number(this.getQty()) : null,
      allowBelowCost: !!offer?.belowCostAllowed && this.canAllowBelowCost,
    };
  }

  save(): void {
    const kind = this.kind();
    if (!kind || this.saving()) return;
    const problem = this.problem(kind);
    this.error.set(problem);
    if (problem) return;
    const request = this.request(kind);
    const offer = this.existing();
    this.send(offer ? this.offers.update(offer.uid, request) : this.offers.create(request), request);
  }

  allowBelowCost(): void {
    const saved = this.belowCost();
    const request = this.lastRequest;
    if (!saved || !request || this.saving()) return;
    const { companyUid: _company, code: _code, ...change } = request;
    this.send(this.offers.update(saved.uid, { ...change, allowBelowCost: true }), request);
  }

  private send(call: Observable<PromotionDto>, request: SaveOfferRequest): void {
    this.saving.set(true);
    this.error.set(null);
    this.lastRequest = request;
    call.subscribe({
      next: (offer) => {
        this.saving.set(false);
        if (offer.belowCostItems?.length && !offer.belowCostAllowed) {
          this.belowCost.set(offer);
          return;
        }
        this.saved.emit();
      },
      error: (err: unknown) => {
        this.saving.set(false);
        this.error.set(serverMessage(err, 'Could not save the offer. Please try again.'));
      },
    });
  }

  close(): void {
    // Once saved (below-cost notice), closing must still refresh the list.
    if (this.belowCost()) this.saved.emit();
    else this.closed.emit();
  }
}

function toNumber(v: number | string | null): number | null {
  if (v === null || v === '') return null;
  const n = Number(v);
  return Number.isFinite(n) ? n : null;
}
