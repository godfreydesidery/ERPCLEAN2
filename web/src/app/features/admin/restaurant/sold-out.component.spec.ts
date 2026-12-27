import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { answer, screenBed, textOf } from './service-screens.testing';
import { SoldOutComponent } from './sold-out.component';

const ROW = {
  uid: 'S1', productUid: 'P1', productId: '7', productName: 'Pilau', limitQty: 5, remaining: 2,
  markedByName: 'Asha', markedAt: '2026-12-26T08:00:00Z',
};

describe('SoldOutComponent (ADR-0085 A-1)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('marks an item sold out, and one with only a few left', async () => {
    const http = screenBed(['RESTAURANT.KITCHEN.MANAGE']);
    const fixture = TestBed.createComponent(SoldOutComponent);
    fixture.detectChanges();
    expect(answer(http, '/restaurant/sold-out', [ROW]).params.get('branchUid')).toBe('BR1');
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Pilau');
    await assertA11y(fixture);

    const c = fixture.componentInstance;
    c.save();
    expect(c.error()).toBe('Choose the item.');
    c.productUid.set('P2');
    c.save();
    expect(answer(http, '/restaurant/sold-out', {}, 'PUT').body).toEqual({ branchUid: 'BR1', productUid: 'P2', limitQty: 0 });
    answer(http, '/restaurant/sold-out', []);

    c.productUid.set('P2');
    c.kind.set('LEFT');
    c.save();
    expect(c.error()).toBe('Enter how many are left.');
    c.left.set(3);
    c.save();
    expect(answer(http, '/restaurant/sold-out', {}, 'PUT').body).toMatchObject({ limitQty: 3 });
  }, 20_000);

  it('makes an item available again', () => {
    const http = screenBed(['RESTAURANT.SETUP.MANAGE']);
    const fixture = TestBed.createComponent(SoldOutComponent);
    answer(http, '/restaurant/sold-out', [ROW]);
    fixture.componentInstance.makeAvailable(ROW);
    expect(answer(http, '/restaurant/sold-out/product/uid/P1', null, 'DELETE').params.get('branchUid')).toBe('BR1');
  });

  it('only shows the list to an order taker', () => {
    const http = screenBed(['RESTAURANT.ORDER.MANAGE']);
    const fixture = TestBed.createComponent(SoldOutComponent);
    fixture.detectChanges();
    answer(http, '/restaurant/sold-out', [ROW]);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('form')).toBeNull();
  });

  it('searches items on the server and offers only active ones for sale', async () => {
    const http = screenBed(['RESTAURANT.KITCHEN.MANAGE']);
    const fixture = TestBed.createComponent(SoldOutComponent);
    const found = firstValueFrom(fixture.componentInstance.searchItems('pi'));
    const call = http.expectOne((r) => r.url === '/api/v1/products');
    expect(call.request.params.get('q')).toBe('pi');
    call.flush({
      data: [
        { uid: 'P1', code: '1', name: 'Pilau', status: 'ACTIVE', sellable: true },
        { uid: 'P2', code: '2', name: 'Pili', status: 'ACTIVE', sellable: false },
        { uid: 'P3', code: '3', name: 'Pizza', status: 'INACTIVE', sellable: true },
      ],
      errors: [],
    });
    expect((await found).map((o) => o.uid)).toEqual(['P1']);
  });
});
