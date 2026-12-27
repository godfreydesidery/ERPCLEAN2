import { TestBed } from '@angular/core/testing';
import { assertA11y } from '../../../../testing/a11y.helper';
import { KitchenBatchesComponent } from './kitchen-batches.component';
import { MakeBatchComponent } from './make-batch.component';
import { KitchenBatchDto, KitchenBatchPreviewDto } from './models/kitchen-batch.model';
import { answer, screenBed, textOf } from './service-screens.testing';

const BATCH: KitchenBatchDto = {
  uid: 'K1', number: 'KB-0001', branchUid: 'BR1', branchName: 'Main', locationUid: 'L1', locationName: 'Kitchen',
  productUid: 'P1', productName: 'Tomato sauce', unitName: 'litre', quantity: 10, unitCost: 500, totalCost: 5000,
  lotNumber: 'KB-0001', expiryDate: '2026-12-28', note: null, status: 'POSTED', createdAt: '2026-12-26T06:00:00Z',
  createdByName: 'Asha', reversedAt: null, reversedByName: null, reverseReason: null,
  lines: [{ productUid: 'I1', productName: 'Tomatoes', unitName: 'kg', plannedQuantity: 8, quantity: 9, unitCost: 500, value: 4500 }],
};
const PREVIEW: KitchenBatchPreviewDto = {
  productUid: 'P1', productName: 'Tomato sauce', unitName: 'litre', quantity: 10, locationUid: 'L1', locationName: 'Kitchen',
  lines: [
    { productUid: 'I1', productName: 'Tomatoes', unitName: 'kg', quantity: 8, onHand: 9, short: 0 },
    { productUid: 'I2', productName: 'Onions', unitName: 'kg', quantity: 1, onHand: 4, short: 0 },
  ],
};

describe('Kitchen batches (ADR-0085 B-4)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('lists batches; a manager undoes one with a reason', async () => {
    const http = screenBed(['STOCK.WRITEOFF.CREATE', 'STOCK.WRITEOFF.APPROVE', 'INVENTORY.VALUATION.VIEW']);
    const fixture = TestBed.createComponent(KitchenBatchesComponent);
    fixture.detectChanges();
    const list = { data: [{ ...BATCH, lines: [] }], errors: [], meta: { page: 0, size: 20, totalElements: 1, totalPages: 1, hasNext: false } };
    const first = answer(http, '/kitchen/batches', list);
    expect(first.params.get('branchUid')).toBe('BR1');
    expect(first.params.get('page')).toBe('0');
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('5,000.00');

    const c = fixture.componentInstance;
    c.open(BATCH);
    answer(http, '/kitchen/batches/uid/K1', BATCH);
    c.reversing.set(true);
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Tomatoes');
    await assertA11y(fixture);
    c.reverse();
    expect(c.error()).toContain('why');
    c.reason.set('Wrong item');
    c.reverse();
    expect(answer(http, '/kitchen/batches/uid/K1/reverse', BATCH, 'POST').body).toEqual({ reason: 'Wrong item' });
    answer(http, '/kitchen/batches', list);
    expect(c.detail()).toBeNull();
  }, 20_000);

  it('hides cost and undoing from a cook', () => {
    const http = screenBed(['STOCK.WRITEOFF.CREATE']);
    const fixture = TestBed.createComponent(KitchenBatchesComponent);
    fixture.detectChanges();
    answer(http, '/kitchen/batches', { data: [{ ...BATCH, unitCost: null, totalCost: null }], errors: [] });
    fixture.componentInstance.detail.set(BATCH);
    fixture.detectChanges();
    expect(textOf(fixture)).not.toContain('Total cost');
    expect(textOf(fixture)).not.toContain('Undo batch');
  });

  function maker() {
    const http = screenBed(['STOCK.WRITEOFF.CREATE']);
    const fixture = TestBed.createComponent(MakeBatchComponent);
    fixture.componentRef.setInput('branchUid', 'BR1');
    fixture.detectChanges();
    const c = fixture.componentInstance;
    c.onProduct('P1');
    c.onQuantity(10);
    c.save();
    const asked = answer(http, '/kitchen/batches/preview', PREVIEW);
    expect(asked.params.get('quantity')).toBe('10');
    fixture.detectChanges();
    return { http, fixture, c };
  }

  it('shows the ingredients first, then saves by the recipe', async () => {
    const { http, fixture, c } = maker();
    await assertA11y(fixture);
    const made = vi.fn();
    c.made.subscribe(made);
    c.save();
    const body = answer(http, '/kitchen/batches', BATCH, 'POST').body;
    expect(body).toEqual({ branchUid: 'BR1', productUid: 'P1', quantity: 10, idempotencyKey: expect.any(String) });
    expect(made).toHaveBeenCalledWith(BATCH);
  }, 20_000);

  it('sends what was really used, and stops when stock is short', () => {
    const { http, fixture, c } = maker();
    c.setUsed('I1', 12);
    fixture.detectChanges();
    expect(textOf(fixture)).toContain('Short by 3 kg');
    c.save();
    expect(c.error()).toContain('not enough');
    c.setUsed('I1', null);
    c.save();
    expect(c.error()).toContain('Tomatoes');
    c.setUsed('I1', 9);
    c.save();
    expect(answer(http, '/kitchen/batches', BATCH, 'POST').body).toMatchObject({
      lines: [{ productUid: 'I1', quantity: 9 }, { productUid: 'I2', quantity: 1 }],
    });
  });

  it('keeps one key when a save is tried again', () => {
    const { http, c } = maker();
    const keys: string[] = [];
    for (let i = 0; i < 2; i++) {
      c.save();
      const call = http.expectOne((r) => r.method === 'POST');
      keys.push((call.request.body as { idempotencyKey: string }).idempotencyKey);
      call.flush({ errors: ['Try again.'] }, { status: 503, statusText: 'Unavailable' });
    }
    expect(keys[0]).toBe(keys[1]);
  });
});
