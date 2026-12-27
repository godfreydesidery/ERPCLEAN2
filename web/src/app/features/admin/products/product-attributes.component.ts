import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable, switchMap } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { AlertService } from '../../../core/feedback/alert.service';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { CompanyService } from '../company/company.service';
import { Company } from '../models/company.model';
import { OrganisationService } from '../organisation/organisation.service';
import { AttributeValue, ProductAttribute, ProductVariantService, VariantStatus, reasonFrom } from './product-variant.service';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';

/** What products vary by (Colour, Storage) and the choices for each (#489). */
@Component({
  selector: 'app-product-attributes',
  imports: [RequiredFieldsDirective, FormsModule, RouterLink, ModalComponent],
  templateUrl: './product-attributes.component.html',
})
export class ProductAttributesComponent {
  private readonly service = inject(ProductVariantService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly alerts = inject(AlertService);
  private readonly session = inject(SessionStore);

  readonly canManage = computed(() => this.session.hasPermission('PRODUCT.MANAGE'));
  readonly companies = signal<Company[]>([]);
  readonly companyId = signal('');
  readonly state = signal<'loading' | 'idle' | 'error'>('loading');
  readonly rows = signal<ProductAttribute[]>([]);

  readonly creating = signal(false);
  readonly newName = signal('');
  readonly newValues = signal('');
  /** The attribute open for changes; replaced by the server's answer after each one. */
  readonly editing = signal<ProductAttribute | null>(null);
  readonly editName = signal('');
  readonly addedValue = signal('');
  readonly busy = signal(false);
  readonly problem = signal('');

  constructor() {
    this.loadCompanies();
  }

  private loadCompanies(): void {
    this.organisationService.current().pipe(switchMap((org) => this.companyService.list(org.uid))).subscribe({
      next: (list) => {
        this.companies.set(list);
        if (list.length > 0) this.pickCompany(list[0].id);
        else this.state.set('idle');
      },
      error: () => this.state.set('error'),
    });
  }

  pickCompany(id: string): void {
    this.companyId.set(id);
    this.state.set('loading');
    this.service.listAttributes(id).subscribe({
      next: (rows) => {
        this.rows.set(rows);
        this.state.set('idle');
      },
      error: () => this.state.set('error'),
    });
  }

  activeValues(a: ProductAttribute): string {
    return a.values.filter((v) => v.status === 'ACTIVE').map((v) => v.value).join(', ') || 'No values yet';
  }

  startCreate(): void {
    this.newName.set('');
    this.newValues.set('');
    this.problem.set('');
    this.creating.set(true);
  }

  create(): void {
    const company = this.companies().find((c) => c.id === this.companyId());
    const name = this.newName().trim();
    if (!company || !name) {
      this.problem.set('Enter a name.');
      return;
    }
    const values = this.newValues().split(',').map((v) => v.trim()).filter(Boolean);
    this.run(this.service.createAttribute(company.uid, name, values), () => {
      this.creating.set(false);
      this.alerts.success('Attribute added', name);
    });
  }

  startEdit(a: ProductAttribute): void {
    this.problem.set('');
    this.addedValue.set('');
    this.editName.set(a.name);
    this.editing.set(a);
  }

  saveName(a: ProductAttribute, status: VariantStatus = a.status): void {
    const name = this.editName().trim();
    if (!name) {
      this.problem.set('Enter a name.');
      return;
    }
    this.run(this.service.updateAttribute(a.uid, name, status));
  }

  addValue(a: ProductAttribute): void {
    const value = this.addedValue().trim();
    if (!value) return;
    this.run(this.service.addValue(a.uid, value), () => this.addedValue.set(''));
  }

  saveValue(v: AttributeValue, value: string, status: VariantStatus = v.status): void {
    if (!value.trim() || (value.trim() === v.value && status === v.status)) return;
    this.run(this.service.updateValue(v.uid, value.trim(), status));
  }

  private run(call: Observable<ProductAttribute>, done?: () => void): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.problem.set('');
    call.subscribe({
      next: (saved) => {
        this.busy.set(false);
        this.rows.update((rows) => [...rows.filter((r) => r.uid !== saved.uid), saved]
          .sort((x, y) => x.name.localeCompare(y.name)));
        if (this.editing()) this.editing.set(saved);
        done?.();
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.problem.set(reasonFrom(err, 'Could not save. Please try again.'));
      },
    });
  }
}
