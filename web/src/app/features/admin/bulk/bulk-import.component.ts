import { HttpErrorResponse } from '@angular/common/http';
import { Component, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AlertService } from '../../../core/feedback/alert.service';
import { ConfirmService } from '../../../core/feedback/confirm.service';
import { blobErrorMessage } from '../../../core/api/blob-error';
import { Company } from '../models/company.model';
import { PriceListDto } from '../models/product.model';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { ProductService } from '../products/product.service';
import { EntityDescriptor, ImportReport } from './bulk-import.model';
import { BulkImportService } from './bulk-import.service';

import { EnumLabelPipe } from '../../../shared/enum-label.pipe';
import { SessionStore } from '../../../core/auth/session.store';
import { UidOption } from '../../../shared/uid-picker/uid-picker.component';
import { ReportFilterOptionsService } from '../reporting/report-filter-options.service';
type EntitiesState = 'loading' | 'idle' | 'error' | 'forbidden';

/** The entity key whose export needs a price-list picker (the export defaults to the company's
 * default list otherwise, which is frequently empty — see BulkImportService.exportCurrent()). */
const PRICES_ENTITY_KEY = 'prices';

/** The entity key whose import/export is scoped to the active branch (stock is branch-specific),
 * so the wizard asks which branch first. */
const STOCK_ENTITY_KEY = 'stock';

/**
 * Generic bulk-import wizard: pick an entity type → download its XLSX template → upload a filled
 * file for a validate dry-run → commit. Drives entirely off `GET /bulk/entities`, so it grows with
 * the backend's importable entity registry with no client-side entity list to maintain.
 *
 * Route: /admin/bulk-import. The route guard admits ANY of the import permission codes
 * (PRODUCT.IMPORT / CUSTOMER.IMPORT / SUPPLIER.IMPORT / PRICE.MASS_UPDATE / STOCK.IMPORT — the
 * "Product prices & cost" and "Stock on-hand levels" imports both render in THIS wizard); the
 * entities endpoint itself 403s when the caller can import nothing, which this component renders as
 * a calm "no permission" state rather than a hard failure.
 */
