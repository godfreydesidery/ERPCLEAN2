import { DecimalPipe } from '@angular/common';
import { Component, computed, input, output, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { blobErrorMessage } from '../../../core/api/blob-error';
import { PaymentMethod, SubscriptionInvoice, stageTagClass } from './subscription.model';
import { AppDatePipe } from '../../../shared/app-date.pipe';
import { EnumLabelPipe } from '../../../shared/enum-label.pipe';

/**
 * One invoice (ADR-0075): seller and buyer TIN/VRN, lines, subtotal, VAT, total. A one-off (ADR-0089) or
 * SMS (ADR-0090) invoice has no plan or period, and shows quantities, unit prices and what is left to pay.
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
          @if (pdfWith()) {
            <button type="button" class="btn btn-sm btn-outline-secondary me-1" [disabled]="downloading()" (click)="download()">
              {{ downloading() ? 'Downloading…' : 'Download PDF' }}
            </button>
          }
          <button type="button" class="btn btn-sm btn-outline-secondary me-1" (click)="print()">Print</button>
          <button type="button" class="btn btn-sm btn-outline-secondary" (click)="closed.emit()">Close</button>
        </span>
      </div>
      <div class="erp-card__body">
        @if (pdfError(); as msg) { <p class="text-danger d-print-none" role="alert">{{ msg }}</p> }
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
          @if (inv.planName) {
            <dt class="col-sm-3">Plan</dt><dd class="col-sm-9">{{ inv.planName }}</dd>
          }
          @if (inv.periodStart) {
            <dt class="col-sm-3">Period</dt>
            <dd class="col-sm-9">{{ inv.periodStart | appDate }} to {{ inv.periodEnd | appDate }}</dd>
          }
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
                @if (withQuantity()) {
                  <th scope="col" class="text-end">Quantity</th>
                  <th scope="col" class="text-end">Unit price</th>
                }
                <th scope="col" class="text-end">Amount ({{ inv.currencyCode }})</th>
              </tr>
            </thead>
            <tbody>
              @for (l of inv.lines; track l.lineNo) {
                <tr>
                  <td>{{ l.lineNo }}</td>
                  <td>{{ l.description }}</td>
                  @if (withQuantity()) {
                    <td class="text-end">{{ l.quantity | number: '1.0-2' }}</td>
                    <td class="text-end">{{ l.unitPrice | number: '1.2-2' }}</td>
                  }
                  <td class="text-end">{{ l.amount | number: '1.2-2' }}</td>
                </tr>
              }
            </tbody>
            <tfoot>
              <tr>
                <th scope="row" [attr.colspan]="labelSpan()" class="text-end">Subtotal</th>
                <td class="text-end" data-testid="inv-subtotal">{{ inv.subtotal | number: '1.2-2' }}</td>
              </tr>
              <tr>
                <th scope="row" [attr.colspan]="labelSpan()" class="text-end">VAT ({{ inv.vatRate | number: '1.0-2' }}%)</th>
                <td class="text-end" data-testid="inv-vat">{{ inv.vatAmount | number: '1.2-2' }}</td>
              </tr>
              <tr>
                <th scope="row" [attr.colspan]="labelSpan()" class="text-end">Total</th>
                <td class="text-end fw-semibold" data-testid="inv-total">{{ inv.total | number: '1.2-2' }} {{ inv.currencyCode }}</td>
              </tr>
              @if (inv.status === 'OPEN' && inv.amountPaid > 0) {
                <tr>
                  <th scope="row" [attr.colspan]="labelSpan()" class="text-end">Paid</th>
                  <td class="text-end" data-testid="inv-paid">{{ inv.amountPaid | number: '1.2-2' }}</td>
                </tr>
                <tr>
                  <th scope="row" [attr.colspan]="labelSpan()" class="text-end">Balance</th>
                  <td class="text-end fw-semibold" data-testid="inv-balance">{{ inv.balance | number: '1.2-2' }} {{ inv.currencyCode }}</td>
                </tr>
              }
            </tfoot>
          </table>
        </div>
        @if (howToPay().length > 0) {
          <h4 class="h6 mt-3">How to pay</h4>
          <ul class="mb-1" data-testid="how-to-pay">
            @for (m of howToPay(); track m.uid) {
              <li>
                <strong>{{ m.providerName }}: {{ m.accountNo }}</strong>, {{ payTo(m) }}
                @if (m.instructions) { <div class="small text-muted">{{ m.instructions }}</div> }
              </li>
            }
          </ul>
          <p class="small text-muted mb-0">Use {{ inv.invoiceNo }} as the payment reference.</p>
        }
      </div>
    </article>
  `,
})
export class SubscriptionInvoiceComponent {
  readonly invoice = input.required<SubscriptionInvoice>();
  readonly paymentMethods = input<PaymentMethod[]>([]);
  /** Fetches the PDF; the operator and the tenant use different endpoints. */
  readonly pdfWith = input<((uid: string) => Observable<Blob>) | null>(null);
  readonly closed = output<void>();

  readonly withQuantity = computed(() => this.invoice().kind !== 'SUBSCRIPTION');
  /** The columns before the amount. */
  readonly labelSpan = computed(() => (this.withQuantity() ? 4 : 2));
  readonly downloading = signal(false);
  readonly pdfError = signal<string | null>(null);

  /** Only while the invoice is unpaid, and only what takes its currency. */
  readonly howToPay = computed(() => {
    const inv = this.invoice();
    return inv.status === 'OPEN'
      ? this.paymentMethods().filter((m) => !m.currencyCode || m.currencyCode === inv.currencyCode)
      : [];
  });

  statusClass(status: string): string {
    switch (status) {
      case 'PAID': return stageTagClass('ACTIVE');
      case 'OPEN': return stageTagClass('GRACE');
      default: return stageTagClass('UNRESTRICTED');
    }
  }

  /** "Orbix Systems, branch Samora, SWIFT CORUTZTZ" */
  payTo(m: PaymentMethod): string {
    return [m.accountName, m.bankBranch && `branch ${m.bankBranch}`, m.swiftBic && `SWIFT ${m.swiftBic}`]
      .filter(Boolean)
      .join(', ');
  }

  download(): void {
    const fetchPdf = this.pdfWith();
    const inv = this.invoice();
    if (!fetchPdf || this.downloading()) return;
    this.downloading.set(true);
    this.pdfError.set(null);
    fetchPdf(inv.uid).subscribe({
      next: (blob) => {
        this.downloading.set(false);
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `${inv.invoiceNo}.pdf`;
        a.click();
        URL.revokeObjectURL(url);
      },
      error: (err) => {
        this.downloading.set(false);
        void blobErrorMessage(err, 'Could not download the PDF.').then((m) => this.pdfError.set(m));
      },
    });
  }

  print(): void {
    window.print();
  }
}
