import { DecimalPipe } from '@angular/common';
import { Component, input, output } from '@angular/core';
import { SubscriptionInvoice, stageTagClass } from './subscription.model';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';

/**
 * One subscription invoice (ADR-0075): seller and buyer TIN/VRN, lines, subtotal, VAT, total.
 * Shared by the operator console and the tenant's My subscription page. Print-friendly: the Print
 * button hands the page to the browser's print dialog.
 */
@Component({
  selector: 'app-subscription-invoice',
  imports: [EnumLabelPipe, AppDatePipe, DecimalPipe],
  template: `
    @let inv = invoice();
    <article class="erp-card sub-invoice" [attr.aria-labelledby]="'inv-title-' + inv.uid" data-testid="invoice-detail">
      <div class="erp-card__head d-flex justify-content-between align-items-center flex-wrap gap-2">
        <h3 class="h6 mb-0" [id]="'inv-title-' + inv.uid">
          Invoice {{ inv.invoiceNo }}
          <span class="status-tag ms-2" [class]="'status-tag ' + statusClass(inv.status)">{{ inv.status | enumLabel }}</span>
        </h3>
        <span class="d-print-none">
          <button type="button" class="btn btn-sm btn-outline-secondary me-1" (click)="print()">Print</button>
          <button type="button" class="btn btn-sm btn-outline-secondary" (click)="closed.emit()">Close</button>
        </span>
      </div>
      <div class="erp-card__body">
        <div class="row g-3 mb-3">
          <div class="col-sm-6">
            <h4 class="h6">From</h4>
            <p class="mb-0" data-testid="seller">
              {{ inv.seller.name }}<br />
              TIN: {{ inv.seller.tin || '—' }}<br />
              VRN: {{ inv.seller.vrn || '—' }}
            </p>
          </div>
          <div class="col-sm-6">
            <h4 class="h6">Billed to</h4>
            <p class="mb-0" data-testid="buyer">
              {{ inv.buyer.name }}<br />
              TIN: {{ inv.buyer.tin || '—' }}<br />
              VRN: {{ inv.buyer.vrn || '—' }}
            </p>
          </div>
        </div>
        <dl class="row mb-3">
          <dt class="col-sm-3">Plan</dt><dd class="col-sm-9">{{ inv.planName }}</dd>
          <dt class="col-sm-3">Period</dt>
          <dd class="col-sm-9">{{ inv.periodStart | appDate }} to {{ inv.periodEnd | appDate }}</dd>
          <dt class="col-sm-3">Issued</dt><dd class="col-sm-9">{{ inv.issuedOn | appDate }}</dd>
          <dt class="col-sm-3">Due</dt><dd class="col-sm-9">{{ inv.dueOn | appDate }}</dd>
          @if (inv.paidOn) {
            <dt class="col-sm-3">Paid on</dt><dd class="col-sm-9">{{ inv.paidOn | appDate }}</dd>
          }
          @if (inv.voidReason) {
            <dt class="col-sm-3">Void reason</dt><dd class="col-sm-9">{{ inv.voidReason }}</dd>
          }
        </dl>
        <div class="erp-table-wrap">
          <table class="erp-table">
            <caption class="sr-only">Lines of invoice {{ inv.invoiceNo }}</caption>
            <thead>
              <tr>
                <th scope="col">#</th>
                <th scope="col">Description</th>
                <th scope="col" class="text-end">Amount ({{ inv.currencyCode }})</th>
              </tr>
            </thead>
            <tbody>
              @for (l of inv.lines; track l.lineNo) {
                <tr>
                  <td>{{ l.lineNo }}</td>
                  <td>{{ l.description }}</td>
                  <td class="text-end">{{ l.amount | number: '1.2-2' }}</td>
                </tr>
              }
            </tbody>
            <tfoot>
              <tr>
                <th scope="row" colspan="2" class="text-end">Subtotal</th>
                <td class="text-end" data-testid="inv-subtotal">{{ inv.subtotal | number: '1.2-2' }}</td>
              </tr>
              <tr>
                <th scope="row" colspan="2" class="text-end">VAT ({{ inv.vatRate | number: '1.0-2' }}%)</th>
                <td class="text-end" data-testid="inv-vat">{{ inv.vatAmount | number: '1.2-2' }}</td>
              </tr>
              <tr>
                <th scope="row" colspan="2" class="text-end">Total</th>
                <td class="text-end fw-semibold" data-testid="inv-total">{{ inv.total | number: '1.2-2' }} {{ inv.currencyCode }}</td>
              </tr>
            </tfoot>
          </table>
        </div>
      </div>
    </article>
  `,
})
export class SubscriptionInvoiceComponent {
  readonly invoice = input.required<SubscriptionInvoice>();
  readonly closed = output<void>();

  statusClass(status: string): string {
    switch (status) {
      case 'PAID': return stageTagClass('ACTIVE');
      case 'OPEN': return stageTagClass('GRACE');
      default: return stageTagClass('UNRESTRICTED');
    }
  }

  print(): void {
    window.print();
  }
}
