import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/core/config/step_up_policy.dart';
import 'package:pos_app/features/payment/payment_sheet.dart';
import 'package:pos_app/features/receipt/receipt_text.dart';
import 'package:pos_app/features/receipt/return_items_dialog.dart';
import 'package:pos_app/features/register/batch_entry.dart';
import 'package:pos_app/features/register/pharmacy_register.dart';
import 'package:pos_app/features/register/supermarket_register.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/restaurant.dart';
import 'package:pos_app/models/sale.dart';
import 'package:pos_app/models/sale_exchange.dart';
import 'package:pos_app/models/sale_return.dart';
import 'package:pos_app/models/step_up.dart';
import 'package:pos_app/models/stock_batch.dart';
import 'package:pos_app/offline/offline_controller.dart';
import 'package:pos_app/offline/offline_sale.dart';
import 'package:pos_app/services/catalog_service.dart';
import 'package:pos_app/services/restaurant_service.dart';
import 'package:pos_app/services/sale_service.dart';
import 'package:pos_app/services/step_up_service.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/parked_sale_store.dart';
import 'package:pos_app/state/providers.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'support/offline_fixtures.dart';

/// Batches at the till (ERP ADR-0083): shown and picked only when the company
/// allows it, an expired one sold only with a manager, printed on the receipt,
/// and nothing at all offline or against an older server.
Product _item(String id, String name, {bool tracked = true}) => Product.fromJson({
      'id': id, 'uid': 'P$id', 'code': 'C$id', 'name': name,
      'baseUnitUid': 'U-PCS', 'baseUnitName': 'Piece',
      if (tracked) 'lotTracked': true,
      if (tracked) 'expiryTracked': true,
    });

final milk = _item('10', 'Milk 500ml');
final bread = _item('11', 'Bread', tracked: false);

