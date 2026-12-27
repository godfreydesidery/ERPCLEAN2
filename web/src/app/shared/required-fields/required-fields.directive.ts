import { AfterViewChecked, Directive, ElementRef, OnDestroy, OnInit, inject } from '@angular/core';

type Control = HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement;

const CONTROLS = 'input, select, textarea';

let nextId = 0;

/**
 * Missing-field messages for a create / edit form (W21):
 *
 * ```html
 * <form appRequiredFields (ngSubmit)="create()"> … <input id="name" required … /> … </form>
 * ```
 *
 * - Every `required` control gets a star on its label (unless the label already has one).
 * - When the form is submitted with required controls empty, EVERY one of them is marked and gets
 *   its own message ("Display name is required."), the first one gets the cursor, and
 *   `(ngSubmit)` does not run.
 * - The mark goes away as soon as the field is filled in.
 *
 * It reads the plain `required` attribute (or `aria-required="true"`, which `app-uid-picker` sets on
 * its search box), so put `required` only on fields the form's own save check really demands.
 * Disabled controls are skipped. Checks other than "is it filled in" stay with the form.
 */
@Directive({ selector: 'form[appRequiredFields]', standalone: true })
export class RequiredFieldsDirective implements OnInit, AfterViewChecked, OnDestroy {
  private readonly form = inject<ElementRef<HTMLFormElement>>(ElementRef).nativeElement;
  private readonly messages = new Map<Control, HTMLElement>();

  ngOnInit(): void {
    // Capture phase: runs before the (ngSubmit) listener on the same form.
    this.form.addEventListener('submit', this.onSubmit, true);
    this.form.addEventListener('input', this.onChange);
    this.form.addEventListener('change', this.onChange);
  }

  ngAfterViewChecked(): void {
    for (const c of this.requiredControls()) this.star(c);
    // A marked control that has been removed, disabled, made optional or filled in by code.
    for (const c of [...this.messages.keys()]) {
      if (!this.form.contains(c) || !this.isRequired(c) || !this.isEmpty(c)) this.unmark(c);
    }
  }

  ngOnDestroy(): void {
    this.form.removeEventListener('submit', this.onSubmit, true);
    this.form.removeEventListener('input', this.onChange);
    this.form.removeEventListener('change', this.onChange);
  }

  private readonly onSubmit = (e: Event): void => {
    const missing = this.requiredControls().filter((c) => this.isEmpty(c));
    for (const c of missing) this.mark(c);
    if (missing.length === 0) return;
    e.preventDefault();
    e.stopImmediatePropagation();
    missing[0].focus();
  };

  private readonly onChange = (e: Event): void => {
    const c = e.target as Control;
    if (this.messages.has(c) && !this.isEmpty(c)) this.unmark(c);
  };

  private requiredControls(): Control[] {
    return Array.from(this.form.querySelectorAll<Control>(CONTROLS)).filter((c) => this.isRequired(c));
  }

  private isRequired(c: Control): boolean {
    return !c.disabled && (c.required || c.getAttribute('aria-required') === 'true');
  }

  private isEmpty(c: Control): boolean {
    if (c instanceof HTMLInputElement && (c.type === 'checkbox' || c.type === 'radio')) return !c.checked;
    return c.value.trim() === '';
  }

  private label(c: Control): HTMLElement | null {
    const by = c.getAttribute('aria-labelledby');
    return c.labels?.[0] ?? (by ? this.form.ownerDocument.getElementById(by) : null);
  }

  private star(c: Control): void {
    const label = this.label(c);
    if (!label || label.textContent?.includes('*')) return;
    const star = this.form.ownerDocument.createElement('span');
    star.className = 'text-danger';
    star.setAttribute('aria-hidden', 'true');
    star.textContent = ' *';
    label.appendChild(star);
  }

  private mark(c: Control): void {
    if (this.messages.has(c)) return;
    const text = this.label(c)?.textContent || c.getAttribute('aria-label') || '';
    const name = text.replace(/\*|\(required[^)]*\)/gi, '').replace(/\s+/g, ' ').trim();
    const msg = this.form.ownerDocument.createElement('div');
    msg.id = `required-field-${++nextId}`;
    msg.className = 'invalid-feedback d-block';
    msg.textContent = name ? `${name} is required.` : 'Fill in this field.';
    (c.closest('.input-group') ?? c).insertAdjacentElement('afterend', msg);
    c.classList.add('is-invalid');
    c.setAttribute('aria-invalid', 'true');
    const described = c.getAttribute('aria-describedby');
    c.setAttribute('aria-describedby', described ? `${described} ${msg.id}` : msg.id);
    this.messages.set(c, msg);
  }

  private unmark(c: Control): void {
    const msg = this.messages.get(c);
    if (!msg) return;
    this.messages.delete(c);
    msg.remove();
    c.classList.remove('is-invalid');
    c.removeAttribute('aria-invalid');
    const rest = (c.getAttribute('aria-describedby') ?? '').split(' ').filter((id) => id && id !== msg.id);
    if (rest.length) c.setAttribute('aria-describedby', rest.join(' '));
    else c.removeAttribute('aria-describedby');
  }
}
