import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_client.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/features/payment/pending_sale_recovery.dart';
import 'package:pos_app/features/receipt/receipt_view.dart';
import 'package:pos_app/features/receipt/refund_slip_text.dart';
import 'package:pos_app/features/session/session_menu.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/auth.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/context.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/parties.dart';
import 'package:pos_app/models/pos.dart';
import 'package:pos_app/models/sale.dart';
import 'package:pos_app/models/sale_exchange.dart';
import 'package:pos_app/models/sale_return.dart';
import 'package:pos_app/services/sale_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/pending_sale_store.dart';
import 'package:pos_app/state/providers.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// ERP ADR-0080: items taken back on a later shift, goods that come back
/// damaged, and exchanges. The same-shift return stays in
/// `pos_item_return_test.dart`.
void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));
  const cashier = {Perms.saleVoid, Perms.saleCreate};
  const supervisor = {'SALES.INVOICE.VOID', Perms.saleCreate};

  group('what is sent to the server', () {
    test('the later-shift read names the till\'s own shift', () async {
      final api = _Api(getAnswer: _summary());
      final got = await SaleService(api).getReturnsForShift('INV-UID', sessionUid: 'S-7');
      expect(api.path, '/pos/sales/uid/INV-UID/returns');
      expect(api.query, {'sessionUid': 'S-7'});
      expect(got.refundSessionUid, 'S-7');
      expect(got.damagedAllowed, isTrue);
    });

    test('an older server says nothing about damaged goods or the paying shift', () {
      final j = _summary()
        ..remove('damagedAllowed')
        ..remove('refundSessionUid');
      final d = PosSaleReturns.fromJson(j);
      expect(d.damagedAllowed, isNull);
      expect(d.refundSessionUid, isNull);
    });

    test('an exchange carries its key and reads the money back', () async {
      final api = _Api(postAnswer: _exchangeJson(newTotal: 1770, cash: 410));
      final ex = await SaleService(api)
          .exchangeItems('INV-UID', {'items': {}, 'sale': {}}, idempotencyKey: 'k1');
      expect(api.path, '/pos/sales/uid/INV-UID/exchanges');
      expect(api.key, 'k1');
      expect(ex.difference, 590);
      expect(ex.cashToHand, 410);
      expect(ex.itemReturn.isExchange, isTrue);
    });

    test('the search for older sales asks for any day', () async {
      final api = _Api(getAnswer: [_invoiceJson('A')]);
      final got = await SaleService(api).searchSales('1', query: 'SI-1', page: 2);
      expect(api.path, '/sales-invoices');
      expect(api.query, {'companyId': '1', 'q': 'SI-1', 'page': 2, 'size': 100});
      expect(got.single.branchId, '1');
    });
  });

  group('a sale of an earlier shift', () {
    testWidgets('a cashier may return its items when the server allows it, never reverse it',
        (t) async {
      final sales = _Sales();
      await _open(t, sales, cashier);
      expect(sales.asked, ['S-7']);
      expect(find.text('Return items'), findsOneWidget);
      expect(find.text('Refund / reverse'), findsNothing);
    });

    testWidgets('nothing is offered while the company keeps the same-shift rule',
        (t) async {
      await _open(
          t, _Sales(summary: _summary(blocked: 'This sale\'s till session is closed.')), cashier);
      expect(find.text('Return items'), findsNothing);
    });

    testWidgets('a colleague\'s sale still open is not offered when the refund would be theirs',
        (t) async {
      await _open(t, _Sales(summary: _summary(paidFrom: 'S-OTHER')), cashier);
      expect(find.text('Return items'), findsNothing);
    });

    testWidgets('the return names this shift and the damaged line', (t) async {
      final sales = _Sales();
      await _openReturn(t, sales, supervisor);
      await t.tap(find.byKey(const Key('return-line-L1')));
      await t.pumpAndSettle();
      await t.tap(find.byKey(const Key('return-damaged-L1')));
      await t.pumpAndSettle();
      await _reason(t);
      await _press(t, 'Return & refund');
      await t.tap(find.text('Return & refund').last);
      await t.pumpAndSettle();

      expect(sales.returned.single, {
        'reason': 'wrong size',
        'sessionUid': 'S-7',
        'lines': [
          {'invoiceLineUid': 'L1', 'qty': 1.0, 'disposition': 'DAMAGED'}
        ],
      });
      await t.pump(const Duration(seconds: 4));
    });
  });

  group('damaged goods', () {
    testWidgets('a branch with nowhere to put them says so, and the line stays sellable',
        (t) async {
      final sales = _Sales(summary: _summary(damagedAllowed: false));
      await _openReturn(t, sales, supervisor);
      await t.tap(find.byKey(const Key('return-line-L1')));
      await t.pumpAndSettle();
      await t.tap(find.byKey(const Key('return-damaged-L1')));
      await t.pumpAndSettle();
      expect(find.textContaining('no quarantine location'), findsOneWidget);
      expect(
          t.widget<FilterChip>(find.byKey(const Key('return-damaged-L1'))).selected, isFalse);
    });

    testWidgets('an older server gets no damaged choice and no exchange', (t) async {
      final old = _summary()
        ..remove('damagedAllowed')
        ..remove('refundSessionUid');
      await _openReturn(t, _Sales(summary: old), supervisor);
      await t.tap(find.byKey(const Key('return-line-L1')));
      await t.pumpAndSettle();
      expect(find.byKey(const Key('return-damaged-L1')), findsNothing);
      expect(find.text('Exchange for the basket'), findsNothing);
    });
  });

  group('exchange', () {
    for (final size in [const Size(1366, 768), const Size(360, 740)]) {
      testWidgets('a dearer item: takes the difference and empties the basket at $size',
          (t) async {
        final sales = _Sales(exchange: _exchangeJson(newTotal: 1770, cash: 410));
        await _openReturn(t, sales, supervisor, size: size, basketPrice: 1770);
        await _tickAndExchange(t);

        expect(find.byKey(const Key('exchange-difference')), findsOneWidget);
        expect(find.text('Customer pays'), findsOneWidget);
        // 1,000 handed over for 590: 410 change.
        await t.enterText(
            find.descendant(
                of: find.byKey(const Key('exchange-cash')), matching: find.byType(EditableText)),
            '1000');
        await t.pumpAndSettle();
        await _press(t, 'Confirm exchange');

        final (body, _) = sales.exchanged.single;
        expect(body['items'], {
          'reason': 'wrong size',
          'sessionUid': 'S-7',
          'lines': [
            {'invoiceLineUid': 'L1', 'qty': 1.0}
          ],
        });
        final sale = body['sale'] as Map<String, dynamic>;
        expect(sale['sessionUid'], 'S-7');
        expect(sale['tenders'], [
          {'tenderType': 'CASH', 'amount': 1000.0}
        ]);
        expect((sale['lines'] as List).single['productId'], 'P9');
        expect(_cart(t).isEmpty, isTrue, reason: 'the basket is sold');

        expect(find.text('Exchange complete'), findsOneWidget);
        expect(find.text('TZS 410.00'), findsOneWidget);
        expect(sales.returned, isEmpty, reason: 'one request, not a return and a sale');
        expect(t.takeException(), isNull);
        await t.pump(const Duration(seconds: 4));
      });
    }

    testWidgets('a cheaper item: asks for no money and says what to give back', (t) async {
      final sales = _Sales(exchange: _exchangeJson(newTotal: 590, cash: 590));
      await _openReturn(t, sales, supervisor, basketPrice: 590);
      await _tickAndExchange(t);
      expect(find.text('Customer receives'), findsOneWidget);
      expect(find.byKey(const Key('exchange-cash')), findsNothing);
      await _press(t, 'Confirm exchange');
      expect((sales.exchanged.single.$1['sale'] as Map).containsKey('tenders'), isFalse);
      expect(find.byKey(const Key('exchange-cash-due')), findsOneWidget);

      await _press(t, 'New receipt');
      expect(find.text('Sale complete'), findsWidgets);
      await t.pump(const Duration(seconds: 4));
    });

    testWidgets('too little cash is refused before anything is sent', (t) async {
      final sales = _Sales();
      await _openReturn(t, sales, supervisor, basketPrice: 1770);
      await _tickAndExchange(t);
      await t.enterText(
          find.descendant(
              of: find.byKey(const Key('exchange-cash')), matching: find.byType(EditableText)),
          '500');
      await t.pumpAndSettle();
      await _press(t, 'Confirm exchange');
      expect(find.textContaining('less than what the customer must pay'), findsOneWidget);
      expect(sales.exchanged, isEmpty);
    });

    testWidgets('mobile money pays exactly the difference, with its reference', (t) async {
      final sales = _Sales(exchange: _exchangeJson(newTotal: 1770, cash: 0));
      await _openReturn(t, sales, supervisor, basketPrice: 1770);
      await _tickAndExchange(t);
      await t.tap(find.byKey(const Key('exchange-pay-MOBILE_MONEY')));
      await t.pumpAndSettle();
      await _press(t, 'Confirm exchange');
      await t.enterText(find.byType(EditableText).last, 'QWE123');
      await t.testTextInput.receiveAction(TextInputAction.done);
      await t.pumpAndSettle();
      expect((sales.exchanged.single.$1['sale'] as Map)['tenders'], [
        {'tenderType': 'MOBILE_MONEY', 'amount': 590.0, 'mobileMoneyRef': 'QWE123'}
      ]);
      expect(find.text('Customer paid the difference'), findsOneWidget);
      await t.pump(const Duration(seconds: 4));
    });

    testWidgets('an empty basket explains what to do first', (t) async {
      final sales = _Sales();
      await _openReturn(t, sales, supervisor);
      await _tickAndExchange(t);
      expect(find.textContaining('Put the new items in the basket first'), findsOneWidget);
      expect(sales.exchanged, isEmpty);
      await t.pump(const Duration(seconds: 4));
    });

    testWidgets('a refusal keeps the basket and shows the server\'s words', (t) async {
      final sales = _Sales(failures: [
        ApiException(statusCode: 422, message: 'Not enough stock of New Widget.')
      ]);
      await _openReturn(t, sales, supervisor, basketPrice: 1180);
      await _tickAndExchange(t);
      expect(find.textContaining('No money changes hands'), findsOneWidget);
      await _press(t, 'Confirm exchange');
      expect(find.text('Not enough stock of New Widget.'), findsOneWidget);
      expect(_cart(t).isEmpty, isFalse);
    });

    testWidgets('no answer: Retry sends the same exchange under the same key', (t) async {
      final sales = _Sales(
          exchange: _exchangeJson(newTotal: 1180, cash: 0),
          failures: [ApiException(statusCode: null, isTimeout: true, message: 'timeout')]);
      await _openReturn(t, sales, supervisor, basketPrice: 1180);
      await _tickAndExchange(t);
      await _press(t, 'Confirm exchange');
      expect(find.textContaining('do not sell the basket again'), findsOneWidget);
      expect(_cart(t).isEmpty, isFalse);

      await _press(t, 'Retry');
      expect(sales.exchanged, hasLength(2));
      expect(sales.exchanged[1].$2, sales.exchanged[0].$2);
      expect(sales.exchanged[1].$1, sales.exchanged[0].$1);
      expect(_cart(t).isEmpty, isTrue);
      await t.pump(const Duration(seconds: 4));
    });
  });

  group('an exchange whose answer was lost', () {
    // Left with Close, then Pay: the same basket must never be sold again.
    Future<_Sales> lose(WidgetTester t, String verdict) async {
      final sales = _Sales(
          exchange: _exchangeJson(newTotal: 1180, cash: 0),
          verdict: verdict,
          failures: [ApiException(statusCode: null, isTimeout: true, message: 'timeout')]);
      await _openReturn(t, sales, supervisor, basketPrice: 1180);
      await _tickAndExchange(t);
      await _press(t, 'Confirm exchange');
      await _press(t, 'Close');
      expect(_cart(t).isEmpty, isFalse);
      expect((await PendingSaleStore().read())!.exchangeOf, 'INV-UID');
      return sales;
    }

    Future<bool> pay(WidgetTester t, List<String> taps) async {
      final context = t.element(find.text('open'));
      bool? clear;
      unawaited(resolvePendingSale(context, _ref).then((v) => clear = v));
      await t.pumpAndSettle();
      for (final tap in taps) {
        await _press(t, tap);
      }
      // Close the receipt that is shown.
      Navigator.of(context, rootNavigator: true).popUntil((r) => r.isFirst);
      await t.pumpAndSettle();
      await t.pump(const Duration(seconds: 5));
      return clear!;
    }

    testWidgets('it went through: the basket is emptied and nothing is paid', (t) async {
      final sales = await lose(t, 'POSTED');
      expect(await pay(t, ['Check sale']), isFalse, reason: 'the payment must not open');
      expect(sales.exchanged, hasLength(1));
      expect(_cart(t).isEmpty, isTrue);
      expect(await PendingSaleStore().read(), isNull);
    });

    testWidgets('it never arrived: completing it repeats the exchange, not a sale', (t) async {
      final sales = await lose(t, 'NEVER_POSTED');
      expect(await pay(t, ['Check sale', 'Complete the sale']), isFalse);
      expect(sales.exchanged, hasLength(2));
      expect(sales.exchanged[1].$2, sales.exchanged[0].$2);
      expect(jsonEncode(sales.exchanged[1].$1), jsonEncode(sales.exchanged[0].$1));
      expect(_cart(t).isEmpty, isTrue);
    });

    testWidgets('a finished or refused exchange leaves nothing to ask about', (t) async {
      final sales = _Sales(
          exchange: _exchangeJson(newTotal: 1180, cash: 0),
          failures: [ApiException(statusCode: 422, message: 'Not enough stock.')]);
      await _openReturn(t, sales, supervisor, basketPrice: 1180);
      await _tickAndExchange(t);
      await _press(t, 'Confirm exchange');
      expect(await PendingSaleStore().read(), isNull);
      await _press(t, 'Exchange for the basket');
      await _press(t, 'Confirm exchange');
      expect(find.text('Exchange complete'), findsOneWidget);
      expect(await PendingSaleStore().read(), isNull);
      await t.pump(const Duration(seconds: 4));
    });
  });

  group('finding an older receipt', () {
    Future<void> openToday(WidgetTester t, _Sales sales) async {
      await _pump(t, sales, cashier, (context, ref) => showTodaysSales(context, ref));
    }

    testWidgets('a number not sold today is looked up on earlier days and opened', (t) async {
      final sales = _Sales(found: [_invoiceJson('OLD')]);
      await openToday(t, sales);
      await t.enterText(find.byKey(const Key('todays-sales-search')), 'inv-old');
      await t.testTextInput.receiveAction(TextInputAction.search);
      await t.pumpAndSettle();
      expect(sales.searched, ['inv-old']);
      expect(sales.opened, ['OLD']);
      expect(find.text('Return items'), findsOneWidget);
    });

    testWidgets('other branches, off-till sales and drafts are left out', (t) async {
      final sales = _Sales(found: [
        _invoiceJson('MINE1'),
        _invoiceJson('MINE2'),
        _invoiceJson('ELSEWHERE')..['branchId'] = '2',
        _invoiceJson('OFFICE')..['posSessionId'] = null,
        _invoiceJson('DRAFT')..['status'] = 'DRAFT',
      ]);
      await openToday(t, sales);
      await _press(t, 'Earlier sales');
      expect(find.textContaining('Type a receipt number'), findsOneWidget);
      await t.enterText(find.byKey(const Key('earlier-sales-search')), 'inv');
      await t.testTextInput.receiveAction(TextInputAction.search);
      await t.pumpAndSettle();
      expect(find.text('INV-MINE1'), findsOneWidget);
      expect(find.text('INV-MINE2'), findsOneWidget);
      expect(find.text('INV-ELSEWHERE'), findsNothing);
      expect(find.text('INV-OFFICE'), findsNothing);
      expect(find.text('INV-DRAFT'), findsNothing);
      expect(find.textContaining('20-11-2026'), findsNWidgets(2));
    });

    testWidgets('nothing found says so', (t) async {
      await openToday(t, _Sales());
      await t.enterText(find.byKey(const Key('todays-sales-search')), 'zzz');
      await t.testTextInput.receiveAction(TextInputAction.search);
      await t.pumpAndSettle();
      expect(find.text('No sale at this branch matches "zzz".'), findsOneWidget);
    });
  });

  group('refund slip', () {
    for (final lang in ['en', 'sw']) {
      for (final width in [32, 48]) {
        test('damaged goods and an exchange fit $width columns in $lang', () {
          final ex = PosExchange.fromJson(_exchangeJson(newTotal: 1770, cash: 410, damaged: true));
          final s = L10n.of(lang);
          final text = buildRefundSlipText(
              ret: ex.itemReturn,
              exchange: ex,
              companyName: 'Test Co',
              branchName: 'HQ',
              width: width,
              strings: s);
          for (final l in text.split('\n')) {
            expect(l.length, lessThanOrEqualTo(width), reason: l);
          }
          expect(text, contains(s.prtDamaged));
          expect(text, contains(s.prtExchange));
          expect(text, contains('INV-NEW'));
          expect(text, contains('410'));
        });
      }
    }

    test('a reprinted exchange never claims the refund was handed over in cash', () {
      final ret = PosSaleReturn.fromJson(
          _exchangeJson(newTotal: 1770, cash: 0)['itemReturn'] as Map<String, dynamic>);
      final text = buildRefundSlipText(
          ret: ret, companyName: 'Test Co', branchName: '', width: 48, copy: true);
      expect(text, matches(RegExp(r'REFUNDED IN:\s+Exchange')));
    });
  });
}