Map<String, dynamic> _choices({bool allow = true, String action = 'APPROVE', num inDate = 5}) => {
      'allowChoice': allow,
      'expiredAction': action,
      'nearExpiryDays': 90,
      'batches': [
        {'uid': 'B1', 'lotNumber': 'NEAR1', 'expiryDate': '2027-01-10', 'qty': inDate, 'expired': false, 'nearExpiry': true},
        {'uid': 'B2', 'lotNumber': 'LATE2', 'expiryDate': '2027-12-31', 'qty': inDate, 'expired': false, 'nearExpiry': false},
        {'uid': 'B3', 'lotNumber': 'OLD3', 'expiryDate': '2026-12-01', 'qty': 40, 'expired': true, 'nearExpiry': false},
      ],
      'unbatchedQty': 0,
    };

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  OfflineFixture fixture(_Catalog catalog, {_Sales? sales, _StepUp? stepUp, _Kitchen? kitchen}) {
    final f = OfflineFixture(reachable: true, extra: [
      catalogServiceProvider.overrideWithValue(catalog),
      if (sales != null) saleServiceProvider.overrideWithValue(sales),
      if (kitchen != null) restaurantServiceProvider.overrideWithValue(kitchen),
      if (stepUp != null) stepUpServiceProvider.overrideWithValue(stepUp),
    ]);
    addTearDown(f.dispose);
    f.container.read(cartProvider.notifier).start(customer: walkIn, currency: 'TZS');
    return f;
  }

  Future<void> show(WidgetTester t, OfflineFixture f, Widget child,
      {Size size = const Size(1400, 900)}) async {
    t.view.physicalSize = size;
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    await t.pumpWidget(UncontrolledProviderScope(
        container: f.container, child: MaterialApp(home: Scaffold(body: child))));
    await t.pumpAndSettle();
  }

  CartLine line(OfflineFixture f) => f.container.read(cartProvider).lines.single;
  Map<String, dynamic> sent(OfflineFixture f) =>
      (f.container.read(cartProvider).buildRequest('S')['lines'] as List).single
          as Map<String, dynamic>;

  void ring(OfflineFixture f, Product p, {double qty = 1}) {
    final cart = f.container.read(cartProvider.notifier);
    cart.addProduct(p, piece, quantity: qty);
    cart.setLinePrice(f.container.read(cartProvider).selectedId!, 1000);
  }

  group('basket', () {
    test('automatic sends no batch; a pick sends its lot in base units', () {
      final f = fixture(_Catalog());
      ring(f, milk);
      expect(sent(f).keys, ['productId', 'unitId', 'quantity']);
      final cart = f.container.read(cartProvider.notifier);
      cart.setLineUnit(line(f).localId, Unit.fromJson({'id': '3', 'uid': 'BOX', 'code': 'BOX', 'name': 'Box'}), 12);
      cart.setBatch(line(f).localId, const StockBatch(lotNumber: 'A1'));
      cart.setQuantity(line(f).localId, 2);
      expect(sent(f)['batches'], [
        {'lotNumber': 'A1', 'quantity': 24.0}
      ]);
      cart.setBatch(line(f).localId, null);
      expect(sent(f).containsKey('batches'), isFalse);
    });

    test('an approval covers what the manager saw, nothing more', () {
      final f = fixture(_Catalog());
      ring(f, milk);
      final cart = f.container.read(cartProvider.notifier);
      final id = line(f).localId;
      for (final change in <void Function()>[
        () => cart.setQuantity(id, 5),
        () => cart.addQuantity(id, 1),
        () => cart.addProduct(milk, piece),
        () => cart.setBatch(id, const StockBatch(lotNumber: 'B')),
      ]) {
        cart.setExpiredAuthorisation(id, 'MGR');
        expect(sent(f)['expiredAuthorisedByUid'], 'MGR');
        change();
        expect(sent(f).containsKey('expiredAuthorisedByUid'), isFalse);
      }
    });

    test('hold and recall keeps the batch, not the approval', () {
      final f = fixture(_Catalog());
      ring(f, milk);
      final cart = f.container.read(cartProvider.notifier);
      cart.setBatch(line(f).localId, const StockBatch(lotNumber: 'A1', expiryDate: '2027-12-31'));
      cart.setExpiredAuthorisation(line(f).localId, 'MGR');
      final parked = ParkedSale.fromJson(ParkedSale.fromCart(f.container.read(cartProvider),
              id: 'x', sessionUid: 'S', now: DateTime(2026, 12, 26))
          .toJson());
      expect(parked.lines.single.batch!.lotNumber, 'A1');
      expect(parked.lines.single.batch!.expiryDate, '2027-12-31');
      expect(parked.lines.single.product.batchTracked, isTrue);
      expect(parked.lines.single.toJson().toString(), isNot(contains('MGR')));
    });

    test('offline: the batch does not stop the sale and is not sent', () {
      final f = fixture(_Catalog());
      ring(f, milk);
      f.container.read(cartProvider.notifier)
          .setBatch(line(f).localId, const StockBatch(lotNumber: 'A1'));
      final cart = f.container.read(cartProvider);
      expect(offlineBasketProblem(cart), isNull);
      expect(offlineLinesFrom(cart).single.toJson().toString(), isNot(contains('A1')));
    });

    test('an older server says nothing about batches', () {
      expect(bread.batchTracked, isFalse);
      expect(BatchChoices.fromJson(const {}).allowChoice, isFalse);
    });

    test('automatic: in date first, then no batch, expired last', () {
      final c = BatchChoices.fromJson({..._choices(), 'unbatchedQty': 2});
      expect(c.automatic(5).map((b) => b.lotNumber), ['NEAR1']);
      expect(c.automatic(12).map((b) => b.lotNumber), ['NEAR1', 'LATE2']);
      expect(c.automatic(13).map((b) => b.lotNumber), ['NEAR1', 'LATE2', 'OLD3']);
    });
  });

  group('register', () {
    for (final (name, till) in [
      ('supermarket', const SupermarketRegister()),
      ('pharmacy', const PharmacyRegister()),
    ]) {
      for (final size in const [
        Size(360, 640),
        Size(740, 360),
        Size(800, 1200),
        Size(1024, 544),
        Size(1366, 712),
      ]) {
        testWidgets('$name shows the batch and picks another at ${size.width.toInt()}x${size.height.toInt()}',
            (t) async {
          final f = fixture(_Catalog());
          ring(f, milk);
          await show(t, f, till, size: size);
          expect(t.takeException(), isNull);
          final bar = find.byKey(Key('batch-bar-${line(f).localId}'));
          await t.ensureVisible(bar);
          expect(find.textContaining('Batch NEAR1'), findsOneWidget);
          expect(find.textContaining('Expires 10-01-2027'), findsOneWidget);
          expect(find.text('Expires soon'), findsOneWidget);
          await t.tap(bar);
          await t.pumpAndSettle();
          expect(t.takeException(), isNull);
          final tops = [
            for (final lot in ['NEAR1', 'LATE2', 'OLD3']) t.getTopLeft(find.byKey(Key('batch-$lot'))).dy
          ];
          expect(tops, [...tops]..sort(), reason: "the server's order");
          expect(find.descendant(of: find.byKey(const Key('batch-OLD3')), matching: find.text('Expired')),
              findsOneWidget);
          await t.ensureVisible(find.byKey(const Key('batch-LATE2')));
          await t.tap(find.byKey(const Key('batch-LATE2')));
          await t.pumpAndSettle();
          expect(sent(f)['batches'], [
            {'lotNumber': 'LATE2', 'quantity': 1.0}
          ]);
          expect(find.textContaining('Batch LATE2'), findsOneWidget);
          expect(t.takeException(), isNull);
          await t.pump(const Duration(seconds: 1));
        });
      }

      testWidgets('$name: choice off, or no batches on the item, looks as before', (t) async {
        final off = _Catalog(_choices(allow: false));
        final f = fixture(off);
        ring(f, milk);
        ring(f, bread);
        await show(t, f, till);
        expect(find.textContaining('Batch'), findsNothing);
        expect(find.byIcon(Icons.inventory_2_outlined), findsNothing);
        expect(off.asked, ['P10'], reason: 'bread has no batches');
        await t.pump(const Duration(seconds: 1));
      });
    }

    testWidgets('a batch with too little cannot be picked; automatic clears a pick', (t) async {
      final f = fixture(_Catalog());
      ring(f, milk, qty: 6);
      f.container.read(cartProvider.notifier)
          .setBatch(line(f).localId, const StockBatch(lotNumber: 'NEAR1'));
      await show(t, f, const SupermarketRegister());
      expect(find.text('Not enough'), findsOneWidget);
      await t.tap(find.byKey(Key('batch-bar-${line(f).localId}')));
      await t.pumpAndSettle();
      await t.tap(find.byKey(const Key('batch-LATE2')));
      await t.pumpAndSettle();
      expect(find.byType(BatchDialog), findsOneWidget);
      await t.tap(find.byKey(const Key('batch-auto')));
      await t.pumpAndSettle();
      expect(line(f).batch, isNull);
      expect(find.textContaining('+1'), findsOneWidget);
      await t.pump(const Duration(seconds: 1));
    });

    testWidgets('offline shows no batch', (t) async {
      final catalog = _Catalog();
      final f = fixture(catalog);
      f.reachable = false;
      await f.container.read(offlineControllerProvider.notifier).switchOffline();
      expect(f.container.read(offlineControllerProvider).offline, isTrue);
      ring(f, milk);
      await show(t, f, Consumer(builder: (_, ref, _) => BatchBar(ref.watch(cartProvider).lines.single)));
      expect(find.textContaining('Batch'), findsNothing);
      expect(catalog.asked, isEmpty);
      await f.container.read(offlineControllerProvider.notifier).signedOut();
    });
  });

  group('an expired batch refused', () {
    Future<void> pay(WidgetTester t, OfflineFixture f, {Size size = const Size(1400, 900)}) async {
      await show(
          t,
          f,
          Consumer(
              builder: (c, ref, _) => ElevatedButton(
                  onPressed: () => openPaymentSheet(c, ref), child: const Text('Pay'))),
          size: size);
      await t.tap(find.text('Pay'));
      await t.pumpAndSettle();
      await t.ensureVisible(find.text('Complete sale'));
      await t.tap(find.text('Complete sale'));
      await t.pumpAndSettle();
    }

    final approve = find.text('Get manager approval to sell expired stock');

    Future<void> approveAsManager(WidgetTester t) async {
      await t.ensureVisible(approve);
      await t.tap(approve);
      await t.pumpAndSettle();
      expect(t.takeException(), isNull);
      final dialog = find.byType(AlertDialog);
      final fields = find.descendant(of: dialog, matching: find.byType(EditableText));
      await t.enterText(fields.first, 'jane');
      await t.enterText(fields.last, 'secret');
      await t.tap(find.descendant(of: dialog, matching: find.text('Approve')));
      await t.pumpAndSettle();
    }

    for (final size in const [Size(360, 640), Size(1024, 544), Size(1400, 900)]) {
      testWidgets('a manager approves only the expired line, then it is sold (${size.width.toInt()})',
          (t) async {
        final sales = _Sales();
        final stepUp = _StepUp();
        final f = fixture(_Catalog(_choices(inDate: 0)), sales: sales, stepUp: stepUp);
        ring(f, bread);
        ring(f, milk);
        await pay(t, f, size: size);
        expect(find.textContaining('has expired'), findsWidgets);
        expect(sales.rung.single['lines'].toString(), isNot(contains('expiredAuthorisedByUid')));
        await approveAsManager(t);
        expect(stepUp.permission, 'SALES.EXPIRED.OVERRIDE');
        final lines = sales.rung.last['lines'] as List;
        expect(sales.rung, hasLength(2));
        expect(sales.keys.toSet(), hasLength(1), reason: 'the same sale, not a second one');
        expect((lines[0] as Map).containsKey('expiredAuthorisedByUid'), isFalse);
        expect(lines[1]['expiredAuthorisedByUid'], 'MGR-1');
        expect(f.container.read(cartProvider).isEmpty, isTrue);
        await t.pump(const Duration(seconds: 5));
      });
    }

    testWidgets('a restaurant bill: one approval covers it, same key', (t) async {
      final kitchen = _Kitchen();
      final stepUp = _StepUp();
      final f = fixture(_Catalog(), sales: _Sales(), stepUp: stepUp, kitchen: kitchen);
      final order = RestaurantOrder.fromJson(
          const {'id': '1', 'uid': 'O1', 'orderNumber': 'R-1', 'lines': []});
      await show(
          t,
          f,
          Consumer(
              builder: (c, ref, _) => ElevatedButton(
                  onPressed: () => openRestaurantPaymentSheet(
                      c, ref, RestaurantCheckout(order: order, total: 1180)),
                  child: const Text('Pay'))));
      await t.tap(find.text('Pay'));
      await t.pumpAndSettle();
      await t.enterText(find.byType(EditableText).first, '2000');
      await t.pump();
      await t.tap(find.text('Complete sale'));
      await t.pumpAndSettle();
      expect(kitchen.paid.single.containsKey('expiredAuthorisedByUid'), isFalse);
      await approveAsManager(t);
      expect(stepUp.permission, 'SALES.EXPIRED.OVERRIDE');
      expect(kitchen.paid, hasLength(2));
      expect(kitchen.paid.last['expiredAuthorisedByUid'], 'MGR-1');
      expect(kitchen.keys.toSet(), hasLength(1));
      await t.pump(const Duration(seconds: 5));
    });

    testWidgets('under BLOCK the message is shown and nothing is offered', (t) async {
      final f = fixture(_Catalog(_choices(inDate: 0, action: 'BLOCK')), sales: _Sales());
      ring(f, milk);
      await pay(t, f);
      expect(find.textContaining('has expired'), findsWidgets);
      expect(approve, findsNothing);
      await t.pump(const Duration(seconds: 5));
    });

    testWidgets('nothing is offered when no item is kept in batches', (t) async {
      final f = fixture(_Catalog(), sales: _Sales());
      ring(f, bread);
      await pay(t, f);
      expect(approve, findsNothing);
      await t.pump(const Duration(seconds: 5));
    });

    testWidgets('an exchange asks the manager and is sent again as a new attempt', (t) async {
      final sales = _Sales();
      final f = fixture(_Catalog(_choices(inDate: 0)), sales: sales, stepUp: _StepUp());
      ring(f, milk);
      await show(
          t,
          f,
          ReturnItemsDialog(
              invoice: SalesInvoice.fromJson(
                  {..._invoiceJson, 'posSessionId': '', 'uid': 'OLD'})));
      await t.tap(find.byKey(const Key('return-line-L1')));
      await t.pumpAndSettle();
      await t.enterText(find.byType(EditableText).last, 'wrong size');
      await t.pumpAndSettle();
      await t.ensureVisible(find.text('Exchange for the basket'));
      await t.tap(find.text('Exchange for the basket'));
      await t.pumpAndSettle();
      await t.tap(find.text('Confirm exchange'));
      await t.pumpAndSettle();
      // The cashier needs a manager for the return itself.
      final fields = find.descendant(
          of: find.byType(AlertDialog), matching: find.byType(EditableText));
      await t.enterText(fields.first, 'jane');
      await t.enterText(fields.last, 'secret');
      await t.tap(find.text('Approve'));
      await t.pumpAndSettle();
      expect(sales.exchanged, hasLength(1));
      await approveAsManager(t);
      expect(sales.exchanged, hasLength(2));
      expect(sales.exchanged.last['items'], sales.exchanged.first['items']);
      expect((sales.exchanged.last['sale']['lines'] as List).single['expiredAuthorisedByUid'], 'MGR-1');
      expect(sales.keys.toSet(), hasLength(2));
      await t.pump(const Duration(seconds: 5));
    });

    test('the step-up asks for SALES.EXPIRED.OVERRIDE', () {
      expect(kStepUpPolicy[GatedAction.expiredStock]!.permissionCode, 'SALES.EXPIRED.OVERRIDE');
    });
  });

  group('receipt', () {
    InvoiceLine sold(List<Map<String, dynamic>>? batches) => InvoiceLine.fromJson({
          'lineNo': 1, 'productCode': 'C10', 'productName': 'Milk 500ml', 'quantity': 2,
          'unitPriceAmount': 1000, 'grossAmount': 2000, 'batches': ?batches,
        });
    final two = [
      {'lotNumber': 'A12', 'expiryDate': '2026-12-31', 'quantity': 1, 'expired': false},
      {'lotNumber': null, 'expiryDate': null, 'quantity': 1, 'expired': false},
    ];

    test('one row per batch on both widths, none for stock with no batch', () {
      for (final width in [kCols58mm, kCols80mm]) {
        expect(batchLines(sold(two), width, L10n.en), ['  Batch A12  Exp 31-12-2026']);
        expect(batchLines(sold([{'lotNumber': 'A12'}]), width, L10n.en), ['  Batch A12']);
        expect(batchLines(sold(null), width, L10n.en), isEmpty);
        for (final s in [L10n.en, L10n.of('sw')]) {
          final long = batchLines(
              sold([{'lotNumber': 'LOT-2026-ABCDEFGHIJKLMNOPQRSTUVWXYZ-0001-0002-0003', 'expiryDate': '2026-12-31'}]),
              width, s);
          expect(long.every((l) => l.length <= width), isTrue, reason: '$long');
        }
      }
    });

    test('printed under the line, and again on a reprint from the till', () {
      final r = Receipt(
          invoice: SalesInvoice.fromJson(_invoiceJson), lines: [sold(two)], payments: const [],
          clientTxnId: 'T', tenderedAmount: null);
      for (final receipt in [r, Receipt.fromJson(r.toJson())]) {
        final text = buildReceiptText(
            receipt: receipt, companyName: 'Shop', branchName: 'HQ', cashierName: 'Asha',
            gift: false, width: kCols58mm);
        expect(text, contains('  Batch A12  Exp 31-12-2026\n'));
      }
    });
  });
}

