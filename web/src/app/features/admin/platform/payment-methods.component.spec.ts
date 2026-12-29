import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { environment } from '../../../../environments/environment';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { PaymentMethod } from './subscription.model';
import { PaymentMethodsComponent } from './payment-methods.component';

const url = `${environment.apiBaseUrl}/subscription-payment-methods`;
const bank: PaymentMethod = {
  uid: 'M1', kind: 'BANK', providerName: 'CRDB Bank', accountName: 'Orbix', accountNo: '0150', bankBranch: null,
  swiftBic: 'CORUTZTZ', currencyCode: 'TZS', instructions: null, sortOrder: 3, active: true,
};

describe('PaymentMethodsComponent', () => {
  let fixture: ComponentFixture<PaymentMethodsComponent>;
  let comp: PaymentMethodsComponent;
  let http: HttpTestingController;

  function setup(list: PaymentMethod[], perms = ['ORG.CREATE', 'ORG.SUSPEND']): void {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const session = TestBed.inject(SessionStore);
    session.clear();
    session.setPermissions(perms);
    fixture = TestBed.createComponent(PaymentMethodsComponent);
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

  it('with none, says that invoices do not say how to pay', () => {
    setup([]);
    expect(text()).toContain('invoices do not say how to pay');
  });

  it('adds mobile money: bank-only fields are not sent, blanks become null', () => {
    setup([bank]);
    comp.add();
    expect(comp.form().sortOrder).toBe(4);
    comp.save();
    expect(comp.errors()).toHaveLength(3);
    comp.patch({ kind: 'MOBILE_MONEY', providerName: ' M-Pesa ', accountName: 'Orbix', accountNo: '0712', swiftBic: 'left over' });
    comp.save();
    const post = http.expectOne({ url, method: 'POST' });
    expect(post.request.body).toEqual({
      kind: 'MOBILE_MONEY', providerName: 'M-Pesa', accountName: 'Orbix', accountNo: '0712', bankBranch: null,
      swiftBic: null, currencyCode: null, instructions: null, sortOrder: 4, active: true,
    });
    post.flush({ ...bank, uid: 'M2', providerName: 'M-Pesa' });
    http.expectOne(url).flush([bank]);
    fixture.detectChanges();
    expect(text()).toContain('M-Pesa saved.');
    expect(comp.editing()).toBeNull();
  });

  it('edits one, and keeps the form open with the server text when it is refused', () => {
    setup([bank]);
    comp.edit(bank);
    comp.patch({ swiftBic: 'ABC' });
    expect(comp.errors()).toEqual(['A SWIFT code has 8 or 11 letters and digits.']);
    comp.patch({ swiftBic: '', active: false });
    comp.save();
    http.expectOne({ url: `${url}/uid/M1`, method: 'PUT' })
      .flush({ errors: ['Not now.'] }, { status: 409, statusText: 'Conflict' });
    expect(comp.saveError()).toBe('Not now.');
    expect(comp.editing()).toBe('M1');
  });

  it('without ORG.SUSPEND it only shows', () => {
    setup([bank], ['ORG.CREATE']);
    expect(text()).toContain('CRDB Bank');
    expect(fixture.nativeElement.querySelectorAll('button')).toHaveLength(0);
  });

  it('list and form are accessible', async () => {
    setup([bank]);
    comp.edit(bank);
    fixture.detectChanges();
    await assertA11y(fixture);
  });
});
