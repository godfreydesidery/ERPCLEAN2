import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormsModule } from '@angular/forms';
import { assertA11y } from '../../../../testing/a11y.helper';
import { apiResponseInterceptor } from '../../../core/api/http.interceptors';
import { ReferenceKind } from './reference-options.service';
import { ReferencePickerComponent } from './reference-picker.component';

@Component({
  imports: [FormsModule, ReferencePickerComponent],
  template: `
    <label for="ref">Thing</label>
    <app-reference-picker id="ref" name="ref" [kind]="kind()" [valueKey]="key()" companyId="10"
                          [parentUid]="parentUid()" [(ngModel)]="value" />
  `,
})
class HostComponent {
  readonly kind = signal<ReferenceKind>('account');
  readonly key = signal<'id' | 'uid'>('id');
  readonly parentUid = signal('');
  readonly value = signal('');
}

const account = (id: string, code: string, name: string, active = true) => ({
  id, uid: `ACC${id}`, companyId: '10', accountCode: code, name, accountType: 'EXPENSE',
  normalBalance: 'DEBIT', active, status: 'ACTIVE',
});
const meta = (page: number, hasNext: boolean) => ({ page, size: 500, totalElements: 3, totalPages: 2, hasNext });

describe('ReferencePickerComponent (W8)', () => {
  let http: HttpTestingController;

  function setup(kind: ReferenceKind, key: 'id' | 'uid', value = '') {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withInterceptors([apiResponseInterceptor])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    const f = TestBed.createComponent(HostComponent);
    f.componentInstance.kind.set(kind);
    f.componentInstance.key.set(key);
    f.componentInstance.value.set(value);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    // One round per nested ngModel (form, picker, select): each writes its value in a microtask.
    const settle = async () => {
      for (let i = 0; i < 4; i++) { f.detectChanges(); await f.whenStable(); }
    };
    const texts = () => [...el.querySelectorAll('option')].map((o) => o.textContent!.trim());
    const select = () => el.querySelector('select')!;
    return { f, el, settle, texts, select };
  }

  it('offers every account by code and name, over all pages, and holds the numeric id', async () => {
    const { f, settle, texts, select } = setup('account', 'id');
    http.expectOne((r) => r.url.endsWith('/gl/accounts') && r.params.get('page') === '0')
      .flush({ errors: [], data: [account('1', '5200', 'Rent'), account('2', '5300', 'Old', false)], meta: meta(0, true) });
    http.expectOne((r) => r.url.endsWith('/gl/accounts') && r.params.get('page') === '1')
      .flush({ errors: [], data: [account('3', '5400', 'Fuel')], meta: meta(1, false) });
    await settle();

    expect(texts()).toEqual(['Select account', '5200 Rent (Expense)', '5400 Fuel (Expense)']);
    select().value = '3';
    select().dispatchEvent(new Event('change'));
    expect(f.componentInstance.value()).toBe('3');
    await assertA11y(f);
  }, 20_000);

  it('keeps a saved account selected although it is no longer active', async () => {
    const { settle, select } = setup('account', 'id', '2');
    http.expectOne((r) => r.url.endsWith('/gl/accounts'))
      .flush({ errors: [], data: [account('1', '5200', 'Rent'), account('2', '5300', 'Old', false)], meta: meta(0, false) });
    await settle();
    expect(select().value).toBe('2');
  });

  it('holds the uid of a leave type or period when the request wants the uid', async () => {
    const { f, settle, texts, select } = setup('fiscalPeriod', 'uid');
    http.expectOne((r) => r.url.endsWith('/gl/periods')).flush({
      errors: [],
      data: [{ id: '7', uid: 'PER7', companyId: '10', periodNo: 3, startDate: '2026-03-01', endDate: '2026-03-31', status: 'OPEN' }],
    });
    await settle();
    expect(texts()[1]).toBe('Period 3: 01-Mar-2026 to 31-Mar-2026 (Open)');
    select().value = 'PER7';
    select().dispatchEvent(new Event('change'));
    expect(f.componentInstance.value()).toBe('PER7');
  });

  it('says so in plain words when the user may not read the list', async () => {
    const { el, settle, select } = setup('leaveType', 'id');
    http.expectOne((r) => r.url.endsWith('/hr/leave-types'))
      .flush({ data: null, errors: ['x'] }, { status: 403, statusText: 'Forbidden' });
    await settle();
    expect(el.textContent).toContain("You don't have access to the leave type list.");
    expect(select().disabled).toBe(true);
  });

  it('asks for the product before listing recipes', async () => {
    const { f, settle, texts } = setup('recipe', 'uid');
    await settle();
    http.expectNone((r) => r.url.endsWith('/boms'));
    expect(texts()).toEqual(['Choose the product first']);
    f.componentInstance.parentUid.set('PROD1');
    await settle();
    http.expectOne((r) => r.url.endsWith('/boms') && r.params.get('parentProductUid') === 'PROD1').flush({
      errors: [], data: [{ id: '4', uid: 'BOM4', versionNo: '2', status: 'ACTIVE' }], meta: meta(0, false),
    });
    await settle();
    expect(texts()).toEqual(['Select recipe', 'Version 2 (Active)']);
  });
});
