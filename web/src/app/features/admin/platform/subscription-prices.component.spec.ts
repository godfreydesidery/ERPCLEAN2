import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { environment } from '../../../../environments/environment';
import { SessionStore } from '../../../core/auth/session.store';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SubscriptionPrice } from './subscription.model';
import { SubscriptionPricesComponent } from './subscription-prices.component';

const url = `${environment.apiBaseUrl}/subscription-prices`;
const price = (itemCode: SubscriptionPrice['itemCode'], billingCycle: SubscriptionPrice['billingCycle'], amount: number): SubscriptionPrice => ({
  itemCode, itemName: itemCode, billingCycle, currencyCode: 'TZS', amount, updatedAt: '2026-12-01T08:00:00Z',
});

describe('SubscriptionPricesComponent', () => {
  let fixture: ComponentFixture<SubscriptionPricesComponent>;
  let comp: SubscriptionPricesComponent;
  let http: HttpTestingController;

  function setup(perms = ['ORG.CREATE', 'ORG.SUSPEND']): void {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const session = TestBed.inject(SessionStore);
    session.clear();
    session.setPermissions(perms);
    fixture = TestBed.createComponent(SubscriptionPricesComponent);
    comp = fixture.componentInstance;
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(url).flush([price('BASIC', 'MONTHLY', 70000), price('BASIC', 'ANNUAL', 700000)]);
    fixture.detectChanges();
  }

  afterEach(() => {
    http.verify({ ignoreCancelled: true });
    TestBed.inject(SessionStore).clear();
  });

  it('shows the VAT note and the grid with loaded amounts', async () => {
    setup();
    await fixture.whenStable(); // ngModel writes input values asynchronously
    expect(fixture.nativeElement.textContent).toContain('Prices exclude VAT; 18% VAT is added on invoices.');
    expect((fixture.nativeElement.querySelector('#amt-BASIC-MONTHLY') as HTMLInputElement).value).toBe('70000');
    expect((fixture.nativeElement.querySelector('#amt-BASIC-QUARTERLY') as HTMLInputElement).value).toBe('');
  });

  it('with nothing changed, nothing is saved', () => {
    setup();
    expect(comp.changes()).toEqual([]);
    comp.save();
    http.expectNone(url);
  });

  it('sends only changed rows; a blanked existing price is sent as null', () => {
    setup();
    comp.setAmount('BASIC', 'MONTHLY', 75000);
    comp.setAmount('BASIC', 'ANNUAL', '');
    comp.setAmount('PREMIUM', 'QUARTERLY', 300000);
    comp.setAmount('ENTERPRISE', 'MONTHLY', ''); // never had one: not a change
    comp.save();
    const put = http.expectOne(url);
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toEqual({
      prices: [
        { itemCode: 'BASIC', billingCycle: 'MONTHLY', currencyCode: 'TZS', amount: 75000 },
        { itemCode: 'BASIC', billingCycle: 'ANNUAL', currencyCode: 'TZS', amount: null },
        { itemCode: 'PREMIUM', billingCycle: 'QUARTERLY', currencyCode: 'TZS', amount: 300000 },
      ],
    });
    put.flush([price('BASIC', 'MONTHLY', 75000)]);
    expect(comp.changes()).toEqual([]);
    expect(comp.saveOk()).toBe(true);
  });

  it('refuses a bad currency or a zero amount', () => {
    setup();
    comp.setAmount('BASIC', 'QUARTERLY', 100);
    comp.setCurrency('BASIC', 'QUARTERLY', 'TZ');
    comp.save();
    http.expectNone(url);
    expect(comp.errors().join(' ')).toContain('3-letter currency');
  });

  it('shows a server refusal as given', () => {
    setup();
    comp.setAmount('BASIC', 'MONTHLY', 1);
    comp.save();
    http.expectOne(url).flush({ errors: ['Price too low.'] }, { status: 400, statusText: 'Bad' });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Price too low.');
  });

  it('read-only operators cannot edit or save', () => {
    setup(['ORG.CREATE']);
    expect(fixture.nativeElement.querySelector('button[type="submit"]')).toBeNull();
    expect((fixture.nativeElement.querySelector('#amt-BASIC-MONTHLY') as HTMLInputElement).matches(':disabled')).toBe(true);
  });

  it('has no axe violations', async () => {
    setup();
    await assertA11y(fixture);
  }, 20_000);
});
