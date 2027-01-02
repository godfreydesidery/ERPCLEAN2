import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';
import { todayLocal } from '../../../shared/date.util';
import { INVALID_AMOUNT_MESSAGE, formatMoney, normaliseAmount } from '../../../shared/money.util';
import { ApService } from '../ap/ap.service';
import { SupplierBillDto } from '../ap/models/ap.model';
import { GoodsReceiptDto } from '../models/purchases.model';

/**
 * "Did you pay for these goods?" on a goods receipt (ADR-0093): Paid now, Pay later, or Bill comes
 * later. The first two enter the supplier bill. Paid now then opens the ordinary payment screen on
 * that bill, so the company's approval rules apply as they always do.
 */
@Component({
  selector: 'app-settle-receipt',
  imports: [FormsModule, RouterLink],
  template: `
    @if (billedOn(); as numbers) {
      @if (bill(); as b) {
        <div class="alert alert-success mt-3" role="status">
          Supplier bill {{ b.supplierInvoiceNo }} recorded: {{ b.currency }} {{ fmtMoney(b.grossAmount) }} owed.
          @if (waitsForManager()) {
            It can be paid once a manager has approved this delivery in
            <a routerLink="/admin/approvals/inbox">Approvals</a>.
          } @else if (b.status !== 'MATCHED') {
            It is on hold because it differs from the order.
            <a [routerLink]="['/admin/ap/supplier-bills/uid', b.uid]">Open the bill</a>
          } @else if (canPay()) {
            <a routerLink="/admin/ap/payments/record" [queryParams]="payParams(b)">Pay it</a>
          }
        </div>
      } @else if (numbers.length > 0) {
        <p class="text-muted small mt-3 mb-0">Supplier bill: {{ numbers.join(', ') }}</p>
      } @else if (canBill()) {
        <div class="erp-card mt-3">
          <div class="erp-card__head"><h2>Did you pay for these goods?</h2></div>
          <div class="erp-card__body">
            @if (later()) {
              <p class="mb-0" role="status">
                Nothing recorded. Come back to this receipt when the supplier's bill arrives.
                <button type="button" class="btn btn-link p-0 align-baseline" (click)="later.set(false)">Record it now</button>
              </p>
            } @else {
              <div class="erp-form-grid">
                <div class="erp-field">
                  <label for="srInvoice">Supplier's invoice or receipt number</label>
                  <input id="srInvoice" type="text" class="form-control" maxlength="60" autocomplete="off"
                         aria-describedby="srInvoiceHelp" [ngModel]="invoiceNo()" (ngModelChange)="invoiceNo.set($event)" />
                  <small id="srInvoiceHelp" class="text-muted">Leave blank if they gave you none.</small>
                </div>
                <div class="erp-field">
                  <label for="srDate">Date on it</label>
                  <input id="srDate" type="date" class="form-control" [ngModel]="billDate()" (ngModelChange)="billDate.set($event)" />
                </div>
                <div class="erp-field">
                  <label for="srVat">VAT on top of the cost (optional)</label>
                  <input id="srVat" type="text" inputmode="decimal" class="form-control" autocomplete="off"
                         [ngModel]="vat()" (ngModelChange)="vat.set($event)" />
                </div>
              </div>
              <div class="d-flex flex-wrap gap-2 mt-3">
                @if (canPay()) {
                  <button type="button" class="btn btn-primary" [disabled]="saving()" (click)="record(true)">Paid now</button>
                }
                <button type="button" class="btn btn-outline-primary" [disabled]="saving()" (click)="record(false)">Pay later</button>
                <button type="button" class="btn btn-outline-secondary" [disabled]="saving()" (click)="later.set(true)">Bill comes later</button>
              </div>
              @if (error(); as msg) { <p class="text-danger mt-2 mb-0" role="alert">{{ msg }}</p> }
            }
          </div>
        </div>
      }
    }
  `,
})
export class SettleReceiptComponent {
  private readonly ap = inject(ApService);
  private readonly router = inject(Router);
  private readonly session = inject(SessionStore);

  readonly receipt = input.required<GoodsReceiptDto>();

  /** Invoice numbers already entered for the receipt; null until known. */
  readonly billedOn = signal<string[] | null>(null);
  readonly bill = signal<SupplierBillDto | null>(null);
  readonly later = signal(false);
  readonly invoiceNo = signal('');
  readonly billDate = signal(todayLocal());
  readonly vat = signal('');
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  readonly canBill = computed(() =>
    this.session.hasPermission('AP.BILL.ENTER') && this.session.hasPermission('AP.BILL.MATCH'));
  readonly canPay = computed(() => this.session.hasPermission('AP.PAYMENT.RUN'));
  readonly waitsForManager = computed(() => {
    const state = this.bill()?.directReceiptRatification;
    return state === 'AWAITING_RATIFICATION' || state === 'RATIFICATION_REFUSED';
  });

  readonly fmtMoney = formatMoney;

  constructor() {
    effect(() => {
      const uid = this.receipt().uid;
      if (!this.canBill() && !this.session.hasPermission('AP.VIEW')) return;
      // A failed read hides the question: asking twice for one bill is worse than not asking.
      this.ap.billsForReceipt(uid).subscribe({
        next: (numbers) => this.billedOn.set(numbers ?? []),
        error: () => this.billedOn.set(null),
      });
    });
  }

  payParams(b: SupplierBillDto): Record<string, string> {
    return { billUid: b.uid, tender: 'CASH' };
  }

  record(paidNow: boolean): void {
    const vat = normaliseAmount(this.vat());
    if (vat === null) { this.error.set(INVALID_AMOUNT_MESSAGE); return; }
    if (!this.billDate()) { this.error.set('Enter the date on the bill.'); return; }
    this.saving.set(true);
    this.error.set(null);
    this.ap.billReceipt({
      goodsReceiptUid: this.receipt().uid,
      supplierInvoiceNo: this.invoiceNo().trim() || undefined,
      billDate: this.billDate(),
      vatAmount: vat && +vat > 0 ? vat : undefined,
    }).subscribe({
      next: (bill) => {
        this.saving.set(false);
        this.bill.set(bill);
        if (paidNow && bill.status === 'MATCHED' && !this.waitsForManager()) {
          void this.router.navigate(['/admin/ap/payments/record'], { queryParams: this.payParams(bill) });
        }
      },
      error: (err: unknown) => {
        this.saving.set(false);
        const errors = err instanceof HttpErrorResponse
          ? (err.error as { errors?: string[] } | null)?.errors : null;
        this.error.set(errors?.[0] ?? 'Could not record the supplier bill.');
      },
    });
  }
}
