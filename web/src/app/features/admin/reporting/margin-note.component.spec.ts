import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SessionStore } from '../../../core/auth/session.store';
import { MarginBasisComponent, MarginNoteComponent } from './margin-note.component';

describe('negative margins (issue #598)', () => {
  function basis(rows: { marginNote?: any }[], allowed = true): HTMLElement {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: SessionStore, useValue: { hasPermission: () => allowed } }],
    });
    const f = TestBed.createComponent(MarginBasisComponent);
    f.componentRef.setInput('rows', rows);
    f.detectChanges();
    return f.nativeElement;
  }

  it('always says how the margin is worked out, and nothing more when none is negative', () => {
    const el = basis([{ marginNote: null }, {}]);
    expect(el.textContent).toContain('Margin = sales without VAT, less cost.');
    expect(el.querySelector('.alert')).toBeNull();
  });

  it('counts the reasons and links to the Set-up check', () => {
    const el = basis([
      { marginNote: 'COST_MAY_INCLUDE_VAT' }, { marginNote: 'COST_MAY_INCLUDE_VAT' }, { marginNote: 'GIVEN_FREE' },
    ]);
    expect(el.textContent).toContain('given free (1 item), cost may include VAT (2 items)');
    expect(el.textContent).toContain('Type costs without VAT');
    expect(el.querySelector('a')?.getAttribute('href')).toBe('/admin/setup-check');
  });

  it('leaves the link out for someone who cannot open that page', () => {
    expect(basis([{ marginNote: 'BELOW_COST' }], false).querySelector('a')).toBeNull();
  });

  it('names the reason beside the figure', () => {
    const f = TestBed.createComponent(MarginNoteComponent);
    f.componentRef.setInput('note', 'COST_MAY_INCLUDE_VAT');
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('cost may include VAT');
  });
});
