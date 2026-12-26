import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { assertA11y } from '../../../../../testing/a11y.helper';
import { AlertService } from '../../../../core/feedback/alert.service';
import { CompanyService } from '../../company/company.service';
import { OrganisationService } from '../../organisation/organisation.service';
import { ProductService } from '../../products/product.service';
import { RegisterSerialsComponent } from './register-serials.component';
import { StockSerialService } from './stock-serial.service';

const product = (uid: string, serialTracked: boolean, status = 'ACTIVE') =>
  ({ uid, name: uid, code: uid, serialTracked, status });
const STATUS = { productUid: 'PHONE', productName: 'Phone', onHand: '3', registered: '1', unregistered: '2' };

function setup() {
  const serials = {
    stockStatus: vi.fn(() => of(STATUS)),
    register: vi.fn(() => of({ ...STATUS, registered: '3', unregistered: '0' })),
  };
  const alerts = { success: vi.fn(), error: vi.fn() };
  TestBed.configureTestingModule({
    imports: [RegisterSerialsComponent],
    providers: [
      provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
      { provide: StockSerialService, useValue: serials },
      { provide: AlertService, useValue: alerts },
      { provide: OrganisationService, useValue: { current: vi.fn(() => of({ uid: 'ORG1' })) } },
      { provide: CompanyService, useValue: { list: vi.fn(() => of([{ uid: 'CO1', id: '10' }])) } },
      { provide: ProductService, useValue: { list: vi.fn(() => of({
        rows: [product('PHONE', true), product('SUGAR', false), product('OLD', true, 'ARCHIVED')], meta: {} })) } },
    ],
  });
  const fixture = TestBed.createComponent(RegisterSerialsComponent);
  fixture.detectChanges();
  return { fixture, comp: fixture.componentInstance, serials, alerts,
    text: () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ') };
}

describe('RegisterSerialsComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('offers only items tracked by serial number', () => {
    expect(setup().comp.options().map((o) => o.uid)).toEqual(['PHONE']);
  });

  it('shows how many units lack a number, then registers them', () => {
    const { fixture, comp, serials, alerts, text } = setup();
    comp.onProduct('PHONE');
    fixture.detectChanges();
    expect(text()).toContain('Without: 2');
    comp.text.set('a1\na2');
    comp.save();
    expect(serials.register).toHaveBeenCalledWith('PHONE', ['A1', 'A2']);
    expect(alerts.success).toHaveBeenCalledWith('2 numbers registered');
    fixture.detectChanges();
    expect(comp.text()).toBe('');
    expect(text()).toContain('Every unit in stock has a number.');
  });

  it('asks for a number before calling the server', () => {
    const { comp, serials } = setup();
    comp.onProduct('PHONE');
    comp.save();
    expect(comp.error()).toBe('Enter at least one number.');
    expect(serials.register).not.toHaveBeenCalled();
  });

  it('keeps what was typed when the server refuses', () => {
    const { comp, serials } = setup();
    comp.onProduct('PHONE');
    serials.register.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 409, error: { errors: ['Only 2 units have no number.'] } })));
    comp.text.set('A1\nA2\nA3');
    comp.save();
    expect(comp.error()).toBe('Only 2 units have no number.');
    expect(comp.text()).toBe('A1\nA2\nA3');
    expect(comp.saving()).toBe(false);
  });

  it('has no axe violations with the entry form open', async () => {
    const { fixture, comp } = setup();
    comp.onProduct('PHONE');
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
