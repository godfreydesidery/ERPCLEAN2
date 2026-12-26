import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/core/money.dart';
import 'package:pos_app/features/receipt/receipt_text.dart';
import 'package:pos_app/features/receipt/return_items_dialog.dart';
import 'package:pos_app/features/register/serial_entry.dart';
import 'package:pos_app/features/register/supermarket_register.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/auth.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/context.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/parties.dart';
import 'package:pos_app/models/sale.dart';
import 'package:pos_app/models/sale_return.dart';
import 'package:pos_app/offline/offline_sale.dart';
import 'package:pos_app/services/catalog_service.dart';
import 'package:pos_app/services/sale_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/parked_sale_store.dart';
import 'package:pos_app/state/providers.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Phones are sold by IMEI (ERP ADR-0078): the till asks for one number per
/// unit, sends them, prints them, takes them back one by one, and never sells
/// a tracked item offline. A product that is not tracked sees none of it.
const imeiA = '350000000000001';
const imeiB = '350000000000002';

final pcs = Unit(
    id: '1', uid: 'U-PCS', code: 'PCS', name: 'Pieces', symbol: 'pc',
    decimalPlaces: 0, fractional: true, dimensionType: 'COUNT');

Product product(String id, String name, {bool tracked = false}) => Product(
    id: id, uid: 'P-$id', code: 'CODE-$id', name: name, sellable: true,
    baseUnitUid: pcs.uid, baseUnitCode: pcs.code, baseUnitName: pcs.name,
    cost: const Money(0, 'TZS'), vatStatus: 'STANDARD',
    restrictedKind: RestrictedKind.none, status: 'ACTIVE', serialTracked: tracked);