// ------------------------------------------------------------------ steps

Future<void> _open(WidgetTester t, _Sales sales, Set<String> perms,
        {Size size = const Size(1366, 768), double? basketPrice}) =>
    _pump(t, sales, perms,
        (context, ref) => showReceiptSheet(context, ref, _receipt(), reprint: true),
        size: size, basketPrice: basketPrice);

Future<void> _openReturn(WidgetTester t, _Sales sales, Set<String> perms,
    {Size size = const Size(1366, 768), double? basketPrice}) async {
  await _open(t, sales, perms, size: size, basketPrice: basketPrice);
  await _press(t, 'Return items');
}

Future<void> _press(WidgetTester t, String label) async {
  final f = find.text(label).last;
  await t.ensureVisible(f);
  await t.tap(f);
  await t.pumpAndSettle();
}

Future<void> _reason(WidgetTester t) async {
  final field = find.byType(EditableText).last;
  await t.ensureVisible(field);
  await t.enterText(field, 'wrong size');
  await t.pumpAndSettle();
}

Future<void> _tickAndExchange(WidgetTester t) async {
  await t.tap(find.byKey(const Key('return-line-L1')));
  await t.pumpAndSettle();
  await _reason(t);
  await _press(t, 'Exchange for the basket');
}

late ProviderContainer _container;
late WidgetRef _ref;
CartState _cart(WidgetTester t) => _container.read(cartProvider);

