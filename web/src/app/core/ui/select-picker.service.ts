import { DOCUMENT } from '@angular/common';
import { Injectable, OnDestroy, inject } from '@angular/core';

/**
 * At or above this many options the picker shows a filter box. 1 = always, like Select2 (owner,
 * 2026-12-02: "dropdowns should filter, like select2").
 */
export const FILTER_THRESHOLD = 1;

/** A select opts out of the picker with this attribute (on itself or an ancestor). */
const OPT_OUT = '[data-native-select]';

interface Entry {
  readonly option: HTMLOptionElement | null; // null for a group header
  readonly label: string;
  readonly li: HTMLLIElement;
}

let uid = 0;

/**
 * App-wide dropdown picker (owner, 2026-12-02: "dropdowns should have a rounded look and filter
 * capability, to avoid scrolling to find an item").
 *
 * Every single-choice `select.form-select` keeps being the real form control — Angular's
 * ngModel / formControl bindings, validation, `disabled`, and every spec that sets `.value` keep
 * working untouched. This service only replaces the browser's square OS list: on click (or
 * Alt+↓ / Enter / Space / F4) it opens a rounded panel listing the select's options, with a filter
 * box once there are {@link FILTER_THRESHOLD}+ of them. Choosing an option sets `select.value` and
 * fires `input` + `change`, exactly like a native pick, so the binding updates normally.
 *
 * One root-level service rather than a directive threaded through ~200 standalone components'
 * `imports` (same reasoning as ScrollableRegionService). Touch devices keep the native picker,
 * which is the better control there. A select can opt out with `data-native-select`.
 */
@Injectable({ providedIn: 'root' })
export class SelectPickerService implements OnDestroy {
  private readonly doc = inject(DOCUMENT);
  private started = false;

  private target: HTMLSelectElement | null = null;
  private panel: HTMLDivElement | null = null;
  private search: HTMLInputElement | null = null;
  private list: HTMLUListElement | null = null;
  private entries: Entry[] = [];
  private visible: Entry[] = [];
  private active = -1;

  /** Begins intercepting selects. Idempotent; a no-op on touch-first devices. */
  start(): void {
    if (this.started) return;
    const win = this.doc.defaultView;
    if (!win || win.matchMedia?.('(pointer: coarse)').matches) return;
    this.started = true;
    this.doc.addEventListener('mousedown', this.onMouseDown, true);
    this.doc.addEventListener('keydown', this.onKeyDown, true);
    this.doc.addEventListener('scroll', this.onScroll, true);
    win.addEventListener('resize', this.onResize);
  }

  ngOnDestroy(): void {
    this.close(false);
    if (!this.started) return;
    this.doc.removeEventListener('mousedown', this.onMouseDown, true);
    this.doc.removeEventListener('keydown', this.onKeyDown, true);
    this.doc.removeEventListener('scroll', this.onScroll, true);
    this.doc.defaultView?.removeEventListener('resize', this.onResize);
    this.started = false;
  }

  /** True while the picker panel is open (exposed for specs). */
  get isOpen(): boolean {
    return this.panel !== null;
  }

  // ── event handlers ───────────────────────────────────────────────────────────────────────

  private readonly onMouseDown = (e: MouseEvent): void => {
    const t = e.target as Node | null;
    if (this.panel && t && this.panel.contains(t)) return;
    const wasOpenOn = this.target;
    if (this.panel) this.close(false);
    if (e.button !== 0 || !this.isPickable(t)) return;
    e.preventDefault(); // stop the native list
    t.focus();
    if (wasOpenOn !== t) this.open(t); // a second click on the same select just closes it
  };

  private readonly onKeyDown = (e: KeyboardEvent): void => {
    if (this.panel) return; // the panel's own handler is in charge
    const t = e.target as Node | null;
    if (!this.isPickable(t)) return;
    const opens =
      (e.key === 'ArrowDown' && e.altKey) || e.key === 'Enter' || e.key === ' ' || e.key === 'F4';
    // Select2-style type-to-search: a printable key on the focused select opens the picker and
    // becomes the start of the filter.
    const typed = e.key.length === 1 && e.key !== ' ' && !e.ctrlKey && !e.metaKey && !e.altKey;
    if (opens || typed) {
      e.preventDefault();
      this.open(t, typed ? e.key : '');
    }
  };

  private readonly onScroll = (e: Event): void => {
    if (!this.panel) return;
    const t = e.target as Node | null;
    if (t && this.panel.contains(t)) return; // scrolling the list itself
    this.close(false);
  };

  private readonly onResize = (): void => this.close(false);

