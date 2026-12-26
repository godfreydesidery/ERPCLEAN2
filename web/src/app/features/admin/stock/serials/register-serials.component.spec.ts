import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { assertA11y } from '../../../../../testing/a11y.helper';
import { SessionStore } from '../../../../core/auth/session.store';
import { AlertService } from '../../../../core/feedback/alert.service';
import { CompanyService } from '../../company/company.service';
import { OrganisationService } from '../../organisation/organisation.service';
import { ProductService } from '../../products/product.service';
import { StockLocationService } from '../locations/stock-location.service';
import { RegisterSerialsComponent } from './register-serials.component';
import { StockSerialService } from './stock-serial.service';

const product = (uid: string, serialTracked: boolean, status = 'ACTIVE') =>
  ({ uid, name: uid, code: uid, serialTracked, status });
const STATUS = { productUid: 'PHONE', productName: 'Phone', onHand: '3', registered: '1', unregistered: '2', surplus: '0' };
const loc = (uid: string, code: string, isDefault = false) => ({ uid, code, name: uid, isDefault });

function setup(mayListLocations = true) {
  const serials = {
    stockStatus: vi.fn(() => of(STATUS)),
    register: vi.fn(() => of({ ...STATUS, registered: '3', unregistered: '0' })),
    retire: vi.fn(() => of({ ...STATUS, registered: '0', unregistered: '3' })),
  };
  const alerts = { success: vi.fn(), error: vi.fn() };
  TestBed.configureTestingModule({
    imports: [RegisterSerialsComponent],
    providers: [
      provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
      { provide: StockSerialService, useValue: serials },
      { provide: AlertService, useValue: alerts },
      { provide: SessionStore, useValue: { activeBranchUid: () => 'BR1', hasPermission: () => mayListLocations } },
      { provide: StockLocationService, useValue: { activeForBranch: vi.fn(() => of([
        loc('BACK', 'BACK'), loc('MAIN', 'MAIN-1', true), loc('WAY', 'TRANSIT-BR1')])) } },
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
    expect(serials.register).toHaveBeenCalledWith('PHONE', ['A1', 'A2'], 'MAIN');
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

  it('works on another location of the branch, never on goods on their way', () => {
    const { fixture, comp, serials } = setup();
    expect(comp.locations().map((l) => l.uid)).toEqual(['BACK', 'MAIN']);
    comp.onProduct('PHONE');
    expect(serials.stockStatus).toHaveBeenLastCalledWith('PHONE', 'MAIN');
    comp.onLocation('BACK');
    expect(serials.stockStatus).toHaveBeenLastCalledWith('PHONE', 'BACK');
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('#registerLocation')).not.toBeNull();
  });

  it('uses the default location for a user who may not list locations', () => {
    const { comp, serials } = setup(false);
    expect(comp.locations()).toEqual([]);
    comp.onProduct('PHONE');
    expect(serials.stockStatus).toHaveBeenCalledWith('PHONE', '');
  });

  it('says when there are more numbers than stock, and removes one with a reason', () => {
    const { fixture, comp, serials, alerts, text } = setup();
    serials.stockStatus.mockReturnValue(of({ ...STATUS, onHand: '1', registered: '3', unregistered: '0', surplus: '2' }));
    comp.onProduct('PHONE');
    fixture.detectChanges();
    expect(text()).toContain('2 more numbers than units in stock here.');
    expect(text()).not.toContain('Every unit in stock has a number.');
    comp.goneText.set('a1');
    comp.retire();
    expect(comp.error()).toBe('Enter the reason for removing the numbers.');
    expect(serials.retire).not.toHaveBeenCalled();
    comp.goneReason.set(' sold long ago ');
    comp.retire();
    expect(serials.retire).toHaveBeenCalledWith('PHONE', ['A1'], 'sold long ago', 'MAIN');
    expect(alerts.success).toHaveBeenCalledWith('1 number removed');
    expect(comp.goneText()).toBe('');
  });

  it('keeps the numbers when the server refuses to remove them', () => {
    const { comp, serials } = setup();
    comp.onProduct('PHONE');
    serials.retire.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 409, error: { errors: ['It is on a sale.'] } })));
    comp.goneText.set('A1');
    comp.goneReason.set('gone');
    comp.retire();
    expect(comp.error()).toBe('It is on a sale.');
    expect(comp.goneText()).toBe('A1');
  });

  it('has no axe violations with the warning on screen', async () => {
    const { fixture, comp, serials } = setup();
    serials.stockStatus.mockReturnValue(of({ ...STATUS, unregistered: '0', surplus: '1' }));
    comp.onProduct('PHONE');
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);

  it('has no axe violations with the entry form open', async () => {
    const { fixture, comp } = setup();
    comp.onProduct('PHONE');
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
