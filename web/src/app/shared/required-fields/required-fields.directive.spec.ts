import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormsModule } from '@angular/forms';
import { RequiredFieldsDirective } from './required-fields.directive';

@Component({
  imports: [FormsModule, RequiredFieldsDirective],
  template: `
    <form appRequiredFields (ngSubmit)="saved.set(saved() + 1)">
      <label for="code">Code</label>
      <input id="code" name="code" aria-describedby="codeHint" [(ngModel)]="code" [required]="codeNeeded()" />
      <span id="codeHint">Short</span>
      <label for="kind">Kind <span class="text-danger">*</span></label>
      <select id="kind" name="kind" [(ngModel)]="kind" required>
        <option value="">Choose</option>
        <option value="A">A</option>
      </select>
      <label for="note">Note</label><input id="note" name="note" [(ngModel)]="note" />
      <button type="submit">Save</button>
    </form>
  `,
})
class HostComponent {
  code = '';
  kind = '';
  note = '';
  readonly codeNeeded = signal(true);
  readonly saved = signal(0);
}

describe('RequiredFieldsDirective', () => {
  async function setup() {
    const f = TestBed.createComponent(HostComponent);
    document.body.appendChild(f.nativeElement);
    f.detectChanges();
    await f.whenStable();
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const submit = () => {
      el.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
      f.detectChanges();
    };
    const fill = (id: string, value: string) => {
      const c = el.querySelector<HTMLInputElement>('#' + id)!;
      c.value = value;
      c.dispatchEvent(new Event(id === 'kind' ? 'change' : 'input', { bubbles: true }));
      f.detectChanges();
    };
    const messages = () => [...el.querySelectorAll('.invalid-feedback')].map((m) => m.textContent);
    return { f, el, submit, fill, messages };
  }

  it('marks every missing field, focuses the first and does not save', async () => {
    const { f, el, submit, messages } = await setup();
    submit();
    expect(messages()).toEqual(['Code is required.', 'Kind is required.']);
    expect(document.activeElement?.id).toBe('code');
    const code = el.querySelector('#code')!;
    expect(code.getAttribute('aria-invalid')).toBe('true');
    expect(code.getAttribute('aria-describedby')).toMatch(/^codeHint required-field-\d+$/);
    expect(f.componentInstance.saved()).toBe(0);
    submit();
    expect(messages().length).toBe(2);
  });

  it('clears each mark when the field is filled in, then saves', async () => {
    const { f, el, submit, fill, messages } = await setup();
    submit();
    fill('code', 'X');
    expect(messages()).toEqual(['Kind is required.']);
    expect(el.querySelector('#code')!.getAttribute('aria-describedby')).toBe('codeHint');
    fill('kind', 'A');
    expect(messages()).toEqual([]);
    submit();
    expect(f.componentInstance.saved()).toBe(1);
  });

  it('stars required labels once and leaves optional fields alone', async () => {
    const { f, el, submit, messages } = await setup();
    const stars = [...el.querySelectorAll('label')].map((l) => (l.textContent!.match(/\*/g) ?? []).length);
    expect(stars).toEqual([1, 1, 0]);
    submit();
    f.componentInstance.codeNeeded.set(false);
    f.detectChanges();
    expect(messages()).toEqual(['Kind is required.']);
  });
});
