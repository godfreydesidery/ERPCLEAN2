import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { PageMeta } from '../../../../core/api/api-response.model';
import { SessionStore } from '../../../../core/auth/session.store';
import { AlertService } from '../../../../core/feedback/alert.service';
import { ConfirmService } from '../../../../core/feedback/confirm.service';
import { todayLocal } from '../../../../shared/date.util';
import { PaginatorComponent } from '../../../../shared/paginator/paginator.component';
import { PageState, RestaurantStateComponent, failedState } from '../../restaurant/restaurant-page';
import { BatchContextService } from '../../stock/batches/batch-context.service';
import { PromotionDto } from './offer.model';
import { OfferFormComponent } from './offer-form.component';
import { sentenceOf } from './offer-text';
import { OfferService } from './offer.service';

/** Offers (ADR-0086). Gated: SALES.PRICING.RULE.VIEW; create, change and stop need `.MANAGE`. */
@Component({
  selector: 'app-offer-list',
  imports: [RouterLink, OfferFormComponent, PaginatorComponent, RestaurantStateComponent],
  template: `
    <section class="admin-page">
      <header class="erp-page-head">
        <div class="erp-page-head__titles">
          <h1>Offers</h1>
          <p class="subtitle">
            Offers work at the till only when offers are switched on for the company
            @if (canSettings) { (<a routerLink="/admin/sales-settings">Sales Settings</a>) }.
          </p>
        </div>
        @if (canManage) {
          <div class="erp-page-head__actions">
            <button type="button" class="btn btn-primary" (click)="add()" aria-haspopup="dialog" [disabled]="!companyId()">
              <i class="bi bi-plus-lg me-1" aria-hidden="true"></i>New offer
            </button>
          </div>
        }
      </header>

      <app-restaurant-state [state]="state()" what="offers" />
      @if (state() === 'idle') {
        @if (rows().length === 0) {
          <div class="erp-empty"><i class="bi bi-tag" aria-hidden="true"></i> No offers yet.</div>
        } @else {
          <div class="erp-table-wrap">
            <table class="erp-table">
              <caption class="visually-hidden">Offers</caption>
              <thead>
                <tr>
                  <th scope="col">Offer</th>
                  <th scope="col">What it does</th>
                  <th scope="col">Status</th>
                  <th scope="col" class="num">Times used</th>
                  <th scope="col"><span class="visually-hidden">Actions</span></th>
                </tr>
              </thead>
              <tbody>
                @for (o of rows(); track o.uid) {
                  <tr>
                    <td><strong>{{ o.name }}</strong><div class="small text-muted">{{ o.code }}</div></td>
                    <td style="min-width: 260px; white-space: normal">
                      {{ sentence(o) }}
                      @if (o.couponCode) { <div class="small text-muted">Needs a coupon code: not applied at the till.</div> }
                      @if (o.belowCostAllowed) { <div class="small">Allowed to sell below cost.</div> }
                    </td>
                    <td>
                      <span class="status-tag" [class.status-tag--ok]="statusOf(o) === 'Running'"
                            [class.status-tag--info]="statusOf(o) === 'Not started'"
                            [class.status-tag--neutral]="statusOf(o) === 'Ended' || statusOf(o) === 'Stopped'">
                        <span class="status-tag__dot"></span>{{ statusOf(o) }}
                      </span>
                    </td>
                    <td class="num">{{ o.timesUsed }}@if (o.usageLimit) { of {{ o.usageLimit }}}</td>
                    <td>
                      @if (canManage && o.status === 'ACTIVE') {
                        <div class="d-flex gap-1">
                          <button type="button" class="btn btn-sm btn-outline-secondary" (click)="edit(o)" [disabled]="busy()"
                                  [attr.aria-label]="'Change ' + o.name">Change</button>
                          <button type="button" class="btn btn-sm btn-outline-danger" (click)="stop(o)" [disabled]="busy()"
                                  [attr.aria-label]="'Stop ' + o.name">Stop</button>
                        </div>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <app-paginator [meta]="meta()" label="Offers" (pageChange)="load($event)" />
        }
      }

      @if (formOpen()) {
        <app-offer-form [companyId]="companyId()" [companyUid]="companyUid()" [existing]="editing()"
                        (saved)="onSaved()" (closed)="formOpen.set(false)" />
      }
    </section>
  `,
})
export class OfferListComponent {
  private readonly offers = inject(OfferService);
  private readonly alerts = inject(AlertService);
  private readonly confirmDialog = inject(ConfirmService);
  private readonly session = inject(SessionStore);

  readonly canManage = this.session.hasPermission('SALES.PRICING.RULE.MANAGE');
  readonly canSettings = this.session.hasPermission('SALES.SETTINGS.MANAGE');

  readonly companyId = signal('');
  readonly companyUid = signal('');
  readonly state = signal<PageState>('loading');
  readonly rows = signal<PromotionDto[]>([]);
  readonly meta = signal<PageMeta | null>(null);
  readonly formOpen = signal(false);
  readonly editing = signal<PromotionDto | null>(null);
  readonly busy = signal(false);

  constructor() {
    inject(BatchContextService)
      .company()
      .subscribe({
        next: (company) => {
          if (!company) {
            this.state.set('error');
            return;
          }
          this.companyId.set(company.id);
          this.companyUid.set(company.uid);
          this.load(0);
        },
        error: (err: unknown) => this.state.set(failedState(err)),
      });
  }

  load(page: number): void {
    this.state.set('loading');
    this.offers.list(this.companyId(), page).subscribe({
      next: ({ rows, meta }) => {
        this.rows.set(rows);
        this.meta.set(meta);
        this.state.set('idle');
      },
      error: (err: unknown) => this.state.set(failedState(err)),
    });
  }

  sentence(o: PromotionDto): string {
    return sentenceOf(o);
  }

  statusOf(o: PromotionDto): 'Running' | 'Not started' | 'Ended' | 'Stopped' {
    if (o.status !== 'ACTIVE') return 'Stopped';
    const today = todayLocal();
    if (o.effectiveFrom > today) return 'Not started';
    return o.effectiveTo < today ? 'Ended' : 'Running';
  }

  add(): void {
    this.editing.set(null);
    this.formOpen.set(true);
  }

  /** The list row is read again: only the single offer carries all its fields. */
  edit(o: PromotionDto): void {
    this.busy.set(true);
    this.offers.get(o.uid).subscribe({
      next: (full) => {
        this.busy.set(false);
        this.editing.set(full);
        this.formOpen.set(true);
      },
      error: () => this.busy.set(false),
    });
  }

  onSaved(): void {
    this.formOpen.set(false);
    this.alerts.success('Offer saved');
    this.load(this.editing() ? (this.meta()?.page ?? 0) : 0);
  }

  async stop(o: PromotionDto): Promise<void> {
    const ok = await this.confirmDialog.confirm({
      title: `Stop “${o.name}”?`,
      message: 'New sales no longer get this offer. Sales already made are not changed. A stopped offer cannot be started again.',
      confirmLabel: 'Stop offer',
      tone: 'danger',
    });
    if (!ok || this.busy()) return;
    this.busy.set(true);
    this.offers.stop(o.uid).subscribe({
      next: () => {
        this.busy.set(false);
        this.alerts.success('Offer stopped', o.name);
        this.load(this.meta()?.page ?? 0);
      },
      error: () => this.busy.set(false),
    });
  }
}
