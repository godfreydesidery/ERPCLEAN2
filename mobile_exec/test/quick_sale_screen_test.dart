// P4 to P7 and P23: prices beside the search results, a shift left open on
// another till, closing one's own till, and counting blind.
import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:orbix_hq/features/close_till_screen.dart';
import 'package:orbix_hq/features/quick_sale_screen.dart';
import 'package:orbix_hq/features/till_report_screen.dart';
import 'package:orbix_hq/services/operations_service.dart';

import 'support/fake_erp.dart';

const _permissions = [
  'POS.SESSION.VIEW',
  'POS.SESSION.OPEN',
  'POS.SESSION.CLOSE',
];

Map<String, Object?> _till({bool open = true}) => {
  'canSell': true,
  'currency': 'TZS',
  'walkInCustomerId': '9',
  'walkInCustomerUid': 'WALK',
  'walkInCustomerName': 'Walk-in customer',
  'tillName': 'Phone till',
  if (open) 'sessionUid': 'S1',
  'salesCount': 1,
  'salesTotal': 12345678,
};

Map<String, Object?> _product(String n) => {
  'id': n,
  'uid': 'P$n',
  'code': 'C$n',
  'name': 'Item $n',
  'baseUnitUid': 'U1',
  'baseUnitCode': 'PCS',
};

Map<String, Object?> _session(String uid, String cashier) => {
  'uid': uid,
  'tillName': 'Counter 2',
  'cashierId': cashier,
  'cashierName': 'Cashier $cashier',
  'openedAt': '2026-01-02T06:00:00Z',
  'status': 'OPEN',
};

/// [resolve] answers the price read for the uids asked.
FutureOr<Object?> Function(Call) _erp({
  required FutureOr<Object?> Function(List<Object?> uids) resolve,
}) =>
    (c) => switch (c.path) {
      '/pos/mobile-till' => _till(),
      '/units' => [
        {'id': '1', 'uid': 'U1', 'code': 'PCS'},
      ],
      '/products' =>
        c.query['q'] == 'two'
            ? [_product('2')]
            : [_product('1'), _product('3')],
      '/product-prices/resolve' => resolve(
        (c.body! as Map)['productUids'] as List,
      ),
      _ => null,
    };

Map<String, Object?> _price(Object? uid, num amount, {bool vat = true}) => {
  'productUid': uid,
  'amount': amount,
  'currency': 'TZS',
  'vatInclusive': vat,
  'status': 'RESOLVED',
};

Future<void> _settle(WidgetTester tester, [int turns = 12]) async {
  for (var i = 0; i < turns; i++) {
    await Future<void>.delayed(const Duration(milliseconds: 40));
    await tester.pump(const Duration(milliseconds: 100));
  }
}

