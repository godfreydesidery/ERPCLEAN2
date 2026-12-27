// Quick sale charges what the till charges: offers and quantity prices, one
// row for the colours and sizes of an item, and what only the till can take.
import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:orbix_hq/features/quick_sale_screen.dart';
import 'package:orbix_hq/services/quick_sale_service.dart';
import 'package:orbix_hq/services/receipt_printer.dart';

import 'support/fake_erp.dart';

const _permissions = ['POS.SESSION.VIEW', 'POS.SALE.CREATE'];

const _till = {
  'canSell': true,
  'currency': 'TZS',
  'walkInCustomerId': '9',
  'walkInCustomerUid': 'WALK',
  'walkInCustomerName': 'Walk-in customer',
  'tillName': 'Phone till',
  'sessionUid': 'S1',
  'salesCount': 0,
  'salesTotal': 0,
};

Map<String, Object?> _item(
  String n, {
  String? name,
  String? group,
  List<(String, String, int)> attributes = const [],
  String? medicine,
}) => {
  'id': n,
  'uid': 'P$n',
  'code': 'C$n',
  'name': name ?? 'Item $n',
  'baseUnitUid': 'U1',
  'baseUnitCode': 'PCS',
  if (group != null) ...{
    'variantGroupUid': 'G1',
    'variantGroupName': group,
    'attributes': [
      for (final (a, v, o) in attributes)
        {'name': a, 'value': v, 'sortOrder': o},
    ],
  },
  if (medicine != null) 'medicine': {'medicineClass': medicine},
};

/// A 10% offer on every line of two or more at 1,000 each.
Map<String, Object?> _quoted(Call c, {num off = 0.1, bool enabled = true}) {
  final lines = (c.body! as Map)['lines'] as List;
  final rows = [
    for (final l in lines.cast<Map<String, Object?>>())
      () {
        final q = l['quantity']! as num;
        final saving = q >= 2 ? q * 1000 * off : 0;
        return {
          'productId': l['productId'],
          'quantity': q,
          'priceInclusive': true,
          'offerName': saving > 0 ? 'Buy more' : null,
          'offerDiscount': saving,
          'net': q * 1000 - saving,
          'vat': 0,
          'gross': q * 1000 - saving,
        };
      }(),
  ];
  num sum(String k) => rows.fold(0, (s, r) => s + (r[k]! as num));
  return {
    'offersEnabled': enabled,
    'offersVersion': 1,
    'pricedAt': '2026-01-02T06:00:00Z',
    'lines': rows,
    'offerSaving': sum('offerDiscount'),
    'gross': sum('gross'),
  };
}

FutureOr<Object?> Function(Call) _erp({
  List<Map<String, Object?>>? items,
  bool offers = true,
  Object? Function(Call)? quote,
  Object? Function(Call)? sale,
  Object? Function(Call)? other,
}) =>
    (c) =>
        other?.call(c) ??
        switch (c.path) {
          '/pos/mobile-till' => _till,
          '/units' => [
            {'id': '1', 'uid': 'U1', 'code': 'PCS'},
          ],
          '/products' => items ?? [_item('1')],
          '/product-prices/resolve' => [
            for (final u in (c.body! as Map)['productUids'] as List)
              {
                'productUid': u,
                'amount': 1000,
                'currency': 'TZS',
                'vatInclusive': true,
                'status': 'RESOLVED',
              },
          ],
          '/pos/offers' => {'offersEnabled': offers},
          '/pos/sales/quote' => (quote ?? _quoted)(c),
          '/pos/sales' => (sale ?? (_) => const Refuse(422))(c),
          _ => null,
        };

Future<void> _run(
  WidgetTester tester,
  FutureOr<Object?> Function(Call) answer,
  Future<void> Function(FakeErp erp) body, {
  List<String> permissions = _permissions,
}) async {
  tester.phone(const Size(360, 800));
  await tester.runAsync(() async {
    final erp = await FakeErp.start(permissions: permissions, answer: answer);
    await tester.open(erp, const QuickSaleScreen());
    await tester.until(find.byType(TextField));
    await body(erp);
  });
  expect(tester.takeException(), isNull);
}

Future<void> _addTwo(WidgetTester tester) async {
  await tester.enterText(find.byType(TextField).first, 'item');
  await tester.until(find.text('Item 1'));
  await tester.tap(find.text('Item 1'));
  await tester.until(find.byTooltip('One more Item 1'));
  await tester.tap(find.byTooltip('One more Item 1'));
  await tester.pump();
}

