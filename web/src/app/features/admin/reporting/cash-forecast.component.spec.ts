/**
 * CashForecastComponent (G-60) — key behaviour.
 *
 *  1. Run sends the company, the weeks and the picked branch; the weeks and the inputs render.
 *  2. It always says it is an estimate, and lists what is not included.
 *  3. A forecast that dips below zero raises a warning.
 *  4. The screen needs REPORT.CASHFLOW.VIEW (the endpoint's gate).
 */
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { CashForecastComponent } from './cash-forecast.component';
import { forecast, makePlanningBed } from './planning.fixtures.spec-helper';

function create() {
  const fixture = TestBed.createComponent(CashForecastComponent);
  fixture.detectChanges();
  return fixture;
}

describe('CashForecastComponent', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('sends weeks and branch, and renders every week and input', () => {
    const bed = makePlanningBed(CashForecastComponent);
    const fixture = create();
    fixture.componentInstance.onWeeksChange('13');
    fixture.componentInstance.onBranchChange('BR-ARU');
    fixture.componentInstance.run();
    fixture.detectChanges();

    expect(bed.forecastSpy).toHaveBeenCalledWith('10', 13, 'BR-ARU');
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('23-Dec-2026 – 29-Dec-2026');
    expect(text).toContain('Customer invoices falling due');
    expect(text).toContain('Shown for context, not in the weeks');
    expect(text).toContain('Customer invoices in dispute');
  });

  it('always says it is an estimate and what it leaves out', () => {
    makePlanningBed(CashForecastComponent);
    const fixture = create();
    fixture.componentInstance.run();
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('This is an estimate.');
    expect(text).toContain('VAT, PAYE, NSSF');
    expect(fixture.componentInstance.chartLabels()).toEqual(['W1 29 Dec', 'W2 5 Jan']);
  });

  it('warns when cash is forecast to go below zero', () => {
    makePlanningBed(CashForecastComponent, {
      forecastSpy: vi.fn(() => of(forecast({ lowestClosing: -250, lowestWeekEnd: '2027-01-05' }))),
    });
    const fixture = create();
    fixture.componentInstance.run();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('fall below zero');
  });

  it('needs REPORT.CASHFLOW.VIEW', () => {
    const bed = makePlanningBed(CashForecastComponent, { hasPermission: (c) => c !== 'REPORT.CASHFLOW.VIEW' });
    const fixture = create();
    fixture.componentInstance.run();
    expect(bed.forecastSpy).not.toHaveBeenCalled();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Cash-Flow Statement');
  });
});