Future<void> _pump(WidgetTester t, _Sales sales, Set<String> perms,
    void Function(BuildContext, WidgetRef) open,
    {Size size = const Size(1366, 768), double? basketPrice}) async {
  t.view.physicalSize = size;
  t.view.devicePixelRatio = 1;
  addTearDown(t.view.reset);
  await t.pumpWidget(ProviderScope(
    overrides: [
      appControllerProvider.overrideWith(() => _TestApp(_app(perms))),
      saleServiceProvider.overrideWithValue(sales),
    ],
    child: MaterialApp(
      home: Consumer(
        builder: (context, ref, _) {
          _ref = ref;
          return Scaffold(
            body: Center(
              child: ElevatedButton(
                  onPressed: () => open(context, ref), child: const Text('open')),
            ),
          );
        },
      ),
    ),
  ));
  _container = ProviderScope.containerOf(t.element(find.text('open')));
  if (basketPrice != null) {
    final cart = _container.read(cartProvider.notifier);
    cart.start(
        customer: Customer.fromJson({'id': '5', 'uid': 'C5', 'displayName': 'Walk-in'}),
        currency: 'TZS');
    final unit = Unit.fromJson({'id': 'U1', 'uid': 'U1', 'code': 'PCS', 'name': 'Pieces'});
    cart.addProduct(
        Product.fromJson({'id': 'P9', 'uid': 'P9', 'code': 'NEW', 'name': 'New Widget'}), unit);
    cart.setLinePrice(_container.read(cartProvider).lines.single.localId, basketPrice);
  }
  await t.tap(find.text('open'));
  await t.pumpAndSettle();
}

