/**
 * Accessibility gate — CashForecastComponent: filters (incl. the branch picker), the estimate note,
 * the negative-cash warning, tiles, the trend chart, the weekly table and the inputs.
 */
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { CashForecastComponent } from './cash-forecast.component';
import { forecast, makePlanningBed } from './planning.fixtures.spec-helper';

describe('CashForecastComponent — a11y', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('has no axe violations with a populated forecast', async () => {
    makePlanningBed(CashForecastComponent, {
      forecastSpy: vi.fn(() => of(forecast({ lowestClosing: -10 }))),
    });
    const fixture = TestBed.createComponent(CashForecastComponent);
    fixture.detectChanges();
    fixture.componentInstance.run();
    fixture.detectChanges();
    await assertA11y(fixture);
  }, 20_000);
});