  private onPanelKey(e: KeyboardEvent): void {
    switch (e.key) {
      case 'ArrowDown':
        e.preventDefault();
        this.move(1);
        break;
      case 'ArrowUp':
        e.preventDefault();
        this.move(-1);
        break;
      case 'Home':
        if (e.target === this.search) return; // caret movement in the filter box
        e.preventDefault();
        this.setActive(this.firstEnabled(0, 1));
        break;
      case 'End':
        if (e.target === this.search) return;
        e.preventDefault();
        this.setActive(this.firstEnabled(this.visible.length - 1, -1));
        break;
      case 'Enter': {
        e.preventDefault();
        const entry = this.visible[this.active];
        if (entry?.option && !entry.option.disabled) this.choose(entry.option);
        break;
      }
      case 'Escape':
        e.preventDefault();
        e.stopPropagation(); // do not also close a surrounding dialog
        this.close(true);
        break;
      case 'Tab':
        e.preventDefault();
        this.close(true);
        break;
    }
  }

  // ── open / render / choose ───────────────────────────────────────────────────────────────

  private isPickable(t: Node | null): t is HTMLSelectElement {
    return (
      t instanceof HTMLSelectElement &&
      t.classList.contains('form-select') &&
      !t.multiple &&
      !t.disabled &&
      t.size <= 1 &&
      !t.closest(OPT_OUT)
    );
  }

  private open(select: HTMLSelectElement, initialQuery = ''): void {
    this.target = select;
    const id = `erp-select-${++uid}`;
    const panel = this.doc.createElement('div');
    panel.className = 'erp-select-panel';

    const list = this.doc.createElement('ul');
    list.className = 'erp-select-panel__list';
    list.id = `${id}-list`;
    list.setAttribute('role', 'listbox');
    const name = this.labelFor(select);
    if (name) list.setAttribute('aria-label', name);

    this.entries = this.buildEntries(select, id);
    for (const entry of this.entries) list.appendChild(entry.li);

    const optionCount = this.entries.filter((x) => x.option).length;
    if (optionCount >= FILTER_THRESHOLD) {
      const search = this.doc.createElement('input');
      search.type = 'text';
      search.className = 'erp-select-panel__search';
      search.placeholder = 'Type to filter…';
      search.autocomplete = 'off';
      search.spellcheck = false;
      search.setAttribute('role', 'combobox');
      search.setAttribute('aria-expanded', 'true');
      search.setAttribute('aria-controls', list.id);
      search.setAttribute('aria-autocomplete', 'list');
      if (name) search.setAttribute('aria-label', `Filter ${name}`);
      search.addEventListener('input', () => this.applyFilter(search.value));
      panel.appendChild(search);
      this.search = search;
    } else {
      list.tabIndex = -1;
    }
    panel.appendChild(list);

    const empty = this.doc.createElement('div');
    empty.className = 'erp-select-panel__empty';
    empty.textContent = 'No matches';
    empty.hidden = true;
    panel.appendChild(empty);

    panel.addEventListener('keydown', (e) => this.onPanelKey(e));
    list.addEventListener('mousedown', (e) => e.preventDefault()); // keep focus in the filter box
    list.addEventListener('click', (e) => {
      const li = (e.target as Element).closest('li[role="option"]');
      const entry = this.entries.find((x) => x.li === li);
      if (entry?.option && !entry.option.disabled) this.choose(entry.option);
    });

    this.panel = panel;
    this.list = list;
    this.doc.body.appendChild(panel);
    if (this.search && initialQuery) this.search.value = initialQuery;
    this.applyFilter(this.search ? this.search.value : '');
    this.position();
    (this.search ?? list).focus();
    this.list.querySelector('[aria-selected="true"]')?.scrollIntoView?.({ block: 'nearest' });
  }

  private buildEntries(select: HTMLSelectElement, id: string): Entry[] {
    const out: Entry[] = [];
    let n = 0;
    const addOption = (option: HTMLOptionElement): void => {
      if (option.hidden) return;
      const li = this.doc.createElement('li');
      li.id = `${id}-opt-${n++}`;
      li.setAttribute('role', 'option');
      li.className = 'erp-select-panel__option';
      li.textContent = option.text;
      li.setAttribute('aria-selected', String(option.selected));
      if (option.selected) li.classList.add('is-selected');
      if (option.disabled) li.setAttribute('aria-disabled', 'true');
      out.push({ option, label: option.text.toLowerCase(), li });
    };
    for (const child of Array.from(select.children)) {
      if (child instanceof HTMLOptGroupElement) {
        const li = this.doc.createElement('li');
        li.setAttribute('role', 'presentation');
        li.className = 'erp-select-panel__group';
        li.textContent = child.label;
        out.push({ option: null, label: child.label.toLowerCase(), li });
        for (const o of Array.from(child.children)) {
          if (o instanceof HTMLOptionElement) addOption(o);
        }
      } else if (child instanceof HTMLOptionElement) {
        addOption(child);
      }
    }
    return out;
  }