@Component({
  selector: 'app-bulk-import',
  imports: [EnumLabelPipe, FormsModule],
  templateUrl: './bulk-import.component.html',
  styleUrl: './bulk-import.component.scss',
})
export class BulkImportComponent {
  private readonly bulkService = inject(BulkImportService);
  private readonly confirmDialog = inject(ConfirmService);
  private readonly productService = inject(ProductService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly alerts = inject(AlertService);
  private readonly filterOptions = inject(ReportFilterOptionsService);
  private readonly session = inject(SessionStore);

  /** Template ref to the native file input — cleared programmatically on reset/entity change so a
   * stale filename never lingers in the OS-rendered picker after "Import another file". */
  private readonly fileInputEl = viewChild<ElementRef<HTMLInputElement>>('bulkFileInput');

  // ── Entity picker ────────────────────────────────────────────────────────────
  readonly entities = signal<EntityDescriptor[]>([]);
  readonly entitiesState = signal<EntitiesState>('loading');
  readonly selectedKey = signal('');
  readonly selectedEntity = computed<EntityDescriptor | null>(
    () => this.entities().find((e) => e.key === this.selectedKey()) ?? null,
  );
  readonly isPricesEntity = computed(() => this.selectedKey() === PRICES_ENTITY_KEY);
  readonly isStockEntity = computed(() => this.selectedKey() === STOCK_ENTITY_KEY);
  /** Products and prices are shared by every branch; said on the page, because it surprises people. */
  readonly isCompanyWide = computed(() => ['products', PRICES_ENTITY_KEY].includes(this.selectedKey()));

  // ── Branch (stock only, issue #599) ──────────────────────────────────────────
  readonly branches = signal<UidOption[]>([]);
  readonly stockBranchUid = signal(this.session.activeBranchUid() ?? '');
  readonly stockBranchName = computed(
    () => this.branches().find((b) => b.uid === this.stockBranchUid())?.label ?? 'your current branch',
  );
  /** What the service sends; empty for everything that is not kept per branch. */
  private readonly targetBranch = computed(() => (this.isStockEntity() ? this.stockBranchUid() : ''));

  /** Upload-level settings the selected import asks for (G-52, e.g. the go-live date). */
  readonly entityOptions = computed(() => this.selectedEntity()?.options ?? []);
  readonly isAtomic = computed(() => this.selectedEntity()?.atomic === true);

  // ── Upload options (sent as form fields beside the file) ──────────────────────
  readonly optionValues = signal<Record<string, string>>({});
  /** Labels of required options still blank — the upload waits until they're filled. */
  readonly missingOptions = computed(() =>
    this.entityOptions()
      .filter((o) => o.required && !(this.optionValues()[o.key] ?? '').trim())
      .map((o) => o.label),
  );

  // ── Company + price-list context (prices export only) ─────────────────────────
  readonly companies = signal<Company[]>([]);
  readonly selectedCompanyId = signal('');
  readonly companyState = signal<'idle' | 'loading' | 'error'>('idle');
  readonly priceLists = signal<PriceListDto[]>([]);
  readonly priceListsState = signal<'idle' | 'loading' | 'error'>('idle');
  readonly selectedPriceListCode = signal('');

  // ── Template download / current-data export ───────────────────────────────────
  readonly downloadingTemplate = signal(false);
  readonly templateError = signal<string | null>(null);
  readonly exportingCurrent = signal(false);
  readonly exportError = signal<string | null>(null);

  // ── Upload & validate ────────────────────────────────────────────────────────
  readonly selectedFile = signal<File | null>(null);
  readonly validating = signal(false);
  readonly validateError = signal<string | null>(null);
  /** The entity the picked file's NAME belongs to, when that isn't the selected one (see
   * `entityKeyFromFilename`). Set instead of uploading, so the operator fixes the picker rather than
   * reading a wall of identical row errors. */
  readonly wrongEntityFile = signal<EntityDescriptor | null>(null);

  // ── Commit ───────────────────────────────────────────────────────────────────
  readonly committing = signal(false);
  readonly commitError = signal<string | null>(null);
  readonly committed = signal(false);

  // ── Report (shared by both validate and commit — mode discriminates the copy) ─
  readonly report = signal<ImportReport | null>(null);

  readonly canCommit = computed(() => {
    const rep = this.report();
    return rep !== null && rep.mode === 'VALIDATE' && rep.errors === 0 && !this.committed();
  });

  constructor() {
    queueMicrotask(() => this.loadEntities());
  }

  // ── Entities ─────────────────────────────────────────────────────────────────

  private loadEntities(): void {
    this.entitiesState.set('loading');
    this.bulkService.listEntities().subscribe({
      next: (list) => {
        this.entities.set(list);
        this.entitiesState.set(list.length > 0 ? 'idle' : 'forbidden');
        if (list.length > 0) {
          this.selectedKey.set(list[0].key);
          if (list[0].key === PRICES_ENTITY_KEY) this.ensurePriceListsLoaded();
          this.ensureBranchesLoaded();
        }
      },
      error: (err) =>
        this.entitiesState.set(err instanceof HttpErrorResponse && err.status === 403 ? 'forbidden' : 'error'),
    });
  }

  onEntityChange(key: string): void {
    this.selectedKey.set(key);
    this.templateError.set(null);
    this.exportError.set(null);
    this.selectedPriceListCode.set('');
    this.optionValues.set({});
    this.resetFileState();
    if (key === PRICES_ENTITY_KEY) this.ensurePriceListsLoaded();
    this.ensureBranchesLoaded();
  }

  private ensureBranchesLoaded(): void {
    if (!this.isStockEntity() || this.branches().length > 0) return;
    this.filterOptions.activeCompanyBranchOptions().subscribe((list) => this.branches.set(list));
  }

  /** Another branch makes the checked file meaningless, so it has to be chosen again. */
  onStockBranchChange(uid: string): void {
    this.stockBranchUid.set(uid);
    this.exportError.set(null);
    this.resetFileState();
  }

  optionValue(key: string): string {
    return this.optionValues()[key] ?? '';
  }

  /** A changed option invalidates the preview: the file is validated again with the new value. */
  setOption(key: string, value: string | boolean): void {
    const text = typeof value === 'boolean' ? (value ? 'true' : '') : value;
    this.optionValues.update((v) => ({ ...v, [key]: text }));
    const file = this.selectedFile();
    if (file && !this.committed() && this.wrongEntityFile() === null) {
      this.report.set(null);
      this.validateFile(file);
    }
  }


  // ── Company + price-list context (prices export only) ─────────────────────────

  /** Lazily loads companies (once) then the active company's price lists — only needed while the
   * `prices` entity is selected, so other entity types never pay for this extra round-trip. */
  private ensurePriceListsLoaded(): void {
    if (this.companies().length > 0) {
      if (this.priceLists().length === 0 && this.priceListsState() !== 'loading') {
        this.loadPriceLists(this.selectedCompanyId());
      }
      return;
    }
    this.companyState.set('loading');
    this.organisationService.current().subscribe({
      next: (org) => {
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            this.companyState.set('idle');
            if (list.length > 0) {
              this.selectedCompanyId.set(list[0].id);
              this.loadPriceLists(list[0].id);
            }
          },
          error: () => this.companyState.set('error'),
        });
      },
      error: () => this.companyState.set('error'),
    });
  }

  private loadPriceLists(companyId: string): void {
    this.priceListsState.set('loading');
    this.productService.listPriceLists(companyId).subscribe({
      next: (rows) => {
        this.priceLists.set(rows.filter((pl) => pl.status === 'ACTIVE'));
        this.priceListsState.set('idle');
      },
      error: () => {
        this.priceLists.set([]);
        this.priceListsState.set('error');
      },
    });
  }

  onCompanyChange(id: string): void {
    this.selectedCompanyId.set(id);
    this.selectedPriceListCode.set('');
    this.priceLists.set([]);
    if (id) this.loadPriceLists(id);
  }

  onPriceListCodeChange(code: string): void {
    this.selectedPriceListCode.set(code);
    this.exportError.set(null);
  }

  // ── Template download ────────────────────────────────────────────────────────

  downloadTemplate(): void {
    const key = this.selectedKey();
    if (!key || this.downloadingTemplate()) return;
    this.downloadingTemplate.set(true);
    this.templateError.set(null);
    this.bulkService.downloadTemplate(key, this.targetBranch()).subscribe({
      next: (blob) => {
        this.downloadingTemplate.set(false);
        triggerBlobDownload(blob, `${key}-import-template.xlsx`);
      },
      error: (err) => {
        this.downloadingTemplate.set(false);
        void blobErrorMessage(err, 'Could not download the template.').then((m) => this.templateError.set(m));
      },
    });
  }

  // ── Export current data (download → edit → re-upload round-trip) ─────────────

  exportCurrent(): void {
    const key = this.selectedKey();
    if (!key || this.exportingCurrent()) return;
    if (this.isPricesEntity() && !this.selectedPriceListCode()) {
      this.exportError.set('Select a price list to export.');
      return;
    }
    this.exportingCurrent.set(true);
    this.exportError.set(null);
    const priceListCode = this.isPricesEntity() ? this.selectedPriceListCode() : undefined;
    this.bulkService.exportCurrent(key, priceListCode, this.targetBranch()).subscribe({
      next: (blob) => {
        this.exportingCurrent.set(false);
        triggerBlobDownload(blob, `${key}-export.xlsx`);
      },
      error: (err) => {
        this.exportingCurrent.set(false);
        void blobErrorMessage(err, 'Could not export the current data.').then((m) => this.exportError.set(m));
      },
    });
  }

  // ── Upload & validate ────────────────────────────────────────────────────────

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0] ?? null;
    input.value = ''; // allow re-selecting the same file later
    if (!file) return;
    const lower = file.name.toLowerCase();
    if (!lower.endsWith('.xlsx') && !lower.endsWith('.csv')) {
      this.validateError.set('Please choose an .xlsx or .csv file — the template you downloaded in step 2.');
      return;
    }
    this.report.set(null);
    this.commitError.set(null);
    this.committed.set(false);
    this.wrongEntityFile.set(null);
    this.selectedFile.set(file);

    // The entity picker defaults to the first entity and resets on reload, so it is easy to export
    // one entity, edit it, and upload it under another — every row then fails on a column the file
    // doesn't have. Our own downloads are named after their entity, so catch that here and offer the
    // one-click fix. (The backend re-checks the real headers, which also covers renamed files.)
    const fileEntity = this.entityFromFilename(file.name);
    if (fileEntity && fileEntity.key !== this.selectedKey()) {
      this.wrongEntityFile.set(fileEntity);
      return;
    }
    this.validateFile(file);
  }

  /** Switches the picker to the file's entity and validates — the fix for a mis-picked entity. */
  useFileEntity(): void {
    const target = this.wrongEntityFile();
    const file = this.selectedFile();
    if (!target || !file) return;
    this.selectedKey.set(target.key);
    this.wrongEntityFile.set(null);
    if (target.key === PRICES_ENTITY_KEY) this.ensurePriceListsLoaded();
    this.ensureBranchesLoaded();
    this.validateFile(file);
  }

  /** The entity a file downloaded from THIS wizard belongs to: `<key>-export.xlsx` /
   * `<key>-import-template.xlsx` (see `downloadTemplate`/`exportCurrent`). Null for any other name —
   * a renamed or hand-built file is not second-guessed here; the backend validates its headers. */
  private entityFromFilename(name: string): EntityDescriptor | null {
    const match = /^(.+?)-(?:export|import-template)(?:\s*\(\d+\))?\.xlsx$/i.exec(name.trim());
    if (!match) return null;
    const key = match[1].toLowerCase();
    return this.entities().find((e) => e.key.toLowerCase() === key) ?? null;
  }

  private validateFile(file: File): void {
    const key = this.selectedKey();
    if (!key || this.validating()) return;
    const missing = this.missingOptions();
    if (missing.length > 0) {
      this.validateError.set(`Enter ${missing.join(', ')} above, then the file is checked.`);
      return;
    }
    this.validating.set(true);
    this.validateError.set(null);
    this.bulkService.validate(key, file, this.optionValues(), this.targetBranch()).subscribe({
      next: (rep) => {
        this.report.set(rep);
        this.validating.set(false);
      },
      error: (err) => {
        this.validating.set(false);
        this.validateError.set(this.messageFrom(err, 'Could not validate the file.'));
      },
    });
  }

  // ── Commit ───────────────────────────────────────────────────────────────────

  async commit(): Promise<void> {
    const key = this.selectedKey();
    const file = this.selectedFile();
    if (!key || !file || !this.canCommit() || this.committing()) return;
    const ok = await this.confirmDialog.confirm({
      title: 'Commit this import?',
      message: this.isStockEntity()
        ? `This will change stock at ${this.stockBranchName()} only. The changes are not rolled back automatically.`
        : this.isAtomic()
        ? 'The whole file is imported now, or nothing is if any row fails. Once imported, the changes stay: they are not undone automatically.'
        : 'Valid rows are created or updated now. The changes are not rolled back automatically.',
      confirmLabel: 'Commit import',
      tone: 'danger',
    });
    if (!ok) return;
    this.committing.set(true);
    this.commitError.set(null);
    this.bulkService.commit(key, file, this.optionValues(), this.targetBranch()).subscribe({
      next: (rep) => {
        this.report.set(rep);
        this.committing.set(false);
        this.committed.set(true);
        // Honesty over a nagging-vs-reassuring choice: a commit with failed rows must NOT read as an
        // unqualified success (persona-reported "can't trust it") — only an error-free commit gets
        // the green success toast; any errors surface as an acknowledged error toast stating the
        // failure count, even though the clean rows above it did commit.
        if (rep.errors > 0 && rep.atomic) {
          this.alerts.error('Nothing was imported', `${rep.errors} problem(s) found — see the table. Fix them and upload again.`);
        } else if (rep.errors > 0) {
          this.alerts.error(
            'Import completed with errors',
            `Imported ${rep.created + rep.updated}, ${rep.errors} failed — see the table.`,
          );
        } else {
          this.alerts.success('Import completed', `Created ${rep.created}, updated ${rep.updated}.`);
        }
      },
      error: (err) => {
        this.committing.set(false);
        this.commitError.set(this.messageFrom(err, 'Could not commit the import.'));
      },
    });
  }

  /** Clears the picked file, the report, and every per-file error/flag — used on entity change and
   * by the "Import another file" action after a successful commit. */
  resetFileState(): void {
    this.selectedFile.set(null);
    this.report.set(null);
    this.validateError.set(null);
    this.commitError.set(null);
    this.committed.set(false);
    this.wrongEntityFile.set(null);
    const input = this.fileInputEl()?.nativeElement;
    if (input) input.value = '';
  }

  // ── Display helpers ────────────────────────────────────────────────────────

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
