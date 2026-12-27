// P12, P13, P15: finding a supplier, the stock an adjustment acts on, and what
// a receipt still needs.
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:orbix_hq/features/receive_goods_screen.dart';
import 'package:orbix_hq/features/stock_adjustment_screen.dart';
import 'package:orbix_hq/widgets/kit.dart';

import 'support/fake_erp.dart';

const _products = [
  {
    'uid': 'P1',
    'code': 'A1',
    'name': 'Item one',
    'baseUnitCode': 'PCS',
    'baseUnitUid': 'U-PCS',
  },
];

/// What the adjustment form sent.
final _posted = <Map<String, dynamic>>[];

Object _post(Call c) {
  _posted.add(Map<String, dynamic>.from(c.body as Map));
  return const <String, Object>{};
}

Map<String, Object> _row(String code, String place, num quantity) => {
      'uid': '$code-$place',
      'productCode': code,
      'productName': 'Item',
      'locationUid': 'L-$place',
      'locationName': place,
      'quantity': quantity,
    };

Finder _field(String label) => find.descendant(
    of: find.widgetWithText(HqField, label), matching: find.byType(TextField));

void main() {
  Future<void> adjust(
    WidgetTester tester, {
    required List<Map<String, Object>> rows,
    List<String> permissions = const ['STOCK.ADJUST', 'STOCK.VIEW'],
    bool fails = false,
    required Future<void> Function() check,
  }) async {
    tester.phone();
    _posted.clear();
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
        permissions: permissions,
        answer: (c) => switch (c.path) {
          '/products' => _products,
          '/stock/on-hand' => fails ? const Refuse(500) : rows,
          '/stock/on-hand/by-product/uid/P1' => [
              for (final p in ['Shop', 'Store'])
                {'locationUid': 'L-$p', 'locationCode': p.toUpperCase()},
              {'locationUid': 'L-Road', 'locationCode': 'TRANSIT-MAIN'},
            ],
          '/stock/adjustments' => _post(c),
          '/stock/adjustments/reasons' => [
              {
                'code': 'COUNT_CORRECTION',
                'allowIncrease': true,
                'allowDecrease': true,
              },
            ],
          _ => null,
        },
      );
      await tester.open(erp, const StockAdjustmentScreen());
      await tester.tap(find.text('Tap to choose an item'));
      await tester.until(find.widgetWithText(ListTile, 'Item one'));
      await tester.tap(find.widgetWithText(ListTile, 'Item one'));
      await tester.until(find.text('Adjust by'));
      for (var i = 0; i < 8; i++) {
        await Future<void>.delayed(const Duration(milliseconds: 25));
        await tester.pump();
      }
      await check();
    });
    expect(tester.takeException(), isNull);
  }

  testWidgets('shows the stock now and after, skipping goods in transit',
      (tester) async {
    await adjust(tester, rows: [
      _row('A1', 'Shop', 12),
      _row('A1', 'Store', 0),
      _row('A1', 'Road', 50),
      // Another item whose code merely contains the one searched for.
      _row('A10', 'Shop', 999),
    ], check: () async {
      await tester.until(find.text('On hand now'));
      expect(find.text('12 PCS'), findsNWidgets(2));
      await tester.tap(find.text('-10'));
      await tester.pump();
      expect(find.text('After this change'), findsOneWidget);
      expect(find.text('2 PCS'), findsOneWidget);
      expect(find.text('Shop'), findsOneWidget);
    });
  });

  testWidgets('only goods in transit means nothing to correct yet',
      (tester) async {
    await adjust(tester, rows: [_row('A1', 'Road', 50)], check: () async {
      await tester.until(find.text('On hand now'));
      expect(find.text('50 PCS'), findsNothing);
      expect(find.text('0 PCS'), findsWidgets);
    });
  });

  testWidgets('an item in two places asks which one and adjusts it there',
      (tester) async {
    await adjust(tester, rows: [_row('A1', 'Shop', 12), _row('A1', 'Store', 5)],
        check: () async {
      await tester.until(find.textContaining('more than one place'));
      expect(find.text('On hand now'), findsNothing);

      FilledButton post() => tester.widget<FilledButton>(
          find.widgetWithText(FilledButton, 'Post adjustment'));
      await tester.tap(find.text('+1'));
      await tester.pump();
      await tester.ensureVisible(find.text('Why is the quantity changing?'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Why is the quantity changing?'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Stock count correction').last);
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(find.text('Post adjustment'), 200,
          scrollable: find.byType(Scrollable).first);
      expect(post().onPressed, isNull, reason: 'no place picked yet');

      await tester.scrollUntilVisible(find.textContaining('Which one?'), -200,
          scrollable: find.byType(Scrollable).first);
      await tester.tap(find.textContaining('Which one?'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Store: 5 PCS').last);
      await tester.pumpAndSettle();
      expect(find.text('On hand now'), findsOneWidget);
      expect(find.text('5 PCS'), findsOneWidget);
      expect(find.text('6 PCS'), findsOneWidget);

      await tester.scrollUntilVisible(find.text('Post adjustment'), 200,
          scrollable: find.byType(Scrollable).first);
      expect(post().onPressed, isNotNull);
      await tester.tap(find.text('Post adjustment'));
      await tester.until(find.text('Adjustment posted'));
      expect(find.textContaining('Store'), findsWidgets);
    });
    final sent = _posted.single;
    expect(sent['locationUid'], 'L-Store');
    expect(sent['quantity'], 1);
  });

  testWidgets('no figure when stock could not be read', (tester) async {
    await adjust(tester, rows: const [], fails: true, check: () async {
      expect(find.text('Change to post'), findsOneWidget);
      expect(find.text('On hand now'), findsNothing);
    });
  });

  testWidgets('no figure for a user who may not see stock', (tester) async {
    await adjust(tester,
        rows: [_row('A1', 'Shop', 12)],
        permissions: ['STOCK.ADJUST'], check: () async {
      expect(find.text('On hand now'), findsNothing);
    });
  });

  testWidgets('a receipt says what is missing, searches suppliers and sends '
      'the typed cost', (tester) async {
    tester.phone(const Size(360, 1600));
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
        permissions: ['PURCHASE.RECEIVE.DIRECT'],
        answer: (c) => switch (c.path) {
          '/products' => _products,
          '/suppliers' => [
              {
                'uid': 'S-${c.query['q'] ?? ''}',
                'name': 'Supplier ${c.query['q'] ?? 'first'}',
                'displayName': 'Supplier ${c.query['q'] ?? 'first'}',
              },
            ],
          '/goods-receipts/direct' => {'uid': 'G1'},
          _ => null,
        },
      );
      await tester.open(erp, const ReceiveGoodsScreen());
      expect(find.text('Still needed: choose a supplier, add an item.'),
          findsOneWidget);

      await tester.tap(find.text('Tap to choose a supplier'));
      await tester.until(find.byType(HqSearchField));
      await tester.enterText(
          find.descendant(
              of: find.byType(HqSearchField), matching: find.byType(TextField)),
          'zed');
      await tester.until(find.widgetWithText(ListTile, 'Supplier zed'));
      await tester.tap(find.widgetWithText(ListTile, 'Supplier zed'));
      await tester.until(find.byType(HqSearchField), gone: true);
      expect(find.text('Still needed: add an item.'), findsOneWidget);

      await tester.tap(find.text('Add an item'));
      await tester.until(find.widgetWithText(ListTile, 'Item one'));
      await tester.tap(find.widgetWithText(ListTile, 'Item one'));
      await tester.until(find.text('Cost per PCS'));
      expect(find.textContaining('Still needed'), findsNothing);
      expect(find.textContaining('zero cost'), findsOneWidget);

      await tester.enterText(_field('Cost per PCS'), '1500.50');
      await tester.pump();
      expect(find.textContaining('zero cost'), findsNothing);

      final box = find.descendant(
          of: find.byType(QtyStepper), matching: find.byType(TextField));
      await tester.enterText(box, '0');
      await tester.pump();
      expect(find.text('Still needed: type how many Item one.'),
          findsOneWidget);
      await tester.enterText(box, '40');
      await tester.pump();
      await tester.tap(find.text('Receive into stock'));
      await tester.until(find.text('Goods received'));

      final body = erp.to('/goods-receipts/direct').single.body! as Map;
      final line = (body['lines'] as List).single as Map;
      expect(body['supplierUid'], 'S-zed');
      expect(line['receivedQty'], 40);
      expect(line['unitCostAmount'], 1500.5);
    });
    expect(tester.takeException(), isNull);
  });
}