Future<void> _pay(WidgetTester tester) async {
  await tester.tap(find.widgetWithText(FilledButton, 'Charge'));
  await tester.until(find.text('Complete sale'));
  await tester.tap(find.text('Complete sale'));
}

void main() {
  testWidgets('the basket shows the offer and the sale sends its total', (
    tester,
  ) async {
    await _run(tester, _erp(), (erp) async {
      await _addTwo(tester);
      await tester.until(find.text('Buy more: saves TZS 200'));
      expect(find.text('TZS 1,800'), findsOneWidget);
      expect(find.text('1 item · Saves TZS 200'), findsOneWidget);
      final asked = erp.to('/pos/sales/quote').last.body! as Map;
      expect(asked['sessionUid'], 'S1');
      expect(asked['customerId'], '9');

      await _pay(tester);
      await tester.until(find.text('Complete sale'), gone: true);
      final sent = erp.to('/pos/sales').single.body! as Map;
      expect(sent['offersVersion'], 1);
      expect(sent['expectedTotal'], 1800);
      expect(sent['pricedAt'], '2026-01-02T06:00:00Z');
    });
  });

  testWidgets('a changed price is refused, shown again and sent next time', (
    tester,
  ) async {
    var off = 0.1;
    await _run(
      tester,
      _erp(
        quote: (c) => _quoted(c, off: off),
        sale: (_) => const Refuse(
          422,
          'The price has changed. Check the new total with the customer.',
          {'code': 'REJECTED', 'errorCode': 'PRICE_CHANGED'},
        ),
      ),
      (erp) async {
        await _addTwo(tester);
        await tester.until(find.text('TZS 1,800'));
        off = 0;
        await _pay(tester);
        await tester.until(find.textContaining('The price has changed'));
        await tester.until(find.text('TZS 2,000'));
        expect(find.textContaining('Buy more'), findsNothing);
        // The message lies over the Charge button for a few seconds.
        ScaffoldMessenger.of(tester.element(find.byType(TextField).first))
            .clearSnackBars();
        await tester.until(find.byType(SnackBar), gone: true);
        await _pay(tester);
        await tester.until(find.text('Complete sale'), gone: true);
        expect(
          [for (final c in erp.to('/pos/sales')) (c.body! as Map)['expectedTotal']],
          [1800, 2000],
        );
      },
    );
  });

  testWidgets('without the offer price nothing is charged', (tester) async {
    await _run(tester, _erp(quote: (_) => const Refuse(500, 'Try later.')), (
      erp,
    ) async {
      await _addTwo(tester);
      await tester.until(find.text('Try again'));
      await tester.tap(find.widgetWithText(FilledButton, 'Charge'));
      await Future<void>.delayed(const Duration(milliseconds: 200));
      await tester.pump(const Duration(milliseconds: 400));
      expect(find.text('Complete sale'), findsNothing);
      expect(erp.to('/pos/sales'), isEmpty);
    });
  });

  testWidgets('a company without offers sells as before', (tester) async {
    await _run(tester, _erp(offers: false), (erp) async {
      await _addTwo(tester);
      await tester.until(find.text('TZS 2,000'));
      await _pay(tester);
      await tester.until(find.text('Complete sale'), gone: true);
      final sent = erp.to('/pos/sales').single.body! as Map;
      expect(sent.containsKey('offersVersion'), isFalse);
      expect(sent.containsKey('expectedTotal'), isFalse);
      expect(erp.to('/pos/sales/quote'), isEmpty);
    });
  });

  testWidgets('colours and sizes are one row with a picker', (tester) async {
    final shirts = [
      _item('1', name: 'Shirt black M', group: 'Shirt', attributes: [
        ('Colour', 'Black', 2),
        ('Size', 'M', 1),
      ]),
      _item('2', name: 'Shirt white M', group: 'Shirt', attributes: [
        ('Colour', 'White', 1),
        ('Size', 'M', 1),
      ]),
      _item('3', name: 'Shirt box'),
    ];
    await _run(
      tester,
      _erp(
        items: shirts,
        offers: false,
        other: (c) => switch (c.path) {
          '/product-variant-groups/uid/G1/sellable' => shirts.take(2).toList(),
          '/stock/on-hand' => [
            {'productCode': 'C2', 'quantity': 3, 'locationUid': 'A'},
            {'productCode': 'C2', 'quantity': 2, 'locationUid': 'B'},
          ],
          _ => null,
        },
      ),
      (erp) async {
        await tester.enterText(find.byType(TextField).first, 'shirt');
        await tester.until(find.text('Choose the colour or size'));
        expect(find.text('Shirt'), findsOneWidget);
        expect(find.text('Shirt box'), findsOneWidget);
        expect(find.text('Shirt black M'), findsNothing);

        await tester.tap(find.text('Shirt'));
        await tester.until(find.text('Black, M'));
        await tester.until(find.text('5 PCS in stock'));
        expect(find.text('Size'), findsNothing, reason: 'only one size');
        expect(
          tester.getTopLeft(find.widgetWithText(ChoiceChip, 'White')).dx,
          lessThan(
            tester.getTopLeft(find.widgetWithText(ChoiceChip, 'Black')).dx,
          ),
          reason: 'the order the office gave them',
        );
        await tester.tap(find.widgetWithText(ChoiceChip, 'White'));
        await tester.pump();
        expect(find.text('Black, M'), findsNothing);
        await tester.tap(find.text('White, M'));
        await tester.until(find.byTooltip('One more Shirt white M'));
      },
      permissions: [..._permissions, 'STOCK.VIEW'],
    );
  });

  testWidgets('a prescription medicine is sent to the till before payment', (
    tester,
  ) async {
    await _run(
      tester,
      _erp(
        items: [_item('1', medicine: 'PRESCRIPTION')],
        offers: false,
        other: (c) => c.path == '/pharmacy/policy'
            ? {'prescriptionAction': 'REQUIRE'}
            : null,
      ),
      (erp) async {
        await _addTwo(tester);
        await tester.tap(find.widgetWithText(FilledButton, 'Charge'));
        await tester.until(find.textContaining('Sell it at the till'));
        expect(find.text('Complete sale'), findsNothing);
      },
    );
  });

  testWidgets('points and vouchers are pointed to the till', (tester) async {
    await _run(
      tester,
      _erp(
        items: [_item('1', medicine: 'PRESCRIPTION')],
        offers: false,
        other: (c) => switch (c.path) {
          '/pos/rewards' => {'pointsEnabled': true, 'vouchersEnabled': true},
          '/pharmacy/policy' => {'prescriptionAction': 'RECORD'},
          _ => null,
        },
      ),
      (erp) async {
        await _addTwo(tester);
        await tester.tap(find.widgetWithText(FilledButton, 'Charge'));
        await tester.until(
          find.text('To pay with points or a gift voucher, use the till.'),
        );
      },
    );
  });

  test('a code typed in full is that product, not its group', () {
    QsProduct p(String n) => QsProduct.fromJson(_item(n, group: 'Shirt'));
    final both = collapseVariants([p('1'), p('2')], 'shirt');
    expect([for (final r in both.rows) r.uid], ['P1']);
    expect(both.groups, {'P1'});
    final exact = collapseVariants([p('1'), p('2')], 'c2');
    expect([for (final r in exact.rows) r.uid], ['P1', 'P2']);
    expect(exact.groups, isEmpty);
  });

  test('the saving is read with VAT, and the receipt names the offer', () {
    final line = QsQuotedLine.fromJson({
      'quantity': 2,
      'priceInclusive': false,
      'offerName': 'Buy more',
      'offerDiscount': 100,
      'net': 900,
      'vat': 162,
      'gross': 1062,
    });
    expect(line.offerSaving, closeTo(118, 1e-9));
    final text = receiptText(
      QsReceipt(
        invoiceUid: 'I1',
        invoiceNumber: 'SI-1',
        total: 1062,
        vat: 162,
        currency: 'TZS',
        tender: QsTender.cash,
        tendered: 1062,
        customerName: 'Walk-in customer',
        lines: [
          QsReceiptLine(
            name: 'Item 1',
            quantity: 2,
            unitCode: 'PCS',
            amount: 1062,
            offer: (name: 'Buy more', saving: line.offerSaving),
          ),
        ],
        offerSaving: line.offerSaving,
        at: DateTime(2026),
      ),
    );
    expect(text, matches(RegExp(r'Buy more +118')));
    expect(text, matches(RegExp(r'You saved +118')));
  });
}