// ---------------------------------------------------------------- fixtures

Map<String, dynamic> _summary(
        {String? blocked, String paidFrom = 'S-7', bool damagedAllowed = true}) =>
    {
      'invoiceUid': 'INV-UID',
      'invoiceNumber': 'INV-0042',
      'hasReturns': false,
      'returnedGross': 0,
      'returnable': blocked == null,
      'returnBlockedReason': blocked,
      'damagedAllowed': damagedAllowed,
      'refundSessionUid': paidFrom,
      'lines': [
        {
          'invoiceLineUid': 'L1',
          'lineNo': 1,
          'productCode': 'SKU-001',
          'productName': 'Widget',
          'unitName': 'Pieces',
          'qtySold': 1,
          'qtyReturned': 0,
          'qtyRemaining': 1,
          'grossAmount': 1180,
          'grossReturned': 0,
        },
      ],
      'returns': [],
    };

Map<String, dynamic> _returnJson({bool damaged = false, String? exchangedFor}) => {
      'uid': 'RET-1',
      'returnNo': 'PRT-0001',
      'invoiceUid': 'INV-UID',
      'invoiceNumber': 'INV-0042',
      'reason': 'wrong size',
      'netAmount': 1000,
      'discountAmount': 0,
      'vatAmount': 180,
      'grossAmount': 1180,
      'currency': 'TZS',
      'refundTender': 'CASH',
      'createdByName': 'Asha Cashier',
      'createdAt': '2026-11-21T09:14:03.512Z',
      'sessionUid': 'S-7',
      'exchangeInvoiceUid': exchangedFor,
      'lines': [
        {
          'lineNo': 1,
          'invoiceLineUid': 'L1',
          'productName': 'Widget',
          'qtyReturned': 1,
          'grossAmount': 1180,
          'disposition': damaged ? 'DAMAGED' : 'SELLABLE',
        }
      ],
    };

