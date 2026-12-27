// P8, P11, P17 to P19, P21, P22, P24 and P25: dates, names, counts and figures
// as shop staff read them on a small phone.
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:orbix_hq/app/format.dart';
import 'package:orbix_hq/app/theme.dart';
import 'package:orbix_hq/features/reorder_screen.dart';
import 'package:orbix_hq/features/sales_breakdown_screen.dart';
import 'package:orbix_hq/features/sales_by_branch_screen.dart';
import 'package:orbix_hq/features/sales_report_screen.dart';
import 'package:orbix_hq/features/stock_report_screen.dart';
import 'package:orbix_hq/features/stock_valuation_screen.dart';
import 'package:orbix_hq/features/till_history_screen.dart';
import 'package:orbix_hq/widgets/common.dart';
import 'package:orbix_hq/widgets/kit.dart';

import 'support/fake_erp.dart';

const _longName = 'A very long item name that needs more than one line to read';

Future<void> _hero(WidgetTester tester, double width, double scale) async {
  tester.view.physicalSize = Size(width, 640);
  tester.view.devicePixelRatio = 1.0;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(MaterialApp(
    theme: buildHqTheme(),
    home: MediaQuery(
      data: MediaQueryData(
          size: Size(width, 640), textScaler: TextScaler.linear(scale)),
      child: const Scaffold(
        body: Padding(
          padding: EdgeInsets.all(20),
          child: HeroFigures([
            ('This month', 'TZS 123,456,789'),
            ('Items sold today', '1,234'),
            ('VAT today', 'TZS 9,000'),
          ]),
        ),
      ),
    ),
  ));
}

