import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, computed, DestroyRef, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { AlertService } from '../../../../core/feedback/alert.service';
import { SessionStore } from '../../../../core/auth/session.store';
import { blobErrorMessage } from '../../../../core/api/blob-error';
import { PurchaseReturnDto } from '../../models/purchases.model';
import { DocumentsService } from '../../documents/documents.service';
import { PurchaseReturnExportFormat, PurchaseReturnService } from './purchase-return.service';

import { EnumLabelPipe } from '../../../../shared/enum-label.pipe';
import { AppDatePipe } from '../../../../shared/app-date.pipe';
type LoadState = 'loading' | 'idle' | 'error';

const EXTENSIONS: Record<PurchaseReturnExportFormat, string> = { PDF: 'pdf', XLSX: 'xlsx', CSV: 'csv' };

@Component({
  selector: 'app-purchase-return-detail',
  imports: [AppDatePipe, EnumLabelPipe, RouterLink, DecimalPipe],
  templateUrl: './purchase-return-detail.component.html',
  styleUrl: './purchase-return-detail.component.scss',
})
export class PurchaseReturnDetailComponent {
  private readonly returnService = inject(PurchaseReturnService);
  private readonly documentsService = inject(DocumentsService);
  private readonly alerts = inject(AlertService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly session = inject(SessionStore);

  readonly uid = input.required<string>();

  readonly entity = signal<PurchaseReturnDto | null>(null);
  readonly state = signal<LoadState>('loading');

  readonly confirming = signal(false);
  readonly confirmError = signal<string | null>(null);

  // ── Print / export ─────────────────────────────────────────────────────────
  /** The format currently downloading, or null. One at a time. */
  readonly exporting = signal<PurchaseReturnExportFormat | null>(null);
  readonly exportError = signal<string | null>(null);

  readonly canConfirm = computed(() => this.session.hasPermission('PURCHASE.RETURN.CREATE'));
  /**
   * Same gate as the endpoint: this page already requires PURCHASE.RETURN.VIEW (route guard),
   * and printing/exporting additionally needs DOCUMENT.RENDER — the code that gates GRN printing.
   */
  readonly canPrint = computed(() => this.session.hasPermission('DOCUMENT.RENDER'));
  readonly isDraft = computed(() => this.entity()?.status === 'DRAFT');

  // ── AP debit note raised on confirm (P-22) ──────────────────────────────────
  /** The server renders DEBIT_NOTE only for callers holding AP.VIEW as well as DOCUMENT.RENDER. */
  readonly canPrintDebitNote = computed(
    () => this.session.hasPermission('DOCUMENT.RENDER') && this.session.hasPermission('AP.VIEW'),
  );
  readonly printingDebitNote = signal(false);
  readonly debitNoteError = signal<string | null>(null);

  constructor() {
    queueMicrotask(() => this.load());
  }

  private load(): void {
    this.state.set('loading');
    this.returnService.getByUid(this.uid()).subscribe({
      next: (r) => { this.entity.set(r); this.state.set('idle'); },
      error: () => this.state.set('error'),
    });
  }

  confirm(): void {
    if (this.confirming()) return;
    this.confirming.set(true);
    this.confirmError.set(null);
    this.returnService.confirm(this.uid()).subscribe({
      next: (updated) => {
        this.confirming.set(false);
        this.entity.set(updated);
        this.alerts.success('Purchase return confirmed', updated.returnNumber);
      },
      error: (err) => {
        this.confirmError.set(this.messageFrom(err, 'Could not confirm return.'));
        this.confirming.set(false);
      },
    });
  }

  /** Download the purchase return as PDF (print), Excel or CSV. */
  download(format: PurchaseReturnExportFormat): void {
    if (this.exporting()) return;
    this.exporting.set(format);
    this.exportError.set(null);
    this.returnService
      .exportBlob(this.uid(), format)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (blob) => {
          this.exporting.set(null);
          const number = this.entity()?.returnNumber ?? this.uid();
          triggerBlobDownload(blob, `purchase-return-${number}.${EXTENSIONS[format]}`);
        },
        error: (err) => {
          this.exporting.set(null);
          const fallback = format === 'PDF' ? 'Could not generate the PDF.' : 'Could not export the return.';
          // Error body is a Blob (responseType: 'blob') — surface the friendly server message.
          void blobErrorMessage(err, fallback).then((m) => this.exportError.set(m));
        },
      });
  }

  /** Download the AP debit note this return raised, as a PDF (documents pipeline, DEBIT_NOTE). */
  printDebitNote(): void {
    const debitNoteUid = this.entity()?.debitNoteUid;
    if (!debitNoteUid || this.printingDebitNote()) return;
    this.printingDebitNote.set(true);
    this.debitNoteError.set(null);
    this.documentsService
      .renderBlob('DEBIT_NOTE', debitNoteUid)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (blob) => {
          this.printingDebitNote.set(false);
          const number = this.entity()?.returnNumber ?? this.uid();
          triggerBlobDownload(blob, `debit-note-${number}.pdf`);
        },
        error: (err) => {
          this.printingDebitNote.set(false);
          void blobErrorMessage(err, 'Could not generate the debit note PDF.').then((m) =>
            this.debitNoteError.set(m),
          );
        },
      });
  }

  private messageFrom(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      const errors = (err.error as { errors?: string[] })?.errors;
      if (errors?.length) return errors[0];
    }
    return fallback;
  }
}

/** Create an object URL for a blob and click a synthetic anchor to download it. */
function triggerBlobDownload(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = filename;
  anchor.click();
  URL.revokeObjectURL(url);
}