Map<String, dynamic> _exchangeJson(
        {required double newTotal, required double cash, bool damaged = false}) =>
    {
      'itemReturn': _returnJson(damaged: damaged, exchangedFor: 'NEW'),
      'sale': _invoiceJson('NEW')..['grossTotalAmount'] = newTotal,
      'refundAmount': 1180,
      'newSaleTotal': newTotal,
      'difference': newTotal - 1180,
      'cashToHand': cash,
    };

Map<String, dynamic> _invoiceJson(String uid) => {
      'id': uid,
      'uid': uid,
      'invoiceNumber': 'INV-$uid',
      'status': 'FINALISED',
      'customerId': '5',
      'customerName': 'Walk-in',
      'currency': 'TZS',
      'netTotalAmount': 1000,
      'vatTotalAmount': 180,
      'grossTotalAmount': 1180,
      'finalisedAt': DateTime(2026, 11, 20, 12).toUtc().toIso8601String(),
      'posSessionId': '3',
      'branchId': '1',
    };

/// Rung on session 3; the till's own open shift is session 7.
Receipt _receipt([String uid = 'INV-UID']) => Receipt(
      invoice: SalesInvoice.fromJson({..._invoiceJson(uid), 'invoiceNumber': 'INV-0042'}),
      lines: const [],
      payments: const [],
      clientTxnId: 'txn',
      tenderedAmount: null,
    );

