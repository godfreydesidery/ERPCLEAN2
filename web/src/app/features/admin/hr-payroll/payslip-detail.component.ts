import { Component, computed, DestroyRef, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { blobErrorMessage } from '../../../core/api/blob-error';
import { SessionStore } from '../../../core/auth/session.store';
import { formatMoney } from '../../../shared/money.util';
import { DocumentsService } from '../documents/documents.service';
import { HrPayrollService } from './hr-payroll.service';
import { PayslipDto } from './models/hr-payroll.model';
import { AppDatePipe } from '../../../shared/app-date.pipe';

/**
 * Individual payslip view — read-only, handed to the employee.
 * Route: /admin/hr/payslips/uid/:uid
 *
 * P-06: "Download PDF" renders the branded payslip through the documents pipeline
 * (type PAYSLIP). The server requires HR.PAYROLL.VIEW (this screen's own gate) on top of
 * DOCUMENT.RENDER, so the button is shown only to callers holding DOCUMENT.RENDER.
 */
@Component({
  selector: 'app-payslip-detail',
  imports: [AppDatePipe, RouterLink],
  templateUrl: './payslip-detail.component.html',
  styleUrl: './payslip-detail.component.scss',
})
export class PayslipDetailComponent {
  private readonly hrService = inject(HrPayrollService);
  private readonly documentsService = inject(DocumentsService);
  private readonly session = inject(SessionStore);
  private readonly destroyRef = inject(DestroyRef);

  readonly uid = input.required<string>();

  readonly payslip = signal<PayslipDto | null>(null);
  readonly state = signal<'loading' | 'idle' | 'error'>('loading');

  readonly canPrint = computed(() => this.session.hasPermission('DOCUMENT.RENDER'));
  readonly printing = signal(false);
  readonly printError = signal<string | null>(null);

  /** Coerce + format money with thousand separators (shared util). */
  readonly fmtMoney = formatMoney;

  constructor() {
    queueMicrotask(() => this.load());
  }

  private load(): void {
    this.state.set('loading');
    this.hrService.getPayslipByUid(this.uid()).subscribe({
      next: (p) => {
        this.payslip.set(p);
        this.state.set('idle');
      },
      error: () => this.state.set('error'),
    });
  }

  /** Render the payslip as a PDF and trigger a browser download. */
  downloadPdf(): void {
    if (this.printing()) return;
    this.printing.set(true);
    this.printError.set(null);
    this.documentsService
      .renderBlob('PAYSLIP', this.uid())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (blob) => {
          this.printing.set(false);
          const url = URL.createObjectURL(blob);
          const anchor = document.createElement('a');
          anchor.href = url;
          anchor.download = `payslip-${this.payslip()?.payslipNumber ?? this.uid()}.pdf`;
          anchor.click();
          URL.revokeObjectURL(url);
        },
        error: (err) => {
          this.printing.set(false);
          // Error body is a Blob (responseType: 'blob') — surface the friendly server message.
          void blobErrorMessage(err, 'Could not generate the payslip PDF.').then((m) =>
            this.printError.set(m),
          );
        },
      });
  }
}
