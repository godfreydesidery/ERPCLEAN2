import { describe, it, expect, beforeEach, vi } from 'vitest';
import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ModalComponent } from './modal.component';

@Component({
  imports: [ModalComponent],
  template: `
    <button id="opener" type="button" (click)="open.set(true)">New</button>
    @if (open()) {
      <app-modal title="New customer" size="md" [busy]="busy()" (closed)="onClosed()">
        <form>
          <input id="first" name="first" />
          <button id="save" type="submit">Save</button>
        </form>
      </app-modal>
    }
  `,
})
class Host {
  readonly open = signal(false);
  readonly busy = signal(false);
  readonly closedCount = signal(0);
  onClosed(): void {
    this.closedCount.update((n) => n + 1);
    this.open.set(false);
  }
}

function dialog(el: HTMLElement): HTMLElement {
  return el.querySelector('[role="dialog"]') as HTMLElement;
}

describe('ModalComponent', () => {
  beforeEach(() => TestBed.configureTestingModule({ imports: [Host] }));

  it('renders an accessible dialog named by its title, with the form inside', () => {
    const f = TestBed.createComponent(Host);
    f.componentInstance.open.set(true);
    f.detectChanges();
    const d = dialog(f.nativeElement);
    expect(d.getAttribute('aria-modal')).toBe('true');
    const titleId = d.getAttribute('aria-labelledby')!;
    expect(f.nativeElement.querySelector('#' + titleId).textContent).toContain('New customer');
    expect(d.querySelector('#first')).not.toBeNull();
    expect(d.className).toContain('app-modal__dialog--md');
  });

  it('Esc and the × button ask to close', () => {
    const f = TestBed.createComponent(Host);
    f.componentInstance.open.set(true);
    f.detectChanges();
    dialog(f.nativeElement).dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(f.componentInstance.closedCount()).toBe(1);

    f.componentInstance.open.set(true);
    f.detectChanges();
    (f.nativeElement.querySelector('.app-modal__close') as HTMLButtonElement).click();
    expect(f.componentInstance.closedCount()).toBe(2);
  });

  it('does not close while busy', () => {
    const f = TestBed.createComponent(Host);
    f.componentInstance.open.set(true);
    f.componentInstance.busy.set(true);
    f.detectChanges();
    dialog(f.nativeElement).dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(f.componentInstance.closedCount()).toBe(0);
  });

  it('a click on the backdrop does not close it (a half-filled form is not lost)', () => {
    const f = TestBed.createComponent(Host);
    f.componentInstance.open.set(true);
    f.detectChanges();
    (f.nativeElement.querySelector('.app-modal__backdrop') as HTMLElement).click();
    expect(f.componentInstance.closedCount()).toBe(0);
  });

  it('puts the cursor in the first field and locks the page behind', async () => {
    vi.useFakeTimers();
    const f = TestBed.createComponent(Host);
    document.body.appendChild(f.nativeElement);
    f.componentInstance.open.set(true);
    f.detectChanges();
    vi.runAllTimers();
    expect(document.activeElement?.id).toBe('first');
    expect(document.body.classList.contains('app-modal-open')).toBe(true);

    f.componentInstance.open.set(false);
    f.detectChanges();
    expect(document.body.classList.contains('app-modal-open')).toBe(false);
    vi.useRealTimers();
    f.nativeElement.remove();
  });
});
