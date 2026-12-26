import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';
import { assertA11y } from '../../../../../testing/a11y.helper';
import { expectPhoneSafe, paged } from '../../pharmacy/pharmacy.testing';
import { answer, screenBed, textOf } from '../../restaurant/service-screens.testing';
import { CustomerPointsComponent } from './customer-points.component';
import { RewardsSettingsComponent } from './rewards-settings.component';
import { VoucherListComponent } from './voucher-list.component';

const SETTINGS = {
  companyUid: 'CO1', pointsEnabled: false, spendPerPoint: 1000, pointValue: 10, minPointsToUse: 0,
  pointsExpiryMonths: 12, vouchersEnabled: false, voucherExpiryMonths: 12, refundToVoucher: false,
};

describe('RewardsSettingsComponent', () => {
  it('saves the switches and refuses an empty number', async () => {
    const http = screenBed(['CUSTOMER.POINTS.MANAGE']);
    const fixture = TestBed.createComponent(RewardsSettingsComponent);
    fixture.detectChanges();
    answer(http, '/customer-rewards/settings', SETTINGS);
    fixture.detectChanges();
    const screen = fixture.componentInstance;

    expect(textOf(fixture)).toContain('spends 100,000 gets 100 points, worth 1,000');
    expectPhoneSafe(fixture);
    await assertA11y(fixture);

    screen.set('spendPerPoint', 0);
    screen.save();
    expect(screen.error()).toContain('above 0');

    screen.set('spendPerPoint', 1000);
    screen.set('pointsEnabled', true);
    screen.save();
    expect(answer(http, '/customer-rewards/settings', SETTINGS, 'PUT').body).toMatchObject({
      companyUid: 'CO1', pointsEnabled: true, spendPerPoint: 1000,
    });
  });
});

describe('CustomerPointsComponent', () => {
  const POINTS = {
    customerUid: 'CU1', points: 40, pointsValue: 400,
    entries: [{ uid: 'E1', entryType: 'EARNED', points: 40, amount: 400, currency: 'TZS', invoiceUid: 'I1',
      reason: null, createdAt: '2026-12-20T08:00:00Z' }],
  };

  function make(permissions: readonly string[]) {
    const http = screenBed(permissions);
    const fixture = TestBed.createComponent(CustomerPointsComponent);
    fixture.componentRef.setInput('customerUid', 'CU1');
    fixture.detectChanges();
    answer(http, '/customer-rewards/customers/uid/CU1/points', POINTS);
    fixture.detectChanges();
    return { http, fixture };
  }

  it('shows the balance, with no correction form without the permission', async () => {
    const { fixture } = make(['CUSTOMER.VIEW']);
    expect(textOf(fixture)).toContain('Earned');
    expect((fixture.nativeElement as HTMLElement).querySelector('form')).toBeNull();
    expectPhoneSafe(fixture);
    await assertA11y(fixture);
  });

  it('sends a correction with its reason', () => {
    const { http, fixture } = make(['CUSTOMER.VIEW', 'CUSTOMER.POINTS.MANAGE']);
    const card = fixture.componentInstance;
    card.change.set('-10');
    card.adjust();
    expect(card.error()).toBe('Say why.');

    card.reason.set('Entered twice');
    card.adjust();
    expect(answer(http, '/customer-rewards/customers/uid/CU1/points', {}, 'POST').body).toEqual({
      points: -10, reason: 'Entered twice',
    });
    answer(http, '/customer-rewards/customers/uid/CU1/points', POINTS);
  });
});

describe('VoucherListComponent', () => {
  const VOUCHER = {
    uid: 'V1', last4: '7Q2K', kind: 'GIFT', customerName: null, initialAmount: 5000, balance: 5000,
    currency: 'TZS', expiresOn: '2027-12-26', status: 'ACTIVE', createdAt: '2026-12-26T08:00:00Z',
  };

  it('cancels with a reason and says what to hand back', async () => {
    const http = screenBed(['SALES.VOUCHER.MANAGE']);
    const fixture = TestBed.createComponent(VoucherListComponent);
    fixture.detectChanges();
    answer(http, '/sales-vouchers', paged([VOUCHER, { ...VOUCHER, uid: 'V2', last4: '9XAB', balance: 0, status: 'USED' }]));
    fixture.detectChanges();
    const screen = fixture.componentInstance;
    expect(textOf(fixture)).toContain('****7Q2K');
    const usedUp = [...fixture.nativeElement.querySelectorAll('tbody tr')][1] as HTMLElement;
    expect(usedUp.textContent).toContain('Used up');
    expect(usedUp.querySelector('button')).toBeNull();
    expectPhoneSafe(fixture);
    await assertA11y(fixture);

    screen.askCancel(screen.rows()[0]);
    screen.cancel();
    expect(screen.error()).toBe('Say why you are cancelling it.');
    screen.reason.set('Sold by mistake');
    screen.cancel();
    answer(http, '/sales-vouchers/uid/V1/cancel', { ...VOUCHER, status: 'CANCELLED', cashRefundAmount: 5000 }, 'POST');
    answer(http, '/sales-vouchers', paged([]));
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Give the buyer back TZS 5,000');
  });
});
