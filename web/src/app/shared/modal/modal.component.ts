import {
  AfterViewInit,
  Component,
  DOCUMENT,
  ElementRef,
  OnDestroy,
  inject,
  input,
  output,
  viewChild,
} from '@angular/core';

/** Elements Tab can land on inside the dialog. */
const FOCUSABLE =
  'a[href], button:not([disabled]), input:not([disabled]):not([type="hidden"]), ' +
  'select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

/** Fields the dialog puts the cursor in when it opens (the close button is not one). */
const FIRST_FIELD = 'input:not([disabled]):not([type="hidden"]), select:not([disabled]), textarea:not([disabled])';

/**
 * A pop-up dialog for create / edit forms (owner, 2026-12-02: "create and update forms should be
 * pop-ups, not inline" — the Pharmacy Core look).
 *
 * The parent decides whether it is open by rendering it or not:
 *
 *   @if (showCreateForm()) {
 *     <app-modal title="New customer" [busy]="saving()" (closed)="toggleCreateForm()">
 *       <form (ngSubmit)="create()"> …fields… <div class="app-modal__actions">…buttons…</div></form>
 *     </app-modal>
 *   }
 *
 * The projected content stays where it is in the component tree (it is only positioned over the
 * page), so a screen's form logic and its specs keep working unchanged.
 *
 * Behaviour: Esc and the × button ask to close (`closed`); a click on the backdrop does NOT, so a
 * stray click cannot throw away a half-filled form. While `busy` (saving) nothing closes it. Focus
 * moves to the first field on open, Tab stays inside, and focus returns to the opener on close.
 */
@Component({
  selector: 'app-modal',
  template: `
    <div class="app-modal__backdrop">
      <div #dialog class="app-modal__dialog" [class]="'app-modal__dialog app-modal__dialog--' + size()"
           role="dialog" aria-modal="true" [attr.aria-labelledby]="titleId" tabindex="-1"
           (keydown)="onKeydown($event)">
        <header class="app-modal__head">
          <h2 class="app-modal__title" [id]="titleId">{{ title() }}</h2>
          <button type="button" class="app-modal__close" aria-label="Close" [disabled]="busy()"
                  (click)="requestClose()">
            <i class="bi bi-x-lg" aria-hidden="true"></i>
          </button>
        </header>
        <div class="app-modal__body">
          <ng-content />
        </div>
      </div>
    </div>
  `,
})
export class ModalComponent implements AfterViewInit, OnDestroy {
  private static counter = 0;
  private static openCount = 0;

  /** The dialog's heading — also its accessible name. */
  readonly title = input.required<string>();
  /** sm 440px · md 640px · lg 880px (default) · xl 1140px; all shrink to the screen. */
  readonly size = input<'sm' | 'md' | 'lg' | 'xl'>('lg');
  /** While true (e.g. saving), Esc and × do nothing. */
  readonly busy = input(false);
  /** The user asked to close (Esc or ×). The parent hides the dialog. */
  readonly closed = output<void>();

  readonly titleId = `app-modal-title-${++ModalComponent.counter}`;

  private readonly doc = inject(DOCUMENT);
  private readonly dialog = viewChild.required<ElementRef<HTMLElement>>('dialog');
  private opener: HTMLElement | null = null;

  ngAfterViewInit(): void {
    this.opener = this.doc.activeElement instanceof HTMLElement ? this.doc.activeElement : null;
    ModalComponent.openCount++;
    this.doc.body.classList.add('app-modal-open');
    // After the projected form has rendered: the first field, else the dialog itself.
    setTimeout(() => {
      const el = this.dialog().nativeElement;
      const first = el.querySelector<HTMLElement>(FIRST_FIELD);
      (first ?? el).focus();
    });
  }

  ngOnDestroy(): void {
    ModalComponent.openCount = Math.max(0, ModalComponent.openCount - 1);
    if (ModalComponent.openCount === 0) {
      this.doc.body.classList.remove('app-modal-open');
    }
    if (this.opener && this.doc.contains(this.opener)) {
      this.opener.focus();
    }
  }

  requestClose(): void {
    if (!this.busy()) {
      this.closed.emit();
    }
  }

  onKeydown(event: KeyboardEvent): void {
    if (event.key === 'Escape') {
      event.stopPropagation();
      this.requestClose();
      return;
    }
    if (event.key !== 'Tab') {
      return;
    }
    const items = Array.from(this.dialog().nativeElement.querySelectorAll<HTMLElement>(FOCUSABLE));
    if (items.length === 0) {
      event.preventDefault();
      return;
    }
    const first = items[0];
    const last = items[items.length - 1];
    const active = this.doc.activeElement;
    if (event.shiftKey && (active === first || active === this.dialog().nativeElement)) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && active === last) {
      event.preventDefault();
      first.focus();
    }
  }
}
