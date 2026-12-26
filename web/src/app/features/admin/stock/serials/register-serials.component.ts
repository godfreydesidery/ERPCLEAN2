import { HttpErrorResponse } from '@angular/common/http';
import { DecimalPipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable, map, switchMap } from 'rxjs';
import { SessionStore } from '../../../../core/auth/session.store';
import { AlertService } from '../../../../core/feedback/alert.service';
import {
  SerialNumbersComponent,
  parseSerials,
} from '../../../../shared/serial-numbers/serial-numbers.component';
import { UidOption, UidPickerComponent } from '../../../../shared/uid-picker/uid-picker.component';
import { CompanyService } from '../../company/company.service';
import { OrganisationService } from '../../organisation/organisation.service';
import { ProductService } from '../../products/product.service';
import { StockLocationDto } from '../locations/stock-location.model';
import { StockLocationService } from '../locations/stock-location.service';
import { SerialStockStatusDto } from './stock-serial.model';
import { StockSerialService } from './stock-serial.service';

/** The search asks for more than it shows, because tracked items are filtered out of the page here. */
const SEARCH_SIZE = 100;

/**
 * Gives IMEI / serial numbers to units already on the shelf (ADR-0078), for example after switching
 * tracking on for an item that has stock, and takes numbers off file whose units are gone. Works on
 * one location of the active branch and never beyond its stock; quantities are never changed here.
 * Route: /admin/stock/serials/register. Gate: STOCK.ADJUST, as the endpoint.
 */
@Component({
  selector: 'app-register-serials',
  imports: [FormsModule, RouterLink, DecimalPipe, UidPickerComponent, SerialNumbersComponent],
  templateUrl: './register-serials.component.html',
})
export class RegisterSerialsComponent {
  private readonly serials = inject(StockSerialService);
  private readonly products = inject(ProductService);
  private readonly companies = inject(CompanyService);
  private readonly organisation = inject(OrganisationService);
  private readonly alerts = inject(AlertService);
  private readonly session = inject(SessionStore);
  private readonly stockLocations = inject(StockLocationService);

  /** The branch's locations; empty (the default is used) when there is one, or none may be listed. */
  readonly locations = signal<readonly StockLocationDto[]>([]);
  readonly locationUid = signal('');
  readonly goneText = signal('');
  readonly goneReason = signal('');

  readonly options = signal<UidOption[]>([]);
  readonly productUid = signal('');
  readonly status = signal<SerialStockStatusDto | null>(null);
  readonly text = signal('');
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  private readonly companyId$ = this.organisation.current().pipe(
    switchMap((org) => this.companies.list(org.uid)),
    map((list) => list[0]?.id ?? ''),
  );

  constructor() {
    this.loadLocations();
    this.searchTracked('').subscribe({
      next: (rows) => this.options.set([...rows]),
      error: () => this.error.set('Could not load products. Please try again.'),
    });
  }

  private loadLocations(): void {
    const branchUid = this.session.activeBranchUid();
    // The endpoint's own permission: asking without it would only raise an error.
    if (!branchUid || !this.session.hasPermission('STOCK.LOCATION.VIEW')) return;
    this.stockLocations.activeForBranch(branchUid).subscribe({
      next: (all) => {
        // Goods on their way are not on any shelf.
        const shelves = all.filter((l) => l.isDefault || !l.code.toUpperCase().startsWith('TRANSIT-'));
        if (shelves.length < 2) return;
        this.locations.set(shelves);
        this.locationUid.set((shelves.find((l) => l.isDefault) ?? shelves[0]).uid);
      },
      error: () => this.locations.set([]),
    });
  }

  onLocation(uid: string): void {
    this.locationUid.set(uid);
    this.onProduct(this.productUid());
  }

  /** Only items tracked by serial number can be registered. */
  readonly searchTracked = (q: string): Observable<readonly UidOption[]> =>
    this.companyId$.pipe(
      switchMap((companyId) => this.products.list(companyId, q, 0, SEARCH_SIZE)),
      map(({ rows }) => rows
        .filter((p) => p.serialTracked && p.status !== 'ARCHIVED')
        .map((p) => ({ uid: p.uid, label: p.name, hint: p.code }))),
    );

  onProduct(uid: string): void {
    this.productUid.set(uid);
    this.status.set(null);
    this.text.set('');
    this.goneText.set('');
    this.goneReason.set('');
    this.error.set(null);
    if (!uid) return;
    this.serials.stockStatus(uid, this.locationUid()).subscribe({
      next: (s) => this.status.set(s),
      error: (err: unknown) => this.error.set(this.messageFrom(err, 'Could not load this item\'s stock.')),
    });
  }

  save(): void {
    if (this.saving()) return;
    const numbers = parseSerials(this.text());
    if (numbers.length === 0) { this.error.set('Enter at least one number.'); return; }
    this.saving.set(true);
    this.error.set(null);
    this.serials.register(this.productUid(), numbers, this.locationUid()).subscribe({
      next: (s) => {
        this.status.set(s);
        this.text.set('');
        this.saving.set(false);
        this.alerts.success(numbers.length === 1 ? '1 number registered' : `${numbers.length} numbers registered`);
      },
      error: (err: unknown) => {
        this.error.set(this.messageFrom(err, 'Could not register the numbers.'));
        this.saving.set(false);
      },
    });
  }

  /** Takes the numbers of units that are no longer here off file. */
  retire(): void {
    if (this.saving()) return;
    const numbers = parseSerials(this.goneText());
    const reason = this.goneReason().trim();
    if (numbers.length === 0) { this.error.set('Enter at least one number to remove.'); return; }
    if (reason.length < 3) { this.error.set('Enter the reason for removing the numbers.'); return; }
    this.saving.set(true);
    this.error.set(null);
    this.serials.retire(this.productUid(), numbers, reason, this.locationUid()).subscribe({
      next: (s) => {
        this.status.set(s);
        this.goneText.set('');
        this.goneReason.set('');
        this.saving.set(false);
        this.alerts.success(numbers.length === 1 ? '1 number removed' : `${numbers.length} numbers removed`);
      },
      error: (err: unknown) => {
        this.error.set(this.messageFrom(err, 'Could not remove the numbers.'));
        this.saving.set(false);
      },
    });
  }

  private messageFrom(err: unknown, fallback: string): string {
    const errors = err instanceof HttpErrorResponse
      ? (err.error as { errors?: string[] } | null)?.errors : undefined;
    return errors?.[0] ?? fallback;
  }
}