void main() {
  test('times and dates use the app style, in local time (P8)', () {
    final utc = DateTime.utc(2026, 11, 3, 6, 10);
    final local = utc.toLocal();
    expect(
        when(utc.toIso8601String()),
        '${local.day} Nov 2026, ${'${local.hour}'.padLeft(2, '0')}'
        ':${'${local.minute}'.padLeft(2, '0')}');
    // Already shop time: the style changes, the time does not.
    expect(when('2026-11-03 09:10'), '3 Nov 2026, 09:10');
    expect(dayOf('2026-11-03'), '3 Nov 2026');
    expect(when('soon'), 'soon');
  });

  test('one of something is not plural (P17)', () {
    expect(countOf(1, 'branch', 'branches'), '1 branch');
    expect(countOf(2, 'branch', 'branches'), '2 branches');
    expect(countOf(0, 'receipt'), '0 receipts');
  });

  test('the periods cover the right days, and one day is one date (P18)', () {
    // Wednesday 14 January 2026.
    final now = DateTime(2026, 1, 14, 15);
    String of(ReportPeriod p) => formatRange(p.range(now));
    expect(of(ReportPeriod.today), formatDay(DateTime(2026, 1, 14)));
    expect(of(ReportPeriod.yesterday), formatDay(DateTime(2026, 1, 13)));
    expect(ReportPeriod.thisWeek.range(now).start, DateTime(2026, 1, 12));
    expect(ReportPeriod.last7Days.range(now).start, DateTime(2026, 1, 8));
    expect(ReportPeriod.thisMonth.range(now).start, DateTime(2026, 1, 1));
    expect(ReportPeriod.lastMonth.range(now).start, DateTime(2025, 12, 1));
    expect(ReportPeriod.lastMonth.range(now).end, DateTime(2025, 12, 31));
    expect(ReportPeriod.thisYear.range(now).start, DateTime(2026, 1, 1));
  });

  testWidgets('three figures go two to a row on a small phone (P22)',
      (tester) async {
    double top(String s) => tester.getTopLeft(find.text(s)).dy;
    await _hero(tester, 360, 1);
    expect(top('Items sold today'), top('This month'));
    expect(top('VAT today'), greaterThan(top('This month') + 20));
    await _hero(tester, 420, 1);
    expect(top('VAT today'), top('This month'));
    await _hero(tester, 420, 1.3);
    expect(top('VAT today'), greaterThan(top('This month') + 20));
    expect(tester.takeException(), isNull);
  });

  for (final (name, screen) in <(String, Widget)>[
    ('sales report', const SalesReportScreen()),
    ('sales by branch', const SalesByBranchScreen()),
    ('sales breakdown', const SalesBreakdownScreen()),
  ]) {
    testWidgets('$name offers the shared periods and asks for dates (P18)',
        (tester) async {
      tester.phone(const Size(360, 640));
      await tester.runAsync(() async {
        final erp = await FakeErp.start(
            permissions: ['SALES.INVOICE.VIEW', 'BI.FINANCE.VIEW']);
        await tester.open(erp, screen);
        await tester.until(find.byType(PeriodBar));
        final bar = tester.widget<FilterChipsRow>(find.descendant(
            of: find.byType(PeriodBar), matching: find.byType(FilterChipsRow)));
        expect(bar.options, [for (final p in ReportPeriod.values) p.label]);
        bar.onSelected(ReportPeriod.custom.index);
        await tester.until(find.byType(DateRangePickerDialog));
      });
      expect(tester.takeException(), isNull);
    });
  }

  testWidgets('sales report: date style, separators and full names',
      (tester) async {
    tester.phone();
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
        permissions: ['SALES.INVOICE.VIEW'],
        answer: (c) => c.path == '/reports/sales'
            ? {
                'generatedAt': '2026-11-03T06:10:00Z',
                'rows': [
                  {
                    'productCode': 'A1',
                    'productName': _longName,
                    'qtySold': 1234.5,
                    'amount': 5000,
                    'vat': 0,
                  },
                ],
              }
            : null,
      );
      await tester.open(erp, const SalesReportScreen());
      await tester.until(find.textContaining('Generated'));
      expect(find.textContaining('2026-11-03T'), findsNothing);
      expect(find.text('Generated ${when('2026-11-03T06:10:00Z')}'),
          findsOneWidget);
      expect(find.text('1,234.50'), findsOneWidget);
      expect(find.text('1 ITEM'), findsOneWidget);
      expect(
          tester
              .widgetList<Text>(find.text(_longName))
              .any((t) => t.maxLines == 2),
          isTrue);
    });
  });

  testWidgets('stock value stays on one line and is never a made-up zero (P21)',
      (tester) async {
    tester.phone();
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
        permissions: ['INVENTORY.VALUATION.VIEW'],
        answer: (c) => c.path == '/stock/reports/stock-value'
            ? {
                'rows': [
                  {
                    'productCode': 'A1',
                    'productName': 'Item one',
                    'quantityOnHand': 2.5,
                    'costValue': 1234567890,
                  },
                  {
                    'productCode': 'A2',
                    'productName': 'Item two',
                    'quantityOnHand': 3,
                  },
                ],
              }
            : null,
      );
      await tester.open(erp, const StockValuationScreen());
      await tester.until(find.text('2.50'));
      final row =
          find.ancestor(of: find.text('2.50'), matching: find.byType(Row)).first;
      expect(
          find.descendant(
              of: row, matching: find.widgetWithText(Amount, 'TZS 1,234,567,890')),
          findsOneWidget);
      expect(find.text('Not valued'), findsWidgets);
      expect(find.text('TZS 0'), findsNothing);
      expect(find.textContaining('1 of 2 lines has never been valued'),
          findsOneWidget);
    });
  });

  testWidgets('an item exactly at its level is not "Order 0" (P25)',
      (tester) async {
    tester.phone(const Size(360, 640));
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
        permissions: ['STOCK.VIEW'],
        answer: (c) => c.path == '/reports/reorder'
            ? {
                'rows': [
                  {
                    'productCode': 'A1',
                    'productName': _longName,
                    'onHand': 5,
                    'reorderLevel': 5,
                    'suggestedOrderQty': 0,
                  },
                ],
              }
            : null,
      );
      await tester.open(erp, const ReorderScreen());
      await tester.until(find.text('At reorder level'));
      expect(find.text('Order'), findsNothing);
    });
    expect(tester.takeException(), isNull);
  });

  testWidgets('a closed till shows its whole closing time (P19)',
      (tester) async {
    tester.phone(const Size(360, 640));
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
        permissions: ['POS.SESSION.VIEW'],
        answer: (c) => c.path == '/pos/sessions'
            ? [
                {
                  'uid': 'S1',
                  'branchId': '5',
                  'tillName': 'Counter 2',
                  'cashierName': 'A cashier with quite a long name',
                  'branchName': 'A branch with quite a long name',
                  'openedAt': '2026-01-02T06:00:00Z',
                  'closedAt': '2026-01-02T16:00:00Z',
                  'status': 'CLOSED',
                },
              ]
            : null,
      );
      await tester.open(erp, const TillHistoryScreen());
      await tester.until(find.text('Closed ${when('2026-01-02T16:00:00Z')}'));
    });
    expect(tester.takeException(), isNull);
  });

  testWidgets('the stock report counts lines, not items (P24)', (tester) async {
    tester.phone();
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
        permissions: ['STOCK.VIEW'],
        answer: (c) => c.path.startsWith('/stock/')
            ? [
                for (final place in ['1', '2'])
                  {
                    'productId': '1',
                    'productCode': 'A1',
                    'productName': 'Item one',
                    'locationId': place,
                    'quantityOnHand': 4,
                    'onHand': 4,
                  },
              ]
            : null,
      );
      await tester.open(erp, const StockReportScreen());
      await tester.until(find.text('STOCK LINES'));
      expect(find.text('ITEMS'), findsNothing);
    });
  });
}
