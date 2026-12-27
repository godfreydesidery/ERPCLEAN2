import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { switchMap } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { ModalComponent } from '../../../shared/modal/modal.component';
import { CompanyService } from '../company/company.service';
import { Company } from '../models/company.model';
import { OrganisationService } from '../organisation/organisation.service';
import { ProductAttribute, ProductVariantService, VariantGroup, reasonFrom } from './product-variant.service';
import { RequiredFieldsDirective } from '../../../shared/required-fields/required-fields.directive';

const PAGE_SIZE = 20;
const MAX_ATTRIBUTES = 4;

/** The items sold in several colours or sizes (#489). */
@Component({
  selector: 'app-variant-groups',
  imports: [RequiredFieldsDirective, FormsModule, RouterLink, ModalComponent],
  templateUrl: './variant-groups.component.html',
})
export class VariantGroupsComponent {
  private readonly service = inject(ProductVariantService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly router = inject(Router);
  private readonly session = inject(SessionStore);

  readonly canManage = computed(() => this.session.hasPermission('PRODUCT.MANAGE'));
  readonly companies = signal<Company[]>([]);
  readonly companyId = signal('');
  readonly state = signal<'loading' | 'idle' | 'error'>('loading');
  readonly rows = signal<VariantGroup[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly pages = computed(() => Math.max(1, Math.ceil(this.total() / PAGE_SIZE)));
  readonly search = signal('');

  readonly creating = signal(false);
  readonly attributes = signal<ProductAttribute[]>([]);
  readonly name = signal('');
  /** In the order they were ticked: that is the order they take in a variant's name. */
  readonly chosen = signal<string[]>([]);
  readonly preview = computed(() => {
    const values = this.chosen().map((uid) => {
      const a = this.attributes().find((x) => x.uid === uid);
      return a?.values.find((v) => v.status === 'ACTIVE')?.value ?? a?.name;
    });
    return [this.name().trim() || 'Item', ...values].join(' ');
  });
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
    this.load(0);
  }

  load(page: number): void {
    this.state.set('loading');
    this.service.listGroups(this.companyId(), this.search(), page, PAGE_SIZE).subscribe({
      next: ({ rows, total }) => {
        this.rows.set(rows);
        this.total.set(total);
        this.page.set(page);
        this.state.set('idle');
      },
      error: () => this.state.set('error'),
    });
  }

  attributeNames(g: VariantGroup): string {
    return g.attributes.map((a) => a.name).join(', ');
  }

  startCreate(): void {
    this.name.set('');
    this.chosen.set([]);
    this.problem.set('');
    this.creating.set(true);
    this.service.listAttributes(this.companyId()).subscribe({
      next: (all) => this.attributes.set(all.filter((a) => a.status === 'ACTIVE')),
      error: (err: unknown) => this.problem.set(reasonFrom(err, 'Could not load the attributes.')),
    });
  }

  toggle(uid: string): void {
    this.chosen.update((c) => (c.includes(uid) ? c.filter((x) => x !== uid) : [...c, uid]));
  }

  create(): void {
    const company = this.companies().find((c) => c.id === this.companyId());
    if (!company || !this.name().trim()) {
      this.problem.set('Enter a name.');
      return;
    }
    if (this.chosen().length === 0 || this.chosen().length > MAX_ATTRIBUTES) {
      this.problem.set(`Tick between 1 and ${MAX_ATTRIBUTES} attributes.`);
      return;
    }
    this.busy.set(true);
    this.service.createGroup(company.uid, this.name().trim(), this.chosen()).subscribe({
      next: (g) => {
        this.busy.set(false);
        void this.router.navigate(['/admin/products/variants/uid', g.uid]);
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.problem.set(reasonFrom(err, 'Could not create the group.'));
      },
    });
  }
}