const _invoiceJson = {
  'id': '1', 'uid': 'INV1', 'invoiceNumber': 'SI-1', 'status': 'FINALISED', 'customerId': '7',
  'currency': 'TZS', 'netTotalAmount': 1000, 'vatTotalAmount': 0, 'grossTotalAmount': 1000,
  'finalisedAt': '2026-12-26T10:00:00Z',
};

class _Catalog implements CatalogService {
  _Catalog([Map<String, dynamic>? answer]) : answer = answer ?? _choices();
  final Map<String, dynamic> answer;
  final asked = <String>[];

  @override
  Future<BatchChoices?> batchChoices(String productUid) async {
    asked.add(productUid);
    return BatchChoices.fromJson(answer);
  }

  @override
  Future<List<String>> listCategories(String companyId) async => const [];
  @override
  Future<List<Product>> searchProducts(String companyId,
          {String? q, String? category, int page = 0, int size = 50}) async =>
      const [];
  @override
  Future<List<Product>> searchMedicines(String companyId, {required String q, int size = 50}) =>
      searchProducts(companyId, q: q, size: size);

  @override
  Future<Map<String, StockLevel>> stockByProduct({String? q, int page = 0, int size = 200}) async =>
      const {};
  @override
  Future<List<ProductPack>> listPacks(String productUid) async => const [];
  @override
  Future<List<ProductPrice>> listPrices(String productUid) async => const [];
  @override
  dynamic noSuchMethod(Invocation i) => throw UnimplementedError(i.memberName.toString());
}

