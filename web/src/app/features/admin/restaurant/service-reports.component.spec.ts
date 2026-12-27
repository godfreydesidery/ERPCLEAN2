import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { assertA11y } from '../../../../testing/a11y.helper';
import { ReportFilterOptionsService } from '../reporting/report-filter-options.service';
import { RestaurantItemFilterOptionsService } from './restaurant-item-filter-options.service';
import { answer, screenBed, textOf } from './service-screens.testing';
import { ServiceReportsComponent } from './service-reports.component';

const TIPS_TOTAL = { waiterUid: null, waiterName: null, cash: 3000, mobile: 0, card: 0, total: 3000, paidOut: 1000, unpaid: 2000, serviceCharge: 500 };
const TIPS = { rows: [{ ...TIPS_TOTAL, waiterUid: 'W1', waiterName: 'Asha' }], totals: TIPS_TOTAL };
const ALL = ['SALES.INVOICE.VIEW', 'INVENTORY.VALUATION.VIEW', 'REPORT.EXPORT'];

function open(permissions: readonly string[]) {
  const http = screenBed(permissions, [{
    provide: ReportFilterOptionsService,
    useValue: { company: () => of(null), branchOptions: () => of([{ uid: 'BR1', label: 'Main' }]) },
  }, {
    provide: RestaurantItemFilterOptionsService,
    useValue: { options: () => of({ companyId: '10', items: [], departments: [{ uid: 'Drinks', label: 'Drinks' }] }) },
  }]);
  const fixture = TestBed.createComponent(ServiceReportsComponent);
  fixture.detectChanges();
  const first = answer(http, '/reports/restaurant/tips', TIPS);
  fixture.detectChanges();
  return { http, fixture, c: fixture.componentInstance, first };
}

describe('ServiceReportsComponent (ADR-0085 A-5, B-5, C-5)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('opens on tips by waiter', async () => {
    const { fixture, c, first } = open(ALL);
    expect(first.params.get('from')).toBe(c.from());
    expect(first.params.get('to')).toBe(c.to());
    expect(textOf(fixture)).toContain('Asha');
    expect(textOf(fixture)).toContain('2,000.00');
    await assertA11y(fixture);
  }, 20_000);

  it('hides the cost reports and downloads without the permissions', () => {
    const { fixture, c } = open(['SALES.INVOICE.VIEW']);
    expect(c.tabs().map((t) => t.kind)).toEqual(['tips', 'deliveries', 'reservations']);
    expect(textOf(fixture)).not.toContain('Export CSV');
  });

  it('shows ingredient use for one category', async () => {
    const { http, fixture, c } = open(ALL);
    c.category.set('Drinks');
    c.setKind('ingredient-use');
    const sent = answer(http, '/reports/restaurant/ingredient-use', {
      rows: [{
        productUid: 'I1', productName: 'Gin', unitName: 'bottle', opening: 5, received: 2, transfers: 0, closing: 3.4,
        actualUse: 3.6, expectedUse: 3, waste: 0.1, staffMeals: 0, difference: 0.5, differenceValue: 15000, counted: false,
      }],
      totals: { differenceValue: 15000 },
    });
    expect(sent.params.get('category')).toBe('Drinks');
    fixture.detectChanges();
    const text = textOf(fixture);
    expect(text).toContain('3.4');
    expect(text).toContain('Not counted');
    expect(text).toContain('15,000.00');
    await assertA11y(fixture);
  }, 20_000);

  it('shows food cost by category and dish, with an unknown cost as a dash', () => {
    const { http, fixture, c } = open(ALL);
    c.setKind('food-cost');
    answer(http, '/reports/restaurant/food-cost', {
      sales: 100000, foodCost: 30000, foodCostPercent: 33.33, waste: 1000, wastePercent: 1, staffMeals: 0, unknownCostSales: 10000,
      byCategory: [{ category: 'Food', sales: 100000, foodCost: 30000, foodCostPercent: 33.33 }],
      byDish: [{ productUid: 'P1', productName: 'Pilau', category: null, quantity: 4, sales: 10000, foodCost: null, foodCostPercent: null }],
    });
    fixture.detectChanges();
    const text = textOf(fixture);
    expect(text).toContain('33.33%');
    expect(text).toContain('not known for sales of 10,000.00');
    expect(c.view()?.tables[1].rows[0]).toEqual(['Pilau', 'No category', '4', '10,000.00', '—', '—']);
  });

  it('shows deliveries and bookings', () => {
    const { http, c } = open(ALL);
    const totals = { riderUid: null, riderName: null, orders: 3, delivered: 2, returned: 1, fees: 6000, averageMinutes: 31.6 };
    c.setKind('deliveries');
    answer(http, '/reports/restaurant/deliveries', { rows: [totals], totals });
    expect(c.view()?.tables[0].rows[0]).toEqual(['No rider', '3', '2', '1', '6,000.00', '32']);
    const day = {
      date: '2026-12-26', booked: 4, seated: 2, noShow: 1, cancelled: 1, guests: 15,
      depositsTaken: 100, depositsUsed: 40, depositsRefunded: 10, depositsKept: 20,
    };
    c.setKind('reservations');
    answer(http, '/reports/restaurant/reservations', { rows: [day], totals: { ...day, date: null } });
    expect(c.view()?.tables[0].rows[0]).toEqual(['26-Dec-2026', '4', '2', '1', '1', '15', '100.00', '40.00', '10.00', '20.00']);
  });

  it('downloads the report on screen as CSV', () => {
    const { http, c } = open(ALL);
    c.export('CSV');
    const call = http.expectOne((r) => r.url === '/api/v1/reports/restaurant/tips/export');
    expect(call.request.params.get('format')).toBe('CSV');
    expect(call.request.params.get('from')).toBe(c.from());
    c.export('CSV');
    http.expectNone((r) => r !== call.request && r.url.endsWith('/export'));
  });
});
