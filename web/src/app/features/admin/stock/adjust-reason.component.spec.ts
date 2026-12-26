import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SessionStore } from '../../../core/auth/session.store';
import { AdjustReasonComponent } from './adjust-reason.component';

function render(perms: string[]) {
  TestBed.configureTestingModule({
    imports: [AdjustReasonComponent],
    providers: [
      provideRouter([]),
      { provide: SessionStore, useValue: { hasPermission: (p: string) => perms.includes(p) } },
    ],
  });
  const fixture = TestBed.createComponent(AdjustReasonComponent);
  fixture.componentRef.setInput('fieldId', 'reason');
  fixture.componentRef.setInput('choices', ['COUNT_CORRECTION', 'OPENING_STOCK']);
  fixture.componentRef.setInput('value', '');
  fixture.detectChanges();
  return { fixture, el: fixture.nativeElement as HTMLElement };
}

describe('AdjustReasonComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('names the reasons in plain words and links to write-offs', async () => {
    const { fixture, el } = render(['STOCK.WRITEOFF.CREATE']);
    expect(el.textContent).toContain('Opening stock');
    expect(el.textContent).not.toContain('OPENING_STOCK');
    expect(el.querySelector('a')?.getAttribute('href')).toBe('/admin/stock/write-offs/create');
    await assertA11y(fixture);
  }, 15_000);

  it('gives no dead link to someone who cannot make a write-off', () => {
    const { el } = render([]);
    expect(el.querySelector('a')).toBeNull();
    expect(el.textContent).toContain('Ask someone who can make a write-off.');
  });
});