final phone = product('10', 'Phone X', tracked: true);
final bread = product('11', 'Bread');

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  group('basket', () {
    late ProviderContainer box;
    CartController cart() => box.read(cartProvider.notifier);
    CartLine line() => box.read(cartProvider).lines.single;

    setUp(() {
      box = ProviderContainer();
      addTearDown(box.dispose);
    });

    test('a tracked line wants one number per unit and sends them', () {
      cart().addProduct(phone, pcs, quantity: 2);
      expect(line().serialsNeeded, 2);
      expect(line().serialsMissing, isTrue);
      cart().setSerials(line().localId, [imeiA, imeiB]);
      expect(line().serialsMissing, isFalse);
      final sent = box.read(cartProvider).buildRequest('S')['lines'] as List;
      expect(sent.single['serialNumbers'], [imeiA, imeiB]);
      // One more unit: the line is short again.
      cart().addProduct(phone, pcs);
      expect(line().serialsMissing, isTrue);
    });

    test('an ordinary line sends exactly what it always sent', () {
      cart().addProduct(bread, pcs, quantity: 2);
      expect(line().serialsMissing, isFalse);
      final sent = box.read(cartProvider).buildRequest('S')['lines'] as List;
      expect(sent.single, {'productId': '11', 'unitId': '1', 'quantity': 2.0});
      final parked = ParkedSale.fromCart(box.read(cartProvider),
          id: 'x', sessionUid: 'S', now: DateTime(2026, 12, 26));
      expect(parked.lines.single.toJson().containsKey('serialNumbers'), isFalse);
    });

    test('no part of a phone, and not by amount', () {
      cart().addProduct(phone, pcs);
      expect(cart().setQuantity(line().localId, 1.5), contains('whole number'));
      expect(cart().setSaleAmount(line().localId, 500), contains('not by amount'));
      expect(line().quantity, 1);
    });

    test('hold and recall keeps the numbers', () {
      cart().addProduct(phone, pcs);
      cart().setSerials(line().localId, [imeiA]);
      final parked = ParkedSale.fromJson(ParkedSale.fromCart(box.read(cartProvider),
          id: 'x', sessionUid: 'S', now: DateTime(2026, 12, 26)).toJson());
      expect(parked.lines.single.serialNumbers, [imeiA]);
      expect(parked.lines.single.product.serialTracked, isTrue);
    });

    test('offline: a tracked item is refused, anything else is not', () {
      cart().start(
          customer: Customer(
              id: '1', uid: 'C', code: 'W', displayName: 'Walk-In',
              customerKind: 'CASH_WALK_IN', defaultCurrency: 'TZS', status: 'ACTIVE'),
          currency: 'TZS');
      cart().addProduct(bread, pcs, unitPricePreview: 100);
      expect(offlineBasketProblem(box.read(cartProvider)), isNull);
      cart().addProduct(phone, pcs, unitPricePreview: 100);
      cart().setSerials(box.read(cartProvider).lines.last.localId, [imeiA]);
      expect(offlineBasketProblem(box.read(cartProvider)), contains('cannot be sold offline'));
    });
  });

  group('receipt', () {
    InvoiceLine sold(List<Map<String, dynamic>> serials) => InvoiceLine.fromJson({
          'lineNo': 1, 'productCode': 'X', 'productName': 'Phone X', 'quantity': serials.length,
          'unitPriceAmount': 1000, 'grossAmount': 1000, 'serials': serials,
        });

    test('prints each number and the warranty once, on both paper widths', () {
      final l = sold([
        {'serialNumber': imeiA, 'warrantyUntil': '2027-12-26'},
        {'serialNumber': imeiB, 'warrantyUntil': '2027-12-26'},
      ]);
      for (final width in [kCols58mm, kCols80mm]) {
        final out = serialLines(l, width, L10n.en);
        expect(out, [
          '  IMEI/SN: $imeiA',
          '  IMEI/SN: $imeiB',
          '  Warranty until 26-12-2027',
        ]);
        expect(out.every((s) => s.length <= width), isTrue);
      }
    });

    test('no warranty, no line; no numbers, nothing at all', () {
      expect(serialLines(sold([{'serialNumber': imeiA}]), 32, L10n.en),
          ['  IMEI/SN: $imeiA']);
      expect(serialLines(sold(const []), 32, L10n.en), isEmpty);
    });

    test('a reprint from the till journal still carries them', () {
      final again = InvoiceLine.fromJson(sold([
        {'serialNumber': imeiA, 'warrantyUntil': '2027-12-26'}
      ]).toJson());
      expect(serialLines(again, 32, L10n.en), hasLength(2));
    });
  });

  group('register', () {
    late _Catalog catalog;

    Future<ProviderContainer> pump(WidgetTester t, {Size size = const Size(1600, 1000)}) async {
      t.view.physicalSize = size;
      t.view.devicePixelRatio = 1;
      addTearDown(t.view.reset);
      catalog = _Catalog();
      await t.pumpWidget(ProviderScope(
        overrides: [
          catalogServiceProvider.overrideWithValue(catalog),
          appControllerProvider.overrideWith(() => _App()),
        ],
        child: const MaterialApp(home: Scaffold(body: SupermarketRegister())),
      ));
      await t.pump();
      return ProviderScope.containerOf(t.element(find.byType(SupermarketRegister)));
    }

    Future<void> scan(WidgetTester t, String code) async {
      await t.enterText(find.byType(TextField).first, code);
      await t.testTextInput.receiveAction(TextInputAction.go);
      await t.pumpAndSettle();
    }

    for (final size in const [Size(1600, 1000), Size(390, 844)]) {
      testWidgets('scanning a phone asks for its IMEI, then it is ready (${size.width.toInt()})',
          (t) async {
        final box = await pump(t, size: size);
        await scan(t, '1111111111111');
        expect(find.byType(SerialDialog), findsOneWidget);
        await t.enterText(find.byKey(const Key('serial-input')), ' $imeiA ');
        await t.testTextInput.receiveAction(TextInputAction.done);
        await t.pumpAndSettle();
        expect(find.byType(SerialDialog), findsNothing);
        expect(box.read(cartProvider).lines.single.serialNumbers, [imeiA]);
        expect(find.text('IMEI 1/1'), findsOneWidget);
        expect(t.takeException(), isNull);
      });
    }

    testWidgets('scanning the IMEI itself rings that phone without asking', (t) async {
      final box = await pump(t);
      await scan(t, imeiB);
      expect(find.byType(SerialDialog), findsNothing);
      expect(box.read(cartProvider).lines.single.product.name, 'Phone X');
      expect(box.read(cartProvider).lines.single.serialNumbers, [imeiB]);
      // The same phone twice is refused.
      await scan(t, imeiB);
      expect(box.read(cartProvider).lines.single.quantity, 1);
      expect(find.textContaining('already in this sale'), findsOneWidget);
      await t.pump(const Duration(seconds: 5));
    });

    testWidgets('an IMEI already sold says so', (t) async {
      final box = await pump(t);
      await scan(t, '350000000000009');
      expect(box.read(cartProvider).isEmpty, isTrue);
      expect(find.textContaining('not in stock'), findsOneWidget);
      await t.pump(const Duration(seconds: 5));
    });

    testWidgets('an ordinary item never asks and is never looked up by number', (t) async {
      final box = await pump(t);
      await scan(t, '2222222222222');
      expect(find.byType(SerialDialog), findsNothing);
      expect(box.read(cartProvider).lines.single.product.name, 'Bread');
      expect(find.textContaining('IMEI'), findsNothing);
      expect(catalog.serialLookups, isEmpty);
    });

    testWidgets('payment waits for the number; backing out keeps the basket', (t) async {
      final box = await pump(t);
      await scan(t, '1111111111111');
      await t.tap(find.text('Cancel'));
      await t.pumpAndSettle();
      expect(find.text('IMEI 0/1'), findsOneWidget);
      late BuildContext ctx;
      late WidgetRef ref;
      await t.pumpWidget(UncontrolledProviderScope(
        container: ProviderContainer(),
        child: Consumer(builder: (c, r, _) {
          ref = r;
          return MaterialApp(home: Scaffold(body: Builder(builder: (c) {
            ctx = c;
            return const SizedBox();
          })));
        }),
      ));
      expect(box, isNotNull);
      ref.read(cartProvider.notifier).addProduct(phone, pcs);
      final waiting = completeSerials(ctx, ref);
      await t.pumpAndSettle();
      expect(find.byType(SerialDialog), findsOneWidget);
      await t.tap(find.text('Cancel'));
      await t.pumpAndSettle();
      expect(await waiting, isFalse);
      expect(ref.read(cartProvider).lines, hasLength(1));
      await t.pump(const Duration(seconds: 5));
    });
  });

  testWidgets('a return ticks the units that came back and sends their numbers', (t) async {
    final sales = _Sales();
    await t.pumpWidget(ProviderScope(
      overrides: [
        saleServiceProvider.overrideWithValue(sales),
        appControllerProvider.overrideWith(() => _App()),
      ],
      child: MaterialApp(
          home: Scaffold(body: ReturnItemsDialog(invoice: _invoice()))),
    ));
    await t.pumpAndSettle();
    await t.tap(find.byKey(const Key('return-line-L1')));
    await t.pumpAndSettle();
    expect(find.byKey(const Key('return-qty-L1')), findsNothing);
    await t.tap(find.byKey(const Key('return-serial-$imeiB')));
    await t.enterText(find.byType(TextField).last, 'faulty screen');
    await t.pumpAndSettle();
    await t.ensureVisible(find.text('Return & refund'));
    await t.tap(find.text('Return & refund'));
    await t.pumpAndSettle();
    await t.tap(find.descendant(
        of: find.byType(AlertDialog), matching: find.text('Return & refund')));
    await t.pump();
    expect(sales.body?['lines'], [
      {'invoiceLineUid': 'L1', 'qty': 1.0, 'serialNumbers': [imeiB]}
    ]);
    await t.pump(const Duration(seconds: 5));
  });
}

