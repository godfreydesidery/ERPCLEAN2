import { formatDate } from '../../../shared/date.util';
import {
  fmtMoneyOrDash as money,
  fmtPercentOrDash as percent,
  fmtQuantity as qty,
} from '../reporting/report-filter-options.service';
import {
  DeliveriesReportDto,
  DeliveriesReportRowDto,
  FoodCostReportDto,
  IngredientUseReportDto,
  ReservationsReportDto,
  ReservationsReportRowDto,
  TipsReportDto,
  TipsRowDto,
} from './models/service-report.model';

/** A report as the page shows it: text only, already formatted. */
export interface ServiceReportTable {
  title: string;
  /** The first column is text; those named in `textColumns` too; the rest are right-aligned. */
  columns: string[];
  textColumns?: number;
  rows: string[][];
  total?: string[];
}

export interface ServiceReportView {
  figures: { label: string; value: string }[];
  notes: string[];
  tables: ServiceReportTable[];
}

export function tipsView(r: TipsReportDto): ServiceReportView {
  const cells = (t: TipsRowDto) =>
    [t.cash, t.mobile, t.card, t.total, t.paidOut, t.unpaid, t.serviceCharge].map(money);
  return {
    figures: [],
    notes: ['Not paid yet is what each waiter was still owed at the end of the last day, earlier tips included.'],
    tables: [
      {
        title: 'Tips by waiter',
        columns: ['Waiter', 'Cash', 'Mobile money', 'Card', 'Total tips', 'Paid out', 'Not paid yet', 'Service charge'],
        rows: r.rows.map((t) => [t.waiterName ?? '—', ...cells(t)]),
        total: ['Total', ...cells(r.totals)],
      },
    ],
  };
}

export function deliveriesView(r: DeliveriesReportDto): ServiceReportView {
  const cells = (d: DeliveriesReportRowDto) => [
    qty(d.orders),
    qty(d.delivered),
    qty(d.returned),
    money(d.fees),
    d.averageMinutes === null ? '—' : qty(Math.round(d.averageMinutes)),
  ];
  return {
    figures: [],
    notes: ['Average minutes runs from sent out to delivered.'],
    tables: [
      {
        title: 'Deliveries by rider',
        columns: ['Rider', 'Orders', 'Delivered', 'Came back', 'Delivery fees', 'Average minutes'],
        rows: r.rows.map((d) => [d.riderName ?? 'No rider', ...cells(d)]),
        total: ['Total', ...cells(r.totals)],
      },
    ],
  };
}

export function reservationsView(r: ReservationsReportDto): ServiceReportView {
  const cells = (b: ReservationsReportRowDto) => [
    ...[b.booked, b.seated, b.noShow, b.cancelled, b.guests].map(qty),
    ...[b.depositsTaken, b.depositsUsed, b.depositsRefunded, b.depositsKept].map(money),
  ];
  return {
    figures: [],
    notes: [],
    tables: [
      {
        title: 'Bookings by day',
        columns: [
          'Day', 'Booked', 'Seated', 'Did not come', 'Cancelled', 'Guests',
          'Deposits taken', 'Used on bills', 'Given back', 'Kept',
        ],
        rows: r.rows.map((b) => [formatDate(b.date) || '—', ...cells(b)]),
        total: ['Total', ...cells(r.totals)],
      },
    ],
  };
}

export function ingredientUseView(r: IngredientUseReportDto): ServiceReportView {
  const blanks = (n: number) => Array.from({ length: n }, () => '');
  return {
    figures: [{ label: 'Value of the difference', value: money(r.totals.differenceValue) }],
    notes: [
      'Should have used = the recipes of what was sold. Difference = really used, less that, less waste and staff meals. Above 0 means stock is missing.',
      ...(r.rows.some((i) => !i.counted)
        ? ['Items marked "Not counted" had no stock count in these days, so a loss would not show yet.']
        : []),
    ],
    tables: [
      {
        title: 'Ingredient use',
        columns: [
          'Item', 'Unit', 'Stock count', 'Opening', 'Received', 'Transfers', 'Closing', 'Really used',
          'Should have used', 'Waste', 'Staff meals', 'Difference', 'Difference value',
        ],
        textColumns: 3,
        rows: r.rows.map((i) => [
          i.productName,
          i.unitName,
          i.counted ? 'Counted' : 'Not counted',
          ...[
            i.opening, i.received, i.transfers, i.closing, i.actualUse, i.expectedUse,
            i.waste, i.staffMeals, i.difference,
          ].map(qty),
          money(i.differenceValue),
        ]),
        total: ['Total', ...blanks(11), money(r.totals.differenceValue)],
      },
    ],
  };
}

export function foodCostView(r: FoodCostReportDto): ServiceReportView {
  return {
    figures: [
      { label: 'Food sales without VAT', value: money(r.sales) },
      { label: 'Food cost', value: money(r.foodCost) },
      { label: 'Food cost %', value: percent(r.foodCostPercent) },
      { label: 'Waste', value: money(r.waste) },
      { label: 'Waste %', value: percent(r.wastePercent) },
      { label: 'Staff meals', value: money(r.staffMeals) },
    ],
    notes:
      +r.unknownCostSales > 0
        ? [`The cost is not known for sales of ${money(r.unknownCostSales)}. The food cost % leaves them out.`]
        : [],
    tables: [
      {
        title: 'By category',
        columns: ['Category', 'Sales', 'Food cost', 'Food cost %'],
        rows: r.byCategory.map((c) => [
          c.category || 'No category',
          money(c.sales),
          money(c.foodCost),
          percent(c.foodCostPercent),
        ]),
      },
      {
        title: 'By dish',
        columns: ['Dish', 'Category', 'Sold', 'Sales', 'Food cost', 'Food cost %'],
        textColumns: 2,
        rows: r.byDish.map((d) => [
          d.productName,
          d.category || 'No category',
          qty(d.quantity),
          money(d.sales),
          money(d.foodCost),
          percent(d.foodCostPercent),
        ]),
      },
    ],
  };
}