class _Api implements ApiClient {
  _Api({this.getAnswer, this.postAnswer});
  final Object? getAnswer;
  final Object? postAnswer;
  String? path;
  String? key;
  Map<String, dynamic>? query;

  @override
  Future<dynamic> get(String path, {Map<String, dynamic>? query}) async {
    this.path = path;
    this.query = query;
    return getAnswer;
  }

  @override
  Future<dynamic> post(String path,
      {Object? body,
      Map<String, dynamic>? query,
      String? idempotencyKey,
      String? xRequestId,
      bool noAuth = false}) async {
    this.path = path;
    key = idempotencyKey;
    return postAnswer;
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

class _Sales implements SaleService {
  _Sales({Map<String, dynamic>? summary, this.verdict = 'UNKNOWN', this.exchange, List<ApiException>? failures, this.found = const []})
      : summary = summary ?? _summary(),
        failures = failures ?? [];
  final Map<String, dynamic> summary;
  final Map<String, dynamic>? exchange;
  final List<ApiException> failures;
  final List<Map<String, dynamic>> found;
  final String verdict;
  final asked = <String>[];

  @override
  Future<PosSaleLookup> lookupByIdempotencyKey(String idempotencyKey) async =>
      PosSaleLookup.fromJson({'key': idempotencyKey, 'verdict': verdict, 'invoiceUid': 'NEW'});

  final returned = <Map<String, dynamic>>[];
  final exchanged = <(Map<String, dynamic>, String)>[];
  final searched = <String>[];
  final opened = <String>[];

  @override
  Future<PosSaleReturns> getReturnsForShift(String invoiceUid,
      {required String sessionUid}) async {
    asked.add(sessionUid);
    return PosSaleReturns.fromJson(summary);
  }

  @override
  Future<PosSaleReturn> returnItems(String invoiceUid, Map<String, dynamic> body,
      {required String idempotencyKey}) async {
    returned.add(body);
    return PosSaleReturn.fromJson(_returnJson());
  }

  @override
  Future<PosExchange> exchangeItems(String invoiceUid, Map<String, dynamic> body,
      {required String idempotencyKey}) async {
    exchanged.add((body, idempotencyKey));
    if (failures.isNotEmpty) throw failures.removeAt(0);
    return PosExchange.fromJson(exchange!);
  }

  @override
  Future<Receipt> loadReceipt(String invoiceUid,
      {required String clientTxnId, double? tenderedAmount}) async {
    opened.add(invoiceUid);
    return _receipt(invoiceUid);
  }

  @override
  Future<List<SalesInvoice>> listTodaysSales(String companyId,
          {required String branchId, DateTime? now, int page = 0, int size = 100}) async =>
      [];

  @override
  Future<List<SalesInvoice>> searchSales(String companyId,
      {required String query, int page = 0, int size = 100}) async {
    searched.add(query);
    return [for (final j in found) SalesInvoice.fromJson(j)];
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

class _TestApp extends AppController {
  _TestApp(this._data);
  final AppData _data;
  @override
  AppData build() => _data;
}

AppData _app(Set<String> perms) => AppData(
      context: PosContext(
        organisationUid: 'ORG',
        company: Company(id: '1', uid: 'C-1', name: 'Test Co'),
        branch: Branch(
            id: '1', uid: 'B-1', companyId: '1', companyUid: 'C-1',
            code: 'HQ', name: 'HQ', isDefault: true, status: 'ACTIVE'),
      ),
      me: Me(
        uid: 'U-1',
        username: 'tester',
        displayName: 'Asha Cashier',
        isRoot: false,
        activeCompanyUid: 'C-1',
        activeBranchUid: 'B-1',
        permissions: perms,
      ),
      shift: PosSession(
        id: '7',
        uid: 'S-7',
        posTillId: '1',
        cashierId: '1',
        sessionNumber: 'S-0001',
        status: PosSessionStatus.open,
        openedAt: DateTime(2026, 11, 21, 7),
        closedAt: null,
        reconciledAt: null,
        openingFloatAmount: 0,
        countedCashAmount: null,
        expectedCashAmount: null,
        varianceAmount: null,
        notes: null,
      ),
    );
