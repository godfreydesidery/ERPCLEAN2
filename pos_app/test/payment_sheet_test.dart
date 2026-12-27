import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/features/payment/payment_sheet.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/sale.dart';
import 'package:pos_app/services/sale_service.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/providers.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'support/offline_fixtures.dart';

/// Taking payment on small screens, and the change to give back (issue #563).
void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  Future<OfflineFixture> open(WidgetTester t, Size size,
      {double total = 1000, _Sales? sales, String lang = 'en'}) async {
    final f = OfflineFixture(reachable: true, extra: [
      saleServiceProvider.overrideWithValue(sales ?? _Sales()),
    ]);
    addTearDown(f.dispose);
    final cart = f.container.read(cartProvider.notifier)
      ..start(customer: walkIn, currency: 'TZS')
      ..addProduct(
          Product.fromJson(const {
            'id': '1', 'uid': 'P1', 'code': 'C1', 'name': 'Item 1',
            'baseUnitUid': 'U-PCS', 'baseUnitName': 'Piece',
          }),
          piece);
    cart.setLinePrice(f.container.read(cartProvider).selectedId!, total);
    t.view.physicalSize = size;
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    await t.pumpWidget(UncontrolledProviderScope(
        container: f.container,
        child: MaterialApp(
            locale: Locale(lang),
            supportedLocales: AppLocalizations.supportedLocales,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            home: Scaffold(
                body: Consumer(
                    builder: (c, ref, _) => ElevatedButton(
                        onPressed: () => openPaymentSheet(c, ref), child: const Text('Go')))))));
    await t.tap(find.text('Go'));
    await t.pumpAndSettle();
    expect(t.takeException(), isNull);
    return f;
  }

  /// The number key [k]: the last text of that name (quick cash comes before).
  Finder key(String k) => find.ancestor(of: find.text(k).last, matching: find.byType(InkWell)).first;

  Future<void> complete(WidgetTester t) async {
    await t.tap(find.text('Complete sale'));
    await t.pumpAndSettle();
    expect(t.takeException(), isNull);
  }

  for (final size in const [Size(1024, 529), Size(1024, 600), Size(1366, 697)]) {
    for (final lang in const ['en', 'sw']) {
      testWidgets('every payment key can be reached at $size in $lang', (t) async {
        await open(t, size, lang: lang);
        for (final k in ['7', '1', '0', 'C']) {
          expect(key(k).hitTestable(), findsOneWidget, reason: k);
          expect(t.getSize(key(k)).height, greaterThanOrEqualTo(36), reason: k);
          expect(t.getRect(key(k)).bottom, lessThan(size.height), reason: k);
        }
        final pay = find.text(lang == 'en' ? 'Complete sale' : 'Kamilisha mauzo');
        expect(pay.hitTestable(), findsOneWidget);
        expect(t.getRect(key('0')).bottom, lessThan(t.getRect(pay).top));
        await t.tap(key('0'));
        await t.pump();
      });
    }
  }

  for (final size in const [
    Size(1366, 768), Size(1024, 529), Size(360, 640), Size(740, 360), Size(1280, 800),
  ]) {
    testWidgets('large quick amounts stay on one line at $size', (t) async {
      await open(t, size, total: 123456789);
      final label = find.text('123,460,000');
      expect(label, findsOneWidget);
      final button = find.ancestor(of: label, matching: find.byType(InkWell)).first;
      final text = t.getRect(label), box = t.getRect(button);
      expect(text.width, lessThanOrEqualTo(box.width));
      expect(text.height, lessThanOrEqualTo(box.height));
      expect(t.renderObject<RenderBox>(label).size.height, lessThan(20), reason: 'one line');
      await t.ensureVisible(button);
      await t.tap(button);
      await t.pump();
      expect(t.widget<TextField>(find.byType(TextField)).controller!.text.replaceAll(',', ''),
          '123460000.00');
    });
  }

  for (final size in const [
    Size(1024, 529), Size(1024, 600), Size(1366, 768), Size(740, 360), Size(360, 640), Size(800, 1200),
  ]) {
    testWidgets('a refusal is in full view at $size', (t) async {
      await open(t, size,
          sales: _Sales(
              refuse: ApiException(
                  statusCode: 409,
                  code: 'REJECTED',
                  message:
                      'Stock is short on this item. Take it off the sale or lower the quantity.')));
      // A bill paid in several parts fills the list above it.
      for (final part in ['100', '200', '300']) {
        await t.enterText(find.byType(TextField), part);
        await t.tap(find.text('Add tender'));
        await t.pumpAndSettle();
      }
      await t.enterText(find.byType(TextField), '400');
      await complete(t);
      expect(find.textContaining('Stock is short').hitTestable(), findsOneWidget);
      final calm = find.textContaining('Nothing was charged');
      expect(calm.hitTestable(), findsOneWidget);
      expect(find.text('Complete sale').hitTestable(), findsOneWidget);
    });
  }

  testWidgets('amounts are marked while typed and sent as plain numbers', (t) async {
    final sales = _Sales(paid: const [('CASH', 1000, 0)]);
    await open(t, const Size(1366, 768), sales: sales);
    String box() => t.widget<TextField>(find.byType(TextField)).controller!.text;
    await t.tap(key('C'));
    for (final k in ['1', '2', '3', '4', '5']) {
      await t.tap(key(k));
      await t.pump();
    }
    expect(box(), '12,345');
    await t.enterText(find.byType(TextField), '20000');
    expect(box(), '20,000');
    await complete(t);
    expect(sales.sent!['tenderedAmount'], 20000);
  });

  for (final (what, error, quoted) in [
    ('no connection', ApiException(statusCode: null, isNetwork: true, message: 'Cannot reach.'), false),
    ('a server fault', ApiException(statusCode: 500, message: 'No price yet.'), true),
  ]) {
    testWidgets('after $what the ERP is quoted only if it spoke', (t) async {
      await open(t, const Size(1366, 768), sales: _Sales(refuse: error));
      await complete(t);
      expect(find.textContaining('No answer from the ERP'), findsOneWidget);
      expect(find.text(quoted ? 'The ERP said: ${error.message}' : error.message), findsOneWidget);
      expect(find.textContaining('The ERP said'), quoted ? findsOneWidget : findsNothing);
      // The outcome is unknown: never say that nothing was charged.
      expect(find.textContaining('Nothing was charged'), findsNothing);
    });
  }

  group('change to give back', () {
    testWidgets('is shown large after a cash sale', (t) async {
      final sales = _Sales(paid: const [('CASH', 1000, 0)]);
      await open(t, const Size(1024, 529), sales: sales);
      await t.enterText(find.byType(TextField), '5000');
      await complete(t);
      expect(sales.sent!['tenderedAmount'], 5000);
      final panel = find.byKey(const Key('receipt-change'));
      expect(panel.hitTestable(), findsOneWidget);
      expect(find.descendant(of: panel, matching: find.text('TZS 4,000.00')), findsOneWidget);
    });

    testWidgets('is right for a split payment the server gave no rows for', (t) async {
      final sales = _Sales();
      await open(t, const Size(1366, 768), sales: sales);
      await t.tap(find.text('Mobile'));
      await t.enterText(find.byType(TextField), '600');
      await t.tap(find.text('Add tender'));
      await t.pumpAndSettle();
      await t.tap(find.text('Cash').first);
      await t.enterText(find.byType(TextField), '900');
      await t.tap(find.text('Complete sale'));
      await t.pumpAndSettle();
      // The mobile-money reference.
      await t.enterText(find.byType(TextField).last, 'REF1');
      await t.testTextInput.receiveAction(TextInputAction.done);
      await t.pumpAndSettle();
      expect(sales.sent, isNotNull);
      expect(
          find.descendant(
              of: find.byKey(const Key('receipt-change')), matching: find.text('TZS 500.00')),
          findsOneWidget);
    });

    testWidgets('is not there when the money was exact', (t) async {
      await open(t, const Size(1366, 768), sales: _Sales(paid: const [('CASH', 1000, 0)]));
      await complete(t);
      expect(find.text('Sale complete'), findsOneWidget);
      expect(find.byKey(const Key('receipt-change')), findsNothing);
    });
  });

  test('a cash tip comes out of the change to hand back', () {
    Receipt r(double tip) => Receipt(
          invoice: _invoice(1000),
          lines: const [],
          payments: [
            InvoicePayment(
                tenderType: TenderType.cash, amount: 5000, changeAmount: 4000, reference: null),
          ],
          clientTxnId: 'T',
          tenderedAmount: 5000,
        ).withVouchers(const [], cashTip: tip);
    expect(r(0).changeToGive, 4000);
    expect(r(1500).changeToGive, 2500);
    expect(r(4500).changeToGive, 0);
    expect(r(1500).changeDue, 4000, reason: 'the printed figure stays');
  });
}

