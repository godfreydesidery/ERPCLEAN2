import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CostHintComponent } from './cost-hint.component';

describe('CostHintComponent (issue #598)', () => {
  function make(basis: object, inputs: Record<string, unknown>): string {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const f = TestBed.createComponent(CostHintComponent);
    for (const [k, v] of Object.entries(inputs)) f.componentRef.setInput(k, v);
    f.detectChanges();
    TestBed.inject(HttpTestingController).expectOne((r) => r.url.endsWith('/cost-basis')).flush(basis);
    f.detectChanges();
    return f.nativeElement.textContent.replace(/\s+/g, ' ');
  }
  const registered = { vatRegistered: true, standardRate: 0.18, sellingPriceNet: 1000, currency: 'TZS' };

  it('warns when the saved selling price without VAT is below the cost', () => {
    const text = make(registered, { productUid: 'P1', cost: '1,100' });
    expect(text).toContain('Type the cost without VAT.');
    expect(text).toContain('without VAT is TZS 1,000.00, below this cost');
  });

  it('stays quiet when the price covers the cost, or is in another currency', () => {
    expect(make(registered, { productUid: 'P1', cost: 1000 })).not.toContain('below this cost');
    TestBed.resetTestingModule();
    expect(make(registered, { productUid: 'P1', cost: 1100, currency: 'USD' })).not.toContain('below this cost');
  });

  it('checks the prices being typed on the same screen', () => {
    const typedPrices = [{ amount: '1,180', currency: 'TZS', includesVat: true }];
    expect(make(registered, { cost: '1100', typedPrices })).toContain('TZS 1,000.00');
    TestBed.resetTestingModule();
    expect(make(registered, { cost: '1100', typedPrices, vatStatus: 'EXEMPT' })).not.toContain('below this cost');
  });

  it('tells a business without VAT registration to type what it paid', () => {
    const text = make({ ...registered, vatRegistered: false }, { productUid: 'P1', cost: 1100 });
    expect(text).toContain('Type the full price you paid.');
    expect(text).not.toContain('no VAT in it');
  });
});
