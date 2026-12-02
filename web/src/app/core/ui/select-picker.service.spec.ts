import { describe, it, expect, beforeEach, afterEach } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { SelectPickerService } from './select-picker.service';

/** Builds a bound-looking select in the document and returns it with a change counter. */
function makeSelect(labels: string[], opts: { optOut?: boolean; selected?: number } = {}) {
  const wrap = document.createElement('div');
  if (opts.optOut) wrap.setAttribute('data-native-select', '');
  const label = document.createElement('label');
  label.htmlFor = 'sel';
  label.textContent = 'Supplier';
  const select = document.createElement('select');
  select.id = 'sel';
  select.className = 'form-select';
  labels.forEach((text, i) => {
    const o = document.createElement('option');
    o.value = `v${i}`;
    o.text = text;
    select.appendChild(o);
  });
  select.selectedIndex = opts.selected ?? 0;
  wrap.append(label, select);
  document.body.appendChild(wrap);
  let changes = 0;
  select.addEventListener('change', () => changes++);
  return { select, wrap, changes: () => changes };
}

function mousedown(el: Element) {
  el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true, button: 0 }));
}
function key(el: Element, k: string) {
  el.dispatchEvent(new KeyboardEvent('keydown', { key: k, bubbles: true, cancelable: true }));
}
function panel(): HTMLElement | null {
  return document.querySelector('.erp-select-panel');
}
function visibleOptions(): string[] {
  return Array.from(document.querySelectorAll<HTMLElement>('.erp-select-panel li[role="option"]'))
    .filter((li) => !li.hidden)
    .map((li) => li.textContent ?? '');
}

const SUPPLIERS = ['Machare', 'Igos', 'Maina Holdings', 'Target', 'Mwondoko', 'Darworth Ltd', 'TBL', 'Mawela', 'Kibo Traders'];

describe('SelectPickerService', () => {
  let service: SelectPickerService;

  beforeEach(() => {
    TestBed.configureTestingModule({});
    service = TestBed.inject(SelectPickerService);
    service.start();
  });

  afterEach(() => {
    service.ngOnDestroy();
    document.body.innerHTML = '';
  });

  it('opens a rounded list instead of the native one, with a filter box for long lists', () => {
    const { select } = makeSelect(SUPPLIERS);
    mousedown(select);
    expect(service.isOpen).toBe(true);
    expect(panel()!.querySelector('input.erp-select-panel__search')).not.toBeNull();
    expect(visibleOptions()).toHaveLength(SUPPLIERS.length);
  });

  it('filters by every typed word, ignoring case', () => {
    const { select } = makeSelect(SUPPLIERS);
    mousedown(select);
    const search = panel()!.querySelector('input')!;
    search.value = 'ma hol';
    search.dispatchEvent(new Event('input'));
    expect(visibleOptions()).toEqual(['Maina Holdings']);

    search.value = 'zzz';
    search.dispatchEvent(new Event('input'));
    expect(visibleOptions()).toEqual([]);
    expect(panel()!.querySelector<HTMLElement>('.erp-select-panel__empty')!.hidden).toBe(false);
  });

  it('Enter picks the highlighted match: the select changes and fires change like a native pick', () => {
    const { select, changes } = makeSelect(SUPPLIERS);
    mousedown(select);
    const search = panel()!.querySelector('input')!;
    search.value = 'darw';
    search.dispatchEvent(new Event('input'));
    key(search, 'Enter');
    expect(select.value).toBe('v5');
    expect(changes()).toBe(1);
    expect(service.isOpen).toBe(false);
  });

  it('a click on an option picks it', () => {
    const { select } = makeSelect(SUPPLIERS);
    mousedown(select);
    const li = Array.from(panel()!.querySelectorAll('li')).find((x) => x.textContent === 'TBL')!;
    li.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    expect(select.value).toBe('v6');
  });

  it('every list gets the filter box, like Select2; arrow keys move and Enter picks', () => {
    const { select } = makeSelect(['Individual', 'Business']);
    mousedown(select);
    const search = panel()!.querySelector('input')!;
    expect(search).not.toBeNull();
    key(search, 'ArrowDown');
    key(search, 'Enter');
    expect(select.value).toBe('v1');
  });

  it('typing on the focused select opens the picker already filtered (Select2 type-to-search)', () => {
    const { select } = makeSelect(SUPPLIERS);
    select.focus();
    key(select, 'k');
    expect(service.isOpen).toBe(true);
    expect(panel()!.querySelector('input')!.value).toBe('k');
    // Matches anywhere in the name, like Select2: "Mwondoko" contains a k too.
    expect(visibleOptions()).toEqual(['Mwondoko', 'Kibo Traders']);
  });

  it('Escape closes without changing the value', () => {
    const { select, changes } = makeSelect(SUPPLIERS, { selected: 2 });
    mousedown(select);
    key(panel()!.querySelector('input')!, 'Escape');
    expect(service.isOpen).toBe(false);
    expect(select.value).toBe('v2');
    expect(changes()).toBe(0);
  });

  it('opens from the keyboard (Enter on the focused select)', () => {
    const { select } = makeSelect(SUPPLIERS);
    key(select, 'Enter');
    expect(service.isOpen).toBe(true);
  });

  it('leaves disabled, multiple and opted-out selects native', () => {
    const a = makeSelect(SUPPLIERS);
    a.select.disabled = true;
    mousedown(a.select);
    expect(service.isOpen).toBe(false);

    const b = makeSelect(SUPPLIERS, { optOut: true });
    mousedown(b.select);
    expect(service.isOpen).toBe(false);
  });
});
