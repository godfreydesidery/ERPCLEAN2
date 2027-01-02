import { TestBed } from '@angular/core/testing';
import { assertA11y } from '../../../../testing/a11y.helper';
import { RestaurantChargesComponent } from './restaurant-charges.component';
import { RestaurantRidersComponent } from './restaurant-riders.component';
import { answer, screenBed, textOf } from './service-screens.testing';

const OFF = {
  serviceChargePercent: 0, serviceChargeDineIn: true, serviceChargeTakeaway: false,
  serviceChargeProductUid: null, serviceChargeProductName: null,
  deliveryFeeAmount: 0, deliveryFeeProductUid: null, deliveryFeeProductName: null, kitchenPaidClearMinutes: null,
};

describe('Restaurant setup: charges and riders (ADR-0085 A-2, C-3)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('needs an item to sell a charge as, then saves; a removed item is sent empty', async () => {
    const http = screenBed(['RESTAURANT.SETUP.MANAGE']);
    const fixture = TestBed.createComponent(RestaurantChargesComponent);
    fixture.componentRef.setInput('branchUid', 'BR1');
    fixture.detectChanges();
    answer(http, '/restaurant/settings', OFF);
    fixture.detectChanges();
    await assertA11y(fixture);

    const c = fixture.componentInstance;
    c.percent.set(10);
    c.save();
    expect(c.error()).toContain('service charge is sold as');
    c.chargeUid.set('P9');
    c.save();
    const sent = answer(http, '/restaurant/settings', { ...OFF, serviceChargePercent: 10, serviceChargeProductUid: 'P9' }, 'PUT');
    expect(sent.params.get('branchUid')).toBe('BR1');
    expect(sent.body).toEqual({
      serviceChargePercent: 10, serviceChargeDineIn: true, serviceChargeTakeaway: false,
      serviceChargeProductUid: 'P9', deliveryFeeAmount: 0, deliveryFeeProductUid: '', kitchenPaidClearMinutes: 0,
    });

    c.kitchenClear.set(4);
    c.save();
    expect(c.error()).toContain('5 to 1440');
    c.kitchenClear.set(45);
    c.save();
    const time = answer(http, '/restaurant/settings', { ...OFF, kitchenPaidClearMinutes: 45 }, 'PUT');
    expect(time.body).toMatchObject({ kitchenPaidClearMinutes: 45 });
    expect(c.kitchenClear()).toBe(45);
  }, 20_000);

  it('adds a rider to the branch and stops one who left', async () => {
    const http = screenBed(['RESTAURANT.SETUP.MANAGE']);
    const fixture = TestBed.createComponent(RestaurantRidersComponent);
    fixture.componentRef.setInput('branchUid', 'BR1');
    fixture.detectChanges();
    const juma = { uid: 'R1', name: 'Juma', phone: null, status: 'ACTIVE' as const };
    answer(http, '/restaurant/riders', [juma]);
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Juma');
    await assertA11y(fixture);

    const c = fixture.componentInstance;
    c.save();
    expect(c.error()).toContain('name');
    c.name.set(' Neema ');
    c.save();
    expect(answer(http, '/restaurant/riders', juma, 'POST').body).toEqual({ branchUid: 'BR1', name: 'Neema', phone: null });
    answer(http, '/restaurant/riders', [juma]);

    c.edit(juma);
    c.active.set(false);
    c.save();
    expect(answer(http, '/restaurant/riders/uid/R1', juma, 'PUT').body).toEqual({ name: 'Juma', phone: null, status: 'INACTIVE' });
  }, 20_000);
});
