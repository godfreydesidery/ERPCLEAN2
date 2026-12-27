import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { SessionStore } from '../../../core/auth/session.store';
import { ProductService } from './product.service';
import { RecipeCardComponent } from './recipe-card.component';

const CARD = {
  productUid: 'P1', productName: 'Pilau', sellingPrice: 11800, currency: 'TZS', netPrice: 10000, cost: 3000,
  marginAmount: 7000, foodCostPercent: 30, missingCost: ['Cloves'],
  components: [
    { productUid: 'I1', productName: 'Beef', unitName: 'kg', quantity: 0.2, yieldPercent: 80, usedQuantity: 0.25, unitCost: 12000, cost: 3000 },
    { productUid: 'I2', productName: 'Cloves', unitName: 'g', quantity: 1, yieldPercent: 100, usedQuantity: 1, unitCost: null, cost: null },
  ],
};

function open(recipeCard: ReturnType<typeof vi.fn>) {
  TestBed.configureTestingModule({
    providers: [
      { provide: ProductService, useValue: { recipeCard } },
      { provide: SessionStore, useValue: { activeBranchUid: signal('BR1') } },
    ],
  });
  const fixture = TestBed.createComponent(RecipeCardComponent);
  fixture.componentRef.setInput('productUid', 'P1');
  fixture.componentRef.setInput('recipe', []);
  fixture.detectChanges();
  fixture.detectChanges();
  return fixture;
}

describe('RecipeCardComponent (ADR-0085 B-3)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('shows cost, food cost % and what has no cost, and loads again when the recipe changes', async () => {
    const recipeCard = vi.fn(() => of(CARD));
    const fixture = open(recipeCard);
    expect(recipeCard).toHaveBeenCalledWith('P1', 'BR1');
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('30.00%');
    expect(text).toContain('0.25 kg');
    expect(text).toContain('No cost yet for Cloves');
    await assertA11y(fixture);
    fixture.componentRef.setInput('recipe', [{}]);
    fixture.detectChanges();
    expect(recipeCard).toHaveBeenCalledTimes(2);
  }, 20_000);

  it('says so when the cost cannot be worked out', () => {
    const fixture = open(vi.fn(() => throwError(() => new Error('x'))));
    expect((fixture.nativeElement as HTMLElement).querySelector('[role=alert]')?.textContent).toContain('Could not work out');
  });
});