class _StepUp implements StepUpService {
  String? permission;
  @override
  Future<AuthorityVerification> verify(
      {required String username,
      required String password,
      required String permissionCode,
      String? correlationId}) async {
    permission = permissionCode;
    return AuthorityVerification(
        authorised: true, permissionCode: permissionCode, message: '',
        authoriserUid: 'MGR-1', authoriserName: 'Jane');
  }

  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}

/// Refuses a bill until it carries a manager's approval.
class _Kitchen implements RestaurantService {
  final paid = <Map<String, dynamic>>[];
  final keys = <String>[];

  @override
  Future<RestaurantPayment> pay(String uid, Map<String, dynamic> body,
      {required String idempotencyKey}) async {
    paid.add(body);
    keys.add(idempotencyKey);
    throw ApiException(
        statusCode: 422,
        code: 'REJECTED',
        errorCode: body.containsKey('expiredAuthorisedByUid') ? null : 'EXPIRED_STOCK_APPROVAL_REQUIRED',
        message: 'Batch OLD3 of Milk 500ml has expired. A manager must approve the sale.');
  }

  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}

/// Refuses a sale until a line carries a manager's approval.
class _Sales implements SaleService {
  final rung = <Map<String, dynamic>>[];
  final exchanged = <Map<String, dynamic>>[];
  final keys = <String>[];

