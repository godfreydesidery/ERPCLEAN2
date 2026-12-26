import { TestBed } from '@angular/core/testing';
import { assertA11y } from '../../../testing/a11y.helper';
import { SerialNumbersComponent, parseSerials, serialsProblem } from './serial-numbers.component';

describe('parseSerials', () => {
  it('reads one number per line, trimmed and in upper case', () => {
    expect(parseSerials(' 3560001 \r\nab-12\n\n')).toEqual(['3560001', 'AB-12']);
  });

  it('accepts commas and semicolons, and nothing at all', () => {
    expect(parseSerials('A1, A2;A3')).toEqual(['A1', 'A2', 'A3']);
    expect(parseSerials(undefined)).toEqual([]);
  });
});

describe('serialsProblem', () => {
  it('is null when every unit has its own number', () => {
    expect(serialsProblem('Phone', 2, ['A', 'B'])).toBeNull();
  });

  it('names a repeated number, a short count and a part unit', () => {
    expect(serialsProblem('Phone', 2, ['A', 'A'])).toContain('A is entered twice');
    expect(serialsProblem('Phone', 2, ['A'])).toBe('Enter 2 IMEI / serial numbers for Phone (1 entered).');
    expect(serialsProblem('Phone', 1.5, ['A'])).toContain('must be whole');
  });
});

describe('SerialNumbersComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  function make(expected: number | null) {
    const fixture = TestBed.createComponent(SerialNumbersComponent);
    fixture.componentRef.setInput('fieldId', 'f1');
    fixture.componentRef.setInput('product', 'Phone');
    fixture.componentRef.setInput('value', 'A1\nA2');
    fixture.componentRef.setInput('expected', expected);
    fixture.detectChanges();
    return fixture;
  }

  it('counts what is entered and emits typing', () => {
    const fixture = make(3);
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('2 of 3 entered');
    const typed: string[] = [];
    fixture.componentInstance.valueChange.subscribe((v) => typed.push(v));
    const area = el.querySelector('textarea')!;
    area.value = 'A1\nA2\nA3';
    area.dispatchEvent(new Event('input'));
    expect(typed).toEqual(['A1\nA2\nA3']);
  });

  it('shows a plain count when any number of units is allowed', () => {
    expect((make(null).nativeElement as HTMLElement).textContent).toContain('2 entered');
  });

  it('has no axe violations', async () => {
    await assertA11y(make(2));
  }, 20_000);
});