  /** Every word typed must appear in the option text (any order, any case). */
  private applyFilter(query: string): void {
    const words = query.toLowerCase().split(/\s+/).filter(Boolean);
    const matches = (e: Entry) => words.every((w) => e.label.includes(w));
    this.visible = [];
    let currentGroup: Entry | null = null;
    let groupHasHit = false;
    const groups: { header: Entry; hit: boolean }[] = [];
    for (const entry of this.entries) {
      if (!entry.option) {
        currentGroup = entry;
        groupHasHit = false;
        groups.push({ header: entry, hit: false });
        continue;
      }
      const show = words.length === 0 || matches(entry);
      entry.li.hidden = !show;
      if (show) {
        this.visible.push(entry);
        if (currentGroup && !groupHasHit) {
          groupHasHit = true;
          groups[groups.length - 1].hit = true;
        }
      }
    }
    for (const g of groups) g.header.li.hidden = !g.hit;

    const empty = this.panel?.querySelector<HTMLElement>('.erp-select-panel__empty');
    if (empty) empty.hidden = this.visible.length > 0;

    const selected = this.visible.findIndex((e) => e.option?.selected);
    this.setActive(words.length === 0 && selected >= 0 ? selected : this.firstEnabled(0, 1));
  }

  private firstEnabled(from: number, step: 1 | -1): number {
    for (let i = from; i >= 0 && i < this.visible.length; i += step) {
      if (!this.visible[i].option?.disabled) return i;
    }
    return -1;
  }

  private move(step: 1 | -1): void {
    if (this.visible.length === 0) return;
    const start = this.active < 0 ? (step === 1 ? 0 : this.visible.length - 1) : this.active + step;
    const next = this.firstEnabled(Math.max(0, Math.min(this.visible.length - 1, start)), step);
    if (next >= 0) this.setActive(next);
  }

  private setActive(index: number): void {
    this.entries.forEach((e) => e.li.classList.remove('is-active'));
    this.active = index;
    const focusOwner = this.search ?? this.list;
    const entry = index >= 0 ? this.visible[index] : undefined;
    if (!entry) {
      focusOwner?.removeAttribute('aria-activedescendant');
      return;
    }
    entry.li.classList.add('is-active');
    focusOwner?.setAttribute('aria-activedescendant', entry.li.id);
    entry.li.scrollIntoView?.({ block: 'nearest' });
  }

  private choose(option: HTMLOptionElement): void {
    const select = this.target;
    if (!select) return;
    if (select.value !== option.value || !option.selected) {
      option.selected = true;
      select.dispatchEvent(new Event('input', { bubbles: true }));
      select.dispatchEvent(new Event('change', { bubbles: true }));
    }
    this.close(true);
  }

  private position(): void {
    if (!this.panel || !this.target) return;
    const win = this.doc.defaultView;
    const rect = this.target.getBoundingClientRect();
    const viewportH = win?.innerHeight ?? 800;
    const viewportW = win?.innerWidth ?? 1200;
    const below = viewportH - rect.bottom;
    const above = rect.top;
    const style = this.panel.style;
    // At least as wide as the select; wider (up to 520px) when option names are long.
    style.minWidth = `${Math.max(rect.width, 220)}px`;
    style.maxWidth = `${Math.min(520, viewportW - 16)}px`;
    const width = Math.max(this.panel.offsetWidth, rect.width, 220);
    style.left = `${Math.max(8, Math.min(rect.left, viewportW - width - 8))}px`;
    if (below < 280 && above > below) {
      style.bottom = `${viewportH - rect.top + 4}px`;
      style.maxHeight = `${Math.min(380, above - 12)}px`;
    } else {
      style.top = `${rect.bottom + 4}px`;
      style.maxHeight = `${Math.min(380, below - 12)}px`;
    }
  }

  private labelFor(select: HTMLSelectElement): string {
    const aria = select.getAttribute('aria-label');
    if (aria) return aria;
    const label = select.labels?.[0]?.textContent?.trim();
    return label ?? '';
  }

  private close(refocus: boolean): void {
    const select = this.target;
    this.panel?.remove();
    this.panel = null;
    this.search = null;
    this.list = null;
    this.entries = [];
    this.visible = [];
    this.active = -1;
    this.target = null;
    if (refocus && select && this.doc.contains(select)) select.focus();
  }
}
