import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { CompanyService } from '../company/company.service';
import { Company } from '../models/company.model';
import { OrganisationService } from '../organisation/organisation.service';
import { SessionStore } from '../../../core/auth/session.store';
import { SetupCheckItem, SetupCheckService } from './setup-check.service';
import { SETUP_CHECK_TEXTS } from './setup-check.texts';

/** What is still missing in the company's set-up (ADR-0094). It only reports. */
@Component({
  selector: 'app-setup-check',
  imports: [FormsModule, RouterLink],
  template: `
    <section class="admin-page">
      <header class="erp-page-head">
        <div class="erp-page-head__titles">
          <h1>Set-up Check</h1>
          <p class="subtitle">What is missing or looks wrong, and where to put it right. Nothing is changed for you.</p>
        </div>
      </header>
      @if (companies().length > 1) {
        <div class="erp-field mb-3" style="max-width:280px">
          <label for="scCompany">Company</label>
          <select id="scCompany" class="form-select" [ngModel]="companyId()" (ngModelChange)="load($event)">
            @for (c of companies(); track c.id) { <option [value]="c.id">{{ c.name }}</option> }
          </select>
        </div>
      }
      @switch (state()) {
        @case ('loading') { <p class="text-muted" aria-live="polite">Checking…</p> }
        @case ('error') { <p class="text-danger" role="alert">Could not run the check. Refresh to try again.</p> }
        @default {
          @if (openCount() === 0) {
            <div class="erp-empty" role="status">Nothing to put right.</div>
          } @else {
            <p role="status">{{ openCount() }} {{ openCount() === 1 ? 'thing' : 'things' }} to look at.</p>
          }
          @for (g of groups(); track g.area) {
            <div class="erp-card mt-3">
              <div class="erp-card__head"><h2>{{ g.area }}</h2></div>
              <ul class="list-group list-group-flush">
                @for (i of g.items; track i.code) {
                  <li class="list-group-item d-flex flex-wrap justify-content-between align-items-start gap-2">
                    <div style="flex:1 1 320px">
                      <h3 class="h6 mb-1">{{ i.title }}</h3>
                      <p class="mb-1">{{ i.found }}</p>
                      <p class="text-muted small mb-0">{{ i.why }}</p>
                    </div>
                    <a class="btn btn-sm btn-outline-primary" [routerLink]="i.route"
                       [attr.aria-label]="i.action + ': ' + i.title">{{ i.action }}</a>
                  </li>
                }
              </ul>
            </div>
          }
        }
      }
    </section>
  `,
})
export class SetupCheckComponent {
  private readonly service = inject(SetupCheckService);
  private readonly companyService = inject(CompanyService);
  private readonly organisationService = inject(OrganisationService);
  private readonly session = inject(SessionStore);

  readonly companies = signal<Company[]>([]);
  readonly companyId = signal('');
  readonly items = signal<SetupCheckItem[]>([]);
  readonly state = signal<'loading' | 'idle' | 'error'>('loading');

  /** Lines this version of the screen has words for, in the order of the texts. */
  private readonly known = computed(() =>
    Object.entries(SETUP_CHECK_TEXTS).flatMap(([code, text]) => {
      const item = this.items().find((i) => i.code === code);
      return item ? [{ ...text, code, note: item.note, found: this.foundText(item) }] : [];
    }),
  );
  readonly openCount = computed(() => this.known().filter((i) => !i.note).length);
  readonly groups = computed(() =>
    [...new Set(this.known().map((i) => i.area))]
      .map((area) => ({ area, items: this.known().filter((i) => i.area === area) })),
  );

  constructor() {
    this.organisationService.current().subscribe({
      next: (org) =>
        this.companyService.list(org.uid).subscribe({
          next: (list) => {
            this.companies.set(list);
            const active = list.find((c) => c.uid === this.session.user()?.activeCompanyUid) ?? list[0];
            if (active) this.load(active.id);
            else this.state.set('idle');
          },
          error: () => this.state.set('error'),
        }),
      error: () => this.state.set('error'),
    });
  }

  load(companyId: string): void {
    this.companyId.set(companyId);
    this.state.set('loading');
    this.service.check(companyId).subscribe({
      next: (items) => {
        this.items.set(items);
        this.state.set('idle');
      },
      error: () => this.state.set('error'),
    });
  }

  /** "Soap, Rice, Beans and 9 more". */
  private foundText(item: SetupCheckItem): string {
    const more = item.count - item.examples.length;
    return item.examples.join(', ') + (more > 0 ? ` and ${more} more` : '');
  }
}
