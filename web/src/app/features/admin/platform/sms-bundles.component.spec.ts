import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { environment } from '../../../../environments/environment';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SmsBundle } from './subscription.model';
import { SmsBundlesComponent } from './sms-bundles.component';

const url = `${environment.apiBaseUrl}/subscription-sms-bundles`;
const small: SmsBundle = { uid: 'B1', name: 'Small bundle', messages: 1000, price: 30000, currencyCode: 'TZS', active: true };

describe('SmsBundlesComponent', () => {
  let fixture: ComponentFixture<SmsBundlesComponent>;
  let comp: SmsBundlesComponent;
  let http: HttpTestingController;

  function setup(list: SmsBundle[], perms = ['ORG.CREATE', 'ORG.SUSPEND']): void {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const session = TestBed.inject(SessionStore);
    session.clear();
    session.setPermissions(perms);
    fixture = TestBed.createComponent(SmsBundlesComponent);
    comp = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(url).flush(list);
    fixture.detectChanges();
  }

  afterEach(() => {
    http.verify({ ignoreCancelled: true });
    TestBed.inject(SessionStore).clear();
  });

  const text = (): string => fixture.nativeElement.textContent as string;

  it('with none, says that no SMS invoice can be issued', () => {
    setup([]);
    expect(text()).toContain('no SMS invoice can be issued');
  });

  it('adds a bundle once everything is filled in', () => {
    setup([small, { ...small, uid: 'B2', name: 'Old bundle', active: false }]);
    expect(text()).toContain('30,000.00 TZS');
    expect(text()).toContain('Not sold');
    comp.add();
    comp.save();
    expect(comp.errors()).toHaveLength(3);
    comp.patch({ name: ' Large ', messages: 10.5, price: 0 });
    expect(comp.errors()).toHaveLength(2);
    comp.patch({ messages: 10000, price: 250000.5 });
    comp.save();
    const post = http.expectOne({ url, method: 'POST' });
    expect(post.request.body).toEqual({ name: 'Large', messages: 10000, price: 250000.5, currencyCode: 'TZS', active: true });
    post.flush({ ...small, uid: 'B3', name: 'Large' }, { status: 201, statusText: 'Created' });
    http.expectOne(url).flush([small]);
    fixture.detectChanges();
    expect(text()).toContain('Large saved.');
    expect(comp.editing()).toBeNull();
  });

  it('takes one off sale, and keeps the form open with the server text when it is refused', () => {
    setup([small]);
    comp.edit(small);
    comp.patch({ active: false });
    comp.save();
    const put = http.expectOne({ url: `${url}/uid/B1`, method: 'PUT' });
    expect(put.request.body.active).toBe(false);
    put.flush({ errors: ['Not now.'] }, { status: 409, statusText: 'Conflict' });
    expect(comp.saveError()).toBe('Not now.');
    expect(comp.editing()).toBe('B1');
  });

  it('without ORG.SUSPEND it only shows', () => {
    setup([small], ['ORG.CREATE']);
    expect(text()).toContain('Small bundle');
    expect(fixture.nativeElement.querySelectorAll('button')).toHaveLength(0);
  });

  it('list and form, with errors shown, are accessible', async () => {
    setup([small]);
    comp.add();
    comp.save();
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
