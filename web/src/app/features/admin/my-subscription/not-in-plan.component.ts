import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';
import { LockedModuleDto } from '../platform/subscription.model';
import { MySubscriptionService } from './my-subscription.service';
import { UPGRADE_SENT_MESSAGE, upgradeErrorMessage } from './upgrade-request';

/**
 * Where a permission guard sends a user whose missing permission belongs to a module outside the
 * tenant's plan (ADR-0075): "<module> is not part of your <plan> plan". The module comes in as the
 * `module` query param (bound through withComponentInputBinding) and is looked up in the session's
 * locked modules. COMPANY.MANAGE holders can request the upgrade here.
 */
@Component({
  selector: 'app-not-in-plan',
  imports: [RouterLink],
  template: `
    <section class="admin-page">
      <header class="page-head"><h1 class="h4 mb-1">Not in your plan</h1></header>
      <div class="erp-card">
        <div class="erp-card__body">
          @if (locked(); as m) {
            <p data-testid="not-in-plan-text">
              {{ m.name }} is not part of your {{ planName() }} plan. It is available on {{ m.availableOn }}.
            </p>
            @if (canRequest()) {
              @if (sent()) {
                <p role="status" data-testid="not-in-plan-sent">{{ sentMessage }}</p>
              } @else {
                @if (error(); as msg) { <p class="text-danger" role="alert">{{ msg }}</p> }
                <button type="button" class="btn btn-primary" [disabled]="sending()" (click)="request(m)">
                  Request upgrade
                </button>
              }
            } @else {
              <p class="text-muted" data-testid="not-in-plan-ask">Ask your administrator to request it.</p>
            }
          } @else {
            <p data-testid="not-in-plan-text">This feature is not part of your plan.</p>
          }
          <p class="mt-3 mb-0"><a routerLink="/admin/home">Back to home</a></p>
        </div>
      </div>
    </section>
  `,
})
export class NotInPlanComponent {
  private readonly session = inject(SessionStore);
  private readonly service = inject(MySubscriptionService);

  /** The locked module's code (`?module=`). */
  readonly module = input<string>();

  readonly sentMessage = UPGRADE_SENT_MESSAGE;
  readonly sending = signal(false);
  readonly sent = signal(false);
  readonly error = signal<string | null>(null);

  readonly locked = computed<LockedModuleDto | null>(
    () => this.session.subscription()?.lockedModules?.find((m) => m.code === this.module()) ?? null,
  );
  readonly planName = computed(() => this.session.subscription()?.planName ?? 'current');
  readonly canRequest = computed(() => this.session.hasPermission('COMPANY.MANAGE'));

  request(m: LockedModuleDto): void {
    if (this.sending()) return;
    this.sending.set(true);
    this.error.set(null);
    this.service.requestUpgrade(m.code, null).subscribe({
      next: () => {
        this.sending.set(false);
        this.sent.set(true);
      },
      error: (err) => {
        this.sending.set(false);
        this.error.set(upgradeErrorMessage(err));
        if ((err as { status?: number })?.status === 409) this.sent.set(true);
      },
    });
  }
}
