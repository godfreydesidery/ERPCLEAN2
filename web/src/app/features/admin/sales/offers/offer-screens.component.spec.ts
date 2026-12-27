import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';
import { assertA11y } from '../../../../../testing/a11y.helper';
import { expectPhoneSafe, paged } from '../../pharmacy/pharmacy.testing';
import { answer, screenBed, textOf } from '../../restaurant/service-screens.testing';
import { OfferFormComponent } from './offer-form.component';
import { OfferListComponent } from './offer-list.component';
import { PromotionDto } from './offer.model';
import { OffersReportComponent } from './offers-report.component';

const MANAGE = ['SALES.PRICING.RULE.VIEW', 'SALES.PRICING.RULE.MANAGE'];

const OFFER = {
  id: '1', uid: 'OF1', companyId: '10', code: 'BOGO', name: 'Buy 2 get 1', target: 'ALL',
  targetProductId: null, targetCategory: null, effect: 'BUY_X_GET_Y', effectValue: 100,
  effectiveFrom: '2000-01-01', effectiveTo: '2999-12-31', priority: 0, targetCustomerId: null,
  targetBranchId: null, minThreshold: null, usageLimit: null, couponCode: null, combinable: false,
  status: 'ACTIVE', runDays: 16, startTime: '17:00:00', endTime: '19:00:00', targetSegment: null,
  unitId: null, unitUid: null, buyQty: 2, getQty: 1, targetProducts: null, targetCustomerUid: null,
  targetBranchUid: null, belowCostAllowed: false, belowCostItems: null, timesUsed: 3,
} as PromotionDto;

describe('OfferListComponent', () => {
  it('reads each offer back in a sentence', async () => {
    const http = screenBed(MANAGE);
    const fixture = TestBed.createComponent(OfferListComponent);
    fixture.detectChanges();
    answer(http, '/pricing-rules/promotions', paged([OFFER]));
    fixture.detectChanges();

    expect(textOf(fixture)).toContain('Buy 2 get 1 free on every item, every Friday 17:00 to 19:00');
    expect(textOf(fixture)).toContain('Running');
    expectPhoneSafe(fixture);
    await assertA11y(fixture);
  });

  it('offers no changes without the manage permission', () => {
    const http = screenBed(['SALES.PRICING.RULE.VIEW']);
    const fixture = TestBed.createComponent(OfferListComponent);
    fixture.detectChanges();
    answer(http, '/pricing-rules/promotions', paged([OFFER]));
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).querySelectorAll('button[aria-label^="Stop"]').length).toBe(0);
    expect(textOf(fixture)).not.toContain('New offer');
  });
});

function makeForm(permissions: readonly string[]) {
  const http = screenBed(permissions);
  const fixture = TestBed.createComponent(OfferFormComponent);
  fixture.componentRef.setInput('companyId', '10');
  fixture.componentRef.setInput('companyUid', 'CO1');
  fixture.detectChanges();
  return { http, fixture, form: fixture.componentInstance };
}

/** The choices the form reads when it opens. */
function answerChoices(http: ReturnType<typeof screenBed>): void {
  for (const call of http.match((r) => r.method === 'GET')) call.flush([]);
}

describe('OfferFormComponent', () => {
  it('shows only the fields the chosen kind needs', async () => {
    const { http, fixture, form } = makeForm(MANAGE);
    answerChoices(http);
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('#offerValue')).toBeNull();

    form.chooseKind('PERCENT');
    fixture.detectChanges();
    expect(el.querySelector('#buyQty')).toBeNull();
    expect(el.querySelector('#minSpend')).toBeNull();

    form.chooseKind('BUY_GET');
    fixture.detectChanges();
    expect(el.querySelector('#buyQty')).not.toBeNull();
    expect(el.querySelector('#getQty')).not.toBeNull();
    expectPhoneSafe(fixture);
    await assertA11y(fixture);
  });

  it('sends a spend offer and asks before it may sell below cost', () => {
    const { http, fixture, form } = makeForm([...MANAGE, 'SALES.BELOW_COST.OVERRIDE']);
    answerChoices(http);
    let saved = 0;
    form.saved.subscribe(() => saved++);

    form.chooseKind('SPEND');
    form.save();
    expect(form.error()).toBe('Give the offer a name.');

    form.name.set('Big basket');
    form.code.set('BIG');
    form.minSpend.set('50000');
    form.value.set('5');
    form.chooseTarget('ALL');
    form.save();

    const create = http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/pricing-rules/promotions');
    expect(create.request.body).toMatchObject({
      companyUid: 'CO1', code: 'BIG', effect: 'PERCENT_DISCOUNT', effectValue: 5, minThreshold: 50000,
      target: 'ALL', targetProductUid: null, runDays: 127, startTime: null, endTime: null,
      buyQty: null, getQty: null, allowBelowCost: false,
    });
    create.flush({
      ...OFFER,
      belowCostItems: [{ productId: '1', productUid: 'PR1', productName: 'Sugar', unitName: 'Kg', offerUnitPrice: 900 }],
    });
    fixture.detectChanges();
    expect(saved).toBe(0);
    expect(textOf(fixture)).toContain('Sugar');

    form.allowBelowCost();
    const update = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/v1/pricing-rules/promotions/uid/OF1');
    expect(update.request.body.allowBelowCost).toBe(true);
    expect(update.request.body.companyUid).toBeUndefined();
    expect(update.request.body.code).toBeUndefined();
    update.flush({ ...OFFER, belowCostAllowed: true });
    expect(saved).toBe(1);
  });
});

describe('OffersReportComponent', () => {
  it('leaves cost and margin out when the server does not send them', async () => {
    const http = screenBed(['SALES.INVOICE.VIEW']);
    const fixture = TestBed.createComponent(OffersReportComponent);
    fixture.detectChanges();
    for (const call of http.match((r) => r.url.endsWith('/active'))) call.flush([]);
    answer(http, '/reports/offers', {
      currency: 'TZS', totalSaving: 100, totalSales: 900, totalCost: null, totalMargin: null,
      rows: [{ offerId: '1', offerUid: 'OF1', code: 'BOGO', name: 'Buy 2 get 1', timesUsed: 2, quantity: 6,
        savingAmount: 100, salesAmount: 900, costAmount: null, marginAmount: null }],
    });
    fixture.detectChanges();

    expect(textOf(fixture)).toContain('Buy 2 get 1');
    expect(textOf(fixture)).not.toContain('Margin');
    expectPhoneSafe(fixture);
    await assertA11y(fixture);
  });
});