SalesInvoice _invoice() => SalesInvoice(
      id: '1', uid: 'INV', invoiceNumber: 'INV-1', status: InvoiceStatus.finalised,
      customerId: '1', customerName: null, agentName: null, currency: 'TZS',
      netTotalAmount: 2000, vatTotalAmount: 360, grossTotalAmount: 2360,
      taxSummary: null, finalisedAt: DateTime(2026, 12, 26), notes: null);

class _Sales implements SaleService {
  Map<String, dynamic>? body;

  @override
  Future<PosSaleReturns> getReturns(String invoiceUid) async => PosSaleReturns.fromJson({
        'invoiceUid': 'INV', 'invoiceNumber': 'INV-1', 'returnable': true,
        'lines': [
          {
            'invoiceLineUid': 'L1', 'lineNo': 1, 'productName': 'Phone X',
            'qtySold': 2, 'qtyReturned': 0, 'qtyRemaining': 2,
            'grossAmount': 2360, 'grossReturned': 0, 'serialNumbers': [imeiA, imeiB],
          }
        ],
      });

  @override
  Future<PosSaleReturn> returnItems(String invoiceUid, Map<String, dynamic> body,
      {required String idempotencyKey}) async {
    this.body = body;
    throw ApiException(statusCode: 409, message: 'stop here');
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

class _App extends AppController {
  @override
  AppData build() => AppData(
        me: Me(
            uid: 'U', username: 'boss', displayName: 'Boss', isRoot: true,
            activeCompanyUid: 'C-1', activeBranchUid: 'B-1', permissions: const {}),
        context: PosContext(
          organisationUid: 'ORG',
          company: Company(id: '1', uid: 'C-1', name: 'Test Co'),
          branch: Branch(
              id: '1', uid: 'B-1', companyId: '1', companyUid: 'C-1',
              code: 'HQ', name: 'HQ', isDefault: true, status: 'ACTIVE'),
        ),
        unitsByUid: {pcs.uid: pcs},
      );
}

class _Catalog implements CatalogService {
  final serialLookups = <String>[];

  @override
  Future<ProductBarcode> lookupBarcode(String companyId, String barcode) async {
    final p = {'1111111111111': phone, '2222222222222': bread}[barcode];
    if (p == null) throw ApiException(statusCode: 404, message: 'Not found.');
    return ProductBarcode(
        uid: 'BC', productId: p.id, productUid: p.uid, barcode: barcode,
        barcodeType: 'EAN13', uomId: null, primary: true,
        derivedQuantity: null, derivedAmount: null, valueKind: null);
  }

  @override
  Future<List<SerialHit>> findSerial(String number) async {
    serialLookups.add(number);
    return [
      if (number == imeiB) SerialHit(productUid: phone.uid, inStock: true),
      if (number.endsWith('9')) SerialHit(productUid: phone.uid, inStock: false),
    ];
  }

  @override
  Future<Product> getProduct(String uid) async =>
      [phone, bread].firstWhere((p) => p.uid == uid);

  @override
  Future<List<String>> listCategories(String companyId) async => const [];

  @override
  Future<List<Product>> searchProducts(String companyId,
          {String? q, String? category, int page = 0, int size = 50}) async =>
      const [];

  @override
  Future<Map<String, StockLevel>> stockByProduct(
          {String? q, int page = 0, int size = 200}) async =>
      const {};

  @override
  Future<List<ResolvedUnitPrice>> resolvePrices(List<String> productUids,
          {String? unitUid, String? customerUid, String? currency}) async =>
      const [];

  @override
  Future<List<ProductPrice>> listPrices(String productUid) async => const [];

  @override
  Future<List<ProductPack>> listPacks(String productUid) async => const [];

  @override
  dynamic noSuchMethod(Invocation invocation) =>
      throw UnimplementedError(invocation.memberName.toString());
}
