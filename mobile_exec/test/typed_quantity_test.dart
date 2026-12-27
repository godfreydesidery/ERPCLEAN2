// P3: a quantity can be typed, with decimals only where the unit takes them.
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:orbix_hq/app/format.dart';
import 'package:orbix_hq/app/theme.dart';
import 'package:orbix_hq/features/receive_goods_screen.dart';
import 'package:orbix_hq/features/stock_adjustment_screen.dart';
import 'package:orbix_hq/services/catalog_service.dart';
import 'package:orbix_hq/widgets/kit.dart';

import 'support/fake_erp.dart';

const _units = [
  {
    'uid': 'U-KG',
    'code': 'KG',
    'name': 'Kilo',
    'dimensionType': 'WEIGHT',
    'fractional': true,
  },
  {
    'uid': 'U-PCS',
    'code': 'PCS',
    'name': 'Piece',
    'dimensionType': 'COUNT',
    'fractional': true,
  },
  {'uid': 'U-X', 'code': 'X', 'name': 'Unsaid', 'fractional': true},
];

const _products = [
  {
    'uid': 'P1',
    'code': 'A1',
    'name': 'Loose item',
    'baseUnitCode': 'KG',
    'baseUnitUid': 'U-KG',
  },
  {
    'uid': 'P2',
    'code': 'A2',
    'name': 'Counted item',
    'baseUnitCode': 'PCS',
    'baseUnitUid': 'U-PCS',
  },
];

Object? _answer(Call c) => switch (c.path) {
      '/products' => _products,
      '/units' => _units,
      '/stock/adjustments/reasons' => [
          {
            'code': 'COUNT_CORRECTION',
            'allowIncrease': true,
            'allowDecrease': true,
          },
        ],
      '/stock/adjustments' => {'uid': 'X'},
      _ => null,
    };

class _Host extends StatefulWidget {
  const _Host({this.negative = false, this.decimals = false});

  final bool negative;
  final bool decimals;

  @override
  State<_Host> createState() => _HostState();
}

class _HostState extends State<_Host> {
  double value = 0;

  @override
  Widget build(BuildContext context) => QtyStepper(
        value: value,
        allowNegative: widget.negative,
        allowDecimals: widget.decimals,
        unit: 'KG',
        onChanged: (v) => setState(() => value = v),
      );
}

final _box = find.descendant(
    of: find.byType(QtyStepper), matching: find.byType(TextField));

void main() {
  Future<_HostState> host(WidgetTester tester, _Host w) async {
    await tester.pumpWidget(MaterialApp(
      theme: buildHqTheme(),
      home: Scaffold(body: Center(child: w)),
    ));
    return tester.state<_HostState>(find.byType(_Host));
  }

  testWidgets('typed whole numbers; decimals and minus refused',
      (tester) async {
    final s = await host(tester, const _Host());
    await tester.enterText(_box, '250');
    expect(s.value, 250);
    await tester.enterText(_box, '2.5');
    expect(s.value, 250, reason: 'a counted unit takes no part quantity');
    await tester.enterText(_box, '-3');
    expect(s.value, 250);
    await tester.tap(find.byIcon(Icons.add_rounded));
    await tester.pump();
    expect(s.value, 251);
    expect(find.text('251'), findsOneWidget);
  });

  testWidgets('decimals and negatives where allowed; buttons still step',
      (tester) async {
    final s = await host(tester, const _Host(negative: true, decimals: true));
    await tester.enterText(_box, '-2,5');
    expect(s.value, -2.5);
    await tester.tap(find.byIcon(Icons.remove_rounded));
    await tester.pump();
    expect(s.value, -3.5);
    expect(find.text('-3.5'), findsOneWidget);
    await tester.enterText(_box, '');
    expect(s.value, 0);
  });

  testWidgets('minus stops at zero when negatives make no sense',
      (tester) async {
    final s = await host(tester, const _Host(decimals: true));
    await tester.enterText(_box, '0.5');
    await tester.pump();
    await tester.tap(find.byIcon(Icons.remove_rounded));
    await tester.pump();
    expect(s.value, 0);
  });

  test('exactQty does not round a part quantity away', () {
    expect(exactQty(0.125), '0.125');
    expect(exactQty(1200), '1,200');
    expect(exactQty(-2.5), '-2.5');
    expect(exactQty(0), '0');
  });

  test('only a weighed or measured unit takes decimals', () {
    expect([for (final u in _units) UnitRef.fromJson(u).measured],
        [true, false, false]);
  });

  testWidgets('an adjustment posts the typed negative quantity',
      (tester) async {
    tester.phone();
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
          permissions: ['STOCK.ADJUST', 'STOCK.VIEW'], answer: _answer);
      await tester.open(erp, const StockAdjustmentScreen());
      await tester.tap(find.text('Tap to choose an item'));
      await tester.until(find.widgetWithText(ListTile, 'Loose item'));
      await tester.tap(find.widgetWithText(ListTile, 'Loose item'));
      await tester.until(find.text('Adjust by'));
      await tester.enterText(_box, '-1.125');
      await tester.pump();
      expect(find.text('-1.125 KG'), findsOneWidget);
      tester
          .widget<HqDropdown>(find.byType(HqDropdown))
          .onChanged('Stock count correction');
      await tester.pump();
      await tester.tap(find.text('Post adjustment'));
      await tester.until(find.text('Adjustment posted'));
      final body = erp
          .to('/stock/adjustments')
          .singleWhere((c) => c.method == 'POST')
          .body! as Map;
      expect(body['quantity'], -1.125);
    });
    expect(tester.takeException(), isNull);
  });

  testWidgets('goods received in a counted unit take a typed whole number',
      (tester) async {
    tester.phone();
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
          permissions: ['PURCHASE.RECEIVE.DIRECT'], answer: _answer);
      await tester.open(erp, const ReceiveGoodsScreen());
      await tester.tap(find.text('Add an item'));
      await tester.until(find.widgetWithText(ListTile, 'Counted item'));
      await tester.tap(find.widgetWithText(ListTile, 'Counted item'));
      await tester.until(find.byType(QtyStepper));
      expect(tester.widget<QtyStepper>(find.byType(QtyStepper)).allowDecimals,
          isFalse);
      await tester.enterText(_box, '144');
      await tester.pump();
      expect(tester.widget<QtyStepper>(find.byType(QtyStepper)).value, 144);
    });
    expect(tester.takeException(), isNull);
  });
}
