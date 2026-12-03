import { Component, OnDestroy, OnInit, inject } from '@angular/core';
import { ModalComponent } from '../../shared/modal/modal.component';
import { ConfirmService } from './confirm.service';

/**
 * Renders the pending {@link ConfirmService} question as a small pop-up dialog (mounted once in
 * the shell). Esc and × answer "no"; nothing happens until the user picks a button.
 */
@Component({
  selector: 'app-confirm-host',
  imports: [ModalComponent],
  template: `
    @if (confirmService.current(); as c) {
      <app-modal [title]="c.title" size="sm" (closed)="confirmService.answer(false)">
        <div data-testid="confirm-dialog">
          @if (c.message) {
            <p class="confirm-host__message mb-0">{{ c.message }}</p>
          }
          <div class="app-modal__actions">
            <button type="button" class="btn btn-outline-secondary" data-testid="confirm-cancel"
                    (click)="confirmService.answer(false)">{{ c.cancelLabel ?? 'Cancel' }}</button>
            <button type="button" class="btn" data-testid="confirm-ok"
                    [class.btn-danger]="c.tone === 'danger'" [class.btn-primary]="c.tone !== 'danger'"
                    (click)="confirmService.answer(true)">{{ c.confirmLabel ?? 'Confirm' }}</button>
          </div>
        </div>
      </app-modal>
    }
  `,
  styles: [
    `
      .confirm-host__message {
        color: var(--erp-text-2);
        line-height: 1.5;
      }
    `,
  ],
})
export class ConfirmHostComponent implements OnInit, OnDestroy {
  protected readonly confirmService = inject(ConfirmService);
  private unregister: (() => void) | null = null;

  ngOnInit(): void {
    this.unregister = this.confirmService.registerHost();
  }

  ngOnDestroy(): void {
    this.unregister?.();
    this.confirmService.answer(false);
  }
}