void main() {
  testWidgets('results show their price and what is in the basket', (
    tester,
  ) async {
    tester.phone(const Size(360, 640));
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
        permissions: _permissions,
        answer: _erp(
          resolve: (uids) => [
            for (final u in uids)
              if (u == 'P1') _price(u, 1500, vat: false),
            {'productUid': 'P3', 'status': 'NO_PRICE'},
          ],
        ),
      );
      await tester.open(erp, const QuickSaleScreen());
      await tester.until(find.text('1 sale · TZS 12,345,678'));
      expect(
        erp.to('/product-prices/resolve'),
        isEmpty,
        reason: 'nothing is on show yet',
      );

      await tester.enterText(find.byType(TextField).first, 'item');
      await tester.until(find.text('Item 1'));
      await tester.until(find.text('TZS 1,500'));
      expect(find.text('+ VAT'), findsOneWidget);
      expect(find.text('Item 3'), findsOneWidget);
      expect(
        find.text('TZS 0'),
        findsOneWidget,
        reason: 'only the empty basket total, never a made-up price',
      );
      final ask = erp.to('/product-prices/resolve').single.body! as Map;
      expect(ask['productUids'], ['P1', 'P3']);
      expect(ask['currency'], 'TZS');
      expect(
        ask.containsKey('customerUid'),
        isFalse,
        reason: 'the walk-in customer is priced as the basket prices it',
      );

      await tester.tap(find.text('Item 1'));
      await tester.until(find.text('Tap an item to add it'), gone: true);
      await tester.enterText(find.byType(TextField).first, 'item');
      await tester.until(find.text('1 PCS in the basket'));
    });
    expect(tester.takeException(), isNull);
  });

  testWidgets('a failed price read shows no price and keeps the items', (
    tester,
  ) async {
    tester.phone(const Size(360, 640));
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
        permissions: _permissions,
        answer: _erp(resolve: (_) => const Refuse(500)),
      );
      await tester.open(erp, const QuickSaleScreen());
      await tester.until(find.byType(TextField));
      await tester.enterText(find.byType(TextField).first, 'item');
      await tester.until(find.text('Item 1'));
      await _settle(tester);
      expect(find.text('Item 1'), findsOneWidget);
      expect(
        find.textContaining('TZS'),
        findsNWidgets(2),
        reason: 'the shift total and the basket total only',
      );
    });
    expect(tester.takeException(), isNull);
  });

  testWidgets('a late answer for an older search is ignored', (tester) async {
    tester.phone(const Size(360, 640));
    await tester.runAsync(() async {
      final slow = Completer<void>();
      final erp = await FakeErp.start(
        permissions: _permissions,
        answer: _erp(
          resolve: (uids) async {
            if (uids.contains('P1')) {
              await slow.future;
              // The older answer also names the item now on screen.
              return [_price('P1', 1111), _price('P2', 1111)];
            }
            return [_price('P2', 2222)];
          },
        ),
      );
      await tester.open(erp, const QuickSaleScreen());
      await tester.until(find.byType(TextField));
      await tester.enterText(find.byType(TextField).first, 'item');
      // The rows do not wait for the prices.
      await tester.until(find.text('Item 1'));
      await tester.enterText(find.byType(TextField).first, 'two');
      await tester.until(find.text('TZS 2,222'));
      slow.complete();
      await _settle(tester);
      expect(find.text('TZS 2,222'), findsOneWidget);
      expect(find.text('TZS 1,111'), findsNothing);
    });
    expect(tester.takeException(), isNull);
  });

  testWidgets('says which till is open and offers to close it', (tester) async {
    tester.phone(const Size(360, 900));
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
        permissions: _permissions,
        userId: '7',
        answer: (c) => switch (c.path) {
          '/pos/mobile-till' => _till(open: false),
          '/pos/sessions' => [_session('SX', '8'), _session('SY', '7')],
          '/pos/sessions/uid/SY' => _session('SY', '7'),
          '/pos/sessions/uid/SY/x-read' => {'tillName': 'Counter 2'},
          _ => null,
        },
      );
      await tester.open(erp, const QuickSaleScreen());
      await tester.until(find.textContaining('still open on Counter 2'));
      await tester.tap(find.text('Close Counter 2'));
      await tester.until(find.byType(CloseTillScreen));
      expect(find.textContaining('This ends your shift'), findsOneWidget);
      expect(erp.to('/pos/sessions/uid/SY/x-read'), hasLength(1));
    });
    expect(tester.takeException(), isNull);
  });

  testWidgets('someone else\'s open shift is not offered; a refusal stays', (
    tester,
  ) async {
    tester.phone(const Size(360, 900));
    await tester.runAsync(() async {
      final erp = await FakeErp.start(
        permissions: _permissions,
        userId: '7',
        answer: (c) => switch (c.path) {
          '/pos/mobile-till' => _till(open: false),
          '/pos/mobile-till/open' || '/pos/mobile-till/session' => const Refuse(
            409,
            'You already have a shift open on Counter 9.',
          ),
          '/pos/sessions' => [_session('SX', '8')],
          _ => null,
        },
      );
      await tester.open(erp, const QuickSaleScreen());
      await tester.until(find.widgetWithText(FilledButton, 'Start selling'));
      expect(find.textContaining('still open'), findsNothing);
      await tester.tap(find.widgetWithText(FilledButton, 'Start selling'));
      await tester.until(find.textContaining('open on Counter 9'));
      await _settle(tester, 4);
      expect(find.textContaining('open on Counter 9'), findsOneWidget);
      expect(find.byType(SnackBar), findsNothing);
    });
    expect(tester.takeException(), isNull);
  });

  group('closing a till', () {
    final shift = SessionRow.fromJson(_session('S1', '8'));
    const sent = {
      'tillName': 'Counter 2',
      'cashierName': 'Cashier 8',
      'openingFloatAmount': 50000,
      'totalSalesAmount': 90000,
      'cashTenderAmount': 70000,
      'totalPayoutsNetAmount': 3000,
    };
    final blind = TillRead.fromJson(sent);
    final seen = TillRead.fromJson({...sent, 'expectedCashAmount': 117000});

    Future<void> show(WidgetTester tester, Widget screen) async {
      tester.phone();
      await tester.runAsync(() async {
        final erp = await FakeErp.start(permissions: _permissions, userId: '7');
        await tester.open(erp, screen);
        await tester.pump();
      });
      expect(tester.takeException(), isNull);
    }

    testWidgets('a blind count shows nothing that adds up to the answer', (
      tester,
    ) async {
      await show(
        tester,
        CloseTillScreen(session: shift, read: blind, ownTill: true),
      );
      for (final label in [
        'Opening float',
        'Cash sales',
        'Paid out',
        'Total takings',
      ]) {
        expect(find.text(label), findsNothing);
      }
      expect(find.textContaining('hidden while you count'), findsOneWidget);
      expect(find.text('What you counted'), findsOneWidget);
    });

    testWidgets('a user who may reconcile keeps the figures', (tester) async {
      await show(tester, CloseTillScreen(session: shift, read: seen));
      expect(find.text('TZS 50,000'), findsOneWidget);
      expect(find.text('TZS 117,000'), findsOneWidget);
      expect(find.textContaining('Closing ends Cashier 8'), findsOneWidget);
    });

    testWidgets('one\'s own till is worded for the cashier', (tester) async {
      await show(
        tester,
        CloseTillScreen(
          session: SessionRow.fromJson(_session('S1', '7')),
          read: seen,
        ),
      );
      expect(find.textContaining('This ends your shift'), findsOneWidget);
      expect(find.textContaining('Cashier 7'), findsNothing);
    });

    test('an X read exported for a blind counter leaves them out too', () {
      final labels = [for (final t in xReadDoc(blind).totals) t.label];
      expect(labels, ['Invoices']);
      expect(xReadDoc(blind).rows, isEmpty);
      expect([
        for (final t in xReadDoc(seen).totals) t.label,
      ], contains('Cash the drawer should hold'));
    });
  });
}