  void _check(Map<String, dynamic> sale) {
    if (!(sale['lines'] as List).any((l) => (l as Map).containsKey('expiredAuthorisedByUid'))) {
      throw ApiException(
          statusCode: 422,
          code: 'REJECTED',
          errorCode: 'EXPIRED_STOCK_APPROVAL_REQUIRED',
          message: 'Batch OLD3 of Milk 500ml has expired. A manager must approve it.');
    }
  }

  @override
  Future<SalesInvoice> ring(Map<String, dynamic> body,
      {required String idempotencyKey, required String xRequestId}) async {
    rung.add(body);
    keys.add(idempotencyKey);
    _check(body);
    return SalesInvoice.fromJson(_invoiceJson);
  }

  @override
  Future<PosExchange> exchangeItems(String invoiceUid, Map<String, dynamic> body,
      {required String idempotencyKey}) async {
    exchanged.add(body);
    keys.add(idempotencyKey);
    _check(body['sale'] as Map<String, dynamic>);
    throw ApiException(statusCode: 422, code: 'REJECTED', message: 'stop here');
  }

  @override
  Future<PosSaleReturns> getReturns(String invoiceUid) async => PosSaleReturns.fromJson({
        'invoiceUid': 'OLD', 'invoiceNumber': 'SI-1', 'returnable': true, 'damagedAllowed': true,
        'refundSessionUid': 'SESS1',
        'lines': [
          {
            'invoiceLineUid': 'L1', 'lineNo': 1, 'productName': 'Bread',
            'qtySold': 1, 'qtyReturned': 0, 'qtyRemaining': 1,
            'grossAmount': 1000, 'grossReturned': 0,
          }
        ],
      });

  @override
  Future<Receipt> loadReceipt(String invoiceUid,
          {required String clientTxnId, double? tenderedAmount}) async =>
      Receipt(
          invoice: SalesInvoice.fromJson(_invoiceJson), lines: const [], payments: const [],
          clientTxnId: clientTxnId, tenderedAmount: tenderedAmount);

  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}
