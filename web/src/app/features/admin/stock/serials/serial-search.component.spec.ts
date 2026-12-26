import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { assertA11y } from '../../../../../testing/a11y.helper';
import { SerialSearchComponent } from './serial-search.component';

const SALE = {
  documentType: 'INVOICE', documentUid: 'INV1', documentNumber: 'INV-0001', soldOn: '2026-01-10',
  branchName: 'Main', customerName: 'Walk-in', warrantyMonths: 12, warrantyUntil: '2999-01-10',
  releasedReason: null, releasedOn: null,
};
const UNIT = {
  serialNumber: '356000000000001', productUid: 'P1', productId: '1', productCode: 'PH1',
  productName: 'Phone', status: 'SOLD', branchName: 'Main', locationName: 'Shop floor',
  receiptNumber: 'GRN-1', receivedOn: '2026-01-02', supplierName: null, unitCost: null,
  costCurrency: null, sales: [SALE], draft: null,
};

function setup() {
  TestBed.configureTestingModule({
    imports: [SerialSearchComponent],
    providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
  });
  const fixture = TestBed.createComponent(SerialSearchComponent);
  fixture.detectChanges();
  return {
    fixture, comp: fixture.componentInstance, http: TestBed.inject(HttpTestingController),
    text: () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' '),
  };
}

const isSearch = (r: { url: string }) => r.url.endsWith('/stock-serials/search');

describe('SerialSearchComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('does nothing for a blank number', () => {
    const { comp, http } = setup();
    comp.number.set('  ');
    comp.search();
    http.verify();
  });

  it('shows where the unit is, its sale and its warranty, without supplier or cost when withheld', () => {
    const { fixture, comp, http, text } = setup();
    comp.number.set(' 356000000000001 ');
    comp.search();
    const req = http.expectOne(isSearch);
    expect(req.request.params.get('serialNumber')).toBe('356000000000001');
    req.flush([UNIT]);
    fixture.detectChanges();
    expect(text()).toContain('Phone');
    expect(text()).toContain('Sold');
    expect(text()).toContain('GRN-1');
    expect(text()).toContain('INV-0001');
    expect(text()).toContain('Until');
    expect(text()).not.toContain('cost');
    expect(text()).not.toContain('from null');
  });

  it('shows supplier and cost when the server sends them, and a returned sale', () => {
    const { fixture, comp, http, text } = setup();
    comp.number.set('X');
    comp.search();
    http.expectOne(isSearch).flush([{
      ...UNIT, status: 'IN_STOCK', supplierName: 'Acme Supplies', unitCost: 1000, costCurrency: 'TZS',
      sales: [{ ...SALE, releasedReason: 'RETURN', releasedOn: '2026-01-11' }],
    }]);
    fixture.detectChanges();
    expect(text()).toContain('from Acme Supplies');
    expect(text()).toContain('cost TZS 1,000');
    expect(text()).toContain('Returned');
    expect(text()).toContain('In stock');
  });

  it('names the draft invoice holding a unit, and a unit that is simply gone', () => {
    const { fixture, comp, http, text } = setup();
    comp.number.set('X');
    comp.search();
    http.expectOne(isSearch).flush([{ ...UNIT, status: 'IN_STOCK', sales: [],
      draft: { invoiceUid: 'D1', customerName: 'Asha', branchName: 'Main', startedOn: '2026-01-12' } }]);
    fixture.detectChanges();
    expect(text()).toContain('On a draft invoice');
    const link = (fixture.nativeElement as HTMLElement).querySelector('a[href$="/admin/sales-invoices/uid/D1"]');
    expect(link?.textContent).toContain('Asha');
    comp.search();
    http.expectOne(isSearch).flush([{ ...UNIT, status: 'OUT', sales: [] }]);
    fixture.detectChanges();
    expect(text()).toContain('Not in stock');
  });

  it('tells an ended warranty from an active one and from none', () => {
    const { comp } = setup();
    expect(comp.warranty(SALE as never)).toBe('active');
    expect(comp.warranty({ ...SALE, warrantyUntil: '2000-01-01' } as never)).toBe('ended');
    expect(comp.warranty({ ...SALE, warrantyUntil: null } as never)).toBe('none');
  });

  it('says so when no unit is found, and shows a server refusal', () => {
    const { fixture, comp, http, text } = setup();
    comp.number.set('NOPE');
    comp.search();
    http.expectOne(isSearch).flush([]);
    fixture.detectChanges();
    expect(text()).toContain('No unit with this number is on file.');
    comp.search();
    http.expectOne(isSearch).flush({ errors: ['Not allowed.'] }, { status: 403, statusText: 'Forbidden' });
    expect(comp.error()).toBe('Not allowed.');
    expect(comp.busy()).toBe(false);
  });

  it('has no axe violations with a result on screen', async () => {
    const { fixture, comp, http } = setup();
    comp.number.set('X');
    comp.search();
    http.expectOne(isSearch).flush([UNIT]);
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
