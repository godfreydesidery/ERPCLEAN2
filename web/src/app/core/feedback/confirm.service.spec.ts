import { describe, it, expect, beforeEach } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { ConfirmHostComponent } from './confirm-host.component';
import { ConfirmService } from './confirm.service';

describe('ConfirmService + ConfirmHostComponent', () => {
  let service: ConfirmService;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [ConfirmHostComponent] });
    service = TestBed.inject(ConfirmService);
  });

  function mountHost() {
    const fixture = TestBed.createComponent(ConfirmHostComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('with the host mounted, asks and resolves true on the confirm button', async () => {
    const fixture = mountHost();
    const answer = service.confirm({ title: 'Post this run?', message: 'It cannot be edited.', confirmLabel: 'Post', tone: 'danger' });
    fixture.detectChanges();

    const el: HTMLElement = fixture.nativeElement;
    expect(el.textContent).toContain('Post this run?');
    expect(el.textContent).toContain('It cannot be edited.');
    const ok = el.querySelector<HTMLButtonElement>('[data-testid="confirm-ok"]')!;
    expect(ok.textContent).toContain('Post');
    expect(ok.classList.contains('btn-danger')).toBe(true);

    ok.click();
    await expect(answer).resolves.toBe(true);
    fixture.detectChanges();
    expect(el.querySelector('[data-testid="confirm-dialog"]')).toBeNull();
  });

  it('Cancel resolves false', async () => {
    const fixture = mountHost();
    const answer = service.confirm({ title: 'Archive?' });
    fixture.detectChanges();
    fixture.nativeElement.querySelector('[data-testid="confirm-cancel"]').click();
    await expect(answer).resolves.toBe(false);
  });

  it('Esc (the dialog close) resolves false', async () => {
    const fixture = mountHost();
    const answer = service.confirm({ title: 'Disable user?' });
    fixture.detectChanges();
    const dialog = fixture.nativeElement.querySelector('[role="dialog"]') as HTMLElement;
    dialog.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    await expect(answer).resolves.toBe(false);
  });

  it('a second question answers the first with no', async () => {
    mountHost();
    const first = service.confirm({ title: 'First?' });
    service.confirm({ title: 'Second?' });
    await expect(first).resolves.toBe(false);
  });

  it('without a host (component specs), the unit-test environment answers yes', async () => {
    await expect(service.confirm({ title: 'Anything?' })).resolves.toBe(true);
  });
});