SalesInvoice _invoice(double total) => SalesInvoice.fromJson({
      'id': '1', 'uid': 'INV1', 'invoiceNumber': 'INV-0001', 'status': 'FINALISED',
      'customerId': '7', 'currency': 'TZS',
      'netTotalAmount': total, 'vatTotalAmount': 0, 'grossTotalAmount': total,
    });

class _Sales implements SaleService {
  _Sales({this.refuse, this.paid});
  final ApiException? refuse;

  /// The payment rows the server answers with (type, amount, change); null when
  /// they cannot be read.
  final List<(String, double, double)>? paid;
  Map<String, dynamic>? sent;

  @override
  Future<SalesInvoice> ring(Map<String, dynamic> body,
      {required String idempotencyKey, required String xRequestId}) async {
    if (refuse != null) throw refuse!;
    sent = body;
    return _invoice(1000);
  }

  @override
  Future<Receipt> loadReceipt(String uid,
      {required String clientTxnId, double? tenderedAmount}) async {
    if (paid == null) throw ApiException(statusCode: null, isNetwork: true, message: 'no answer');
    return Receipt(
        invoice: _invoice(1000),
        lines: const [],
        payments: [
          for (final (type, amount, change) in paid!)
            InvoicePayment(
                tenderType: TenderType.fromWire(type),
                amount: amount,
                changeAmount: change,
                reference: null),
        ],
        clientTxnId: clientTxnId,
        tenderedAmount: tenderedAmount);
  }

  @override
  dynamic noSuchMethod(Invocation i) => throw UnimplementedError(i.memberName.toString());
}
