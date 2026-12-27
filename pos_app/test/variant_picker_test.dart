import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_client.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/core/api/token_manager.dart';
import 'package:pos_app/core/money.dart';
import 'package:pos_app/core/storage/secure_store.dart';
import 'package:pos_app/features/register/pharmacy_register.dart';
import 'package:pos_app/features/register/restaurant_register.dart';
import 'package:pos_app/features/register/supermarket_register.dart';
import 'package:pos_app/features/register/variant_picker.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/context.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/pos_scan.dart';
import 'package:pos_app/offline/blob_store.dart';
import 'package:pos_app/offline/offline_catalog.dart';
import 'package:pos_app/offline/offline_catalog_service.dart';
import 'package:pos_app/services/catalog_service.dart';
import 'package:pos_app/services/restaurant_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/providers.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Colours and sizes at the till (#489): one row per group in the search, a
/// picker behind it, and the exact variant for a scan or a full code.

Product _plain(String n) => Product(
    id: n, uid: 'P-$n', code: 'CODE-$n', name: 'Case $n', sellable: true,
    baseUnitUid: 'U-PCS', baseUnitCode: 'PCS', baseUnitName: 'Pieces',
    cost: const Money(0, 'TZS'), vatStatus: 'STANDARD',
    restrictedKind: RestrictedKind.none, status: 'ACTIVE');

Product _phone(String n, String gb, int gbOrder, String shade, int shadeOrder,
        {String? name, String group = 'G1'}) =>
    Product(
        id: n, uid: 'P-$n', code: 'CODE-$n', name: name ?? 'Phone X $gb $shade', sellable: true,
        baseUnitUid: 'U-PCS', baseUnitCode: 'PCS', baseUnitName: 'Pieces',
        cost: const Money(0, 'TZS'), vatStatus: 'STANDARD',
        restrictedKind: RestrictedKind.none, status: 'ACTIVE',
        variantGroupUid: group, variantGroupName: 'Phone X',
        attributes: [
          VariantAttribute(name: 'Storage', value: gb, sortOrder: gbOrder),
          VariantAttribute(name: 'Colour', value: shade, sortOrder: shadeOrder),
        ]);

final _small = _phone('1', '64GB', 10, 'Black', 10);
final _smallBlue = _phone('2', '64GB', 10, 'Blue', 20);
final _big = _phone('3', '128GB', 20, 'Black', 10);

class _FakeCatalog implements CatalogService {
  List<Product> all = [_small, _smallBlue, _big, _plain('9')];
  bool down = false;
  bool noneSold = false;
  final groupReads = <String>[];

  @override
  Future<List<Product>> searchProducts(String companyId,
          {String? q, String? category, int page = 0, int size = 50}) async =>
      [
        for (final p in all)
          if (p.name.toLowerCase().contains((q ?? '').toLowerCase()) ||
              p.code.toLowerCase().contains((q ?? '').toLowerCase()))
            p
      ];

  @override
  Future<List<Product>> searchMedicines(String companyId, {required String q, int size = 50}) =>
      searchProducts(companyId, q: q, size: size);

  @override
  Future<List<Product>> variantsOfGroup(String companyId, String groupUid) async {
    groupReads.add(groupUid);
    if (noneSold) return const [];
    if (down) throw ApiException(statusCode: null, isNetwork: true, message: 'down');
    return [for (final p in all) if (p.variantGroupUid == groupUid) p];
  }

  @override
  Future<ProductBarcode> lookupBarcode(String companyId, String barcode) async =>
      barcode == '6001' ? ProductBarcode(
          uid: 'B', productId: '2', productUid: 'P-2', barcode: barcode, barcodeType: 'EAN13',
          uomId: null, primary: true, derivedQuantity: null, derivedAmount: null, valueKind: null)
      : throw ApiException(statusCode: 404, message: 'Not found.');

  @override
  Future<Product> getProduct(String uid) async => all.firstWhere((p) => p.uid == uid);

  @override
  Future<List<String>> listCategories(String companyId) async => const [];

  @override
  Future<Map<String, StockLevel>> stockByProduct({String? q, int page = 0, int size = 200}) async =>
      {'1': const StockLevel(quantity: 5)};

  @override
  Future<List<ResolvedUnitPrice>> resolvePrices(List<String> productUids,
          {String? unitUid, String? customerUid, String? currency}) async =>
      const [];

  @override
  Future<List<ProductPrice>> listPrices(String productUid) async => const [];

  @override
  Future<List<ProductPack>> listPacks(String productUid) async => const [];

  @override
  Future<PosScanResult?> scan(String companyId, String code,
          {String? customerUid, String? currency}) async =>
      null;

  @override
  dynamic noSuchMethod(Invocation invocation) =>
      throw UnimplementedError(invocation.memberName.toString());
}

class _TestApp extends AppController {
  @override
  AppData build() => AppData(
        context: PosContext(
          organisationUid: 'ORG',
          company: Company(id: '1', uid: 'C-1', name: 'Test Co'),
          branch: Branch(
              id: '1', uid: 'B-1', companyId: '1', companyUid: 'C-1',
              code: 'HQ', name: 'HQ', isDefault: true, status: 'ACTIVE'),
        ),
        unitsByUid: {
          'U-PCS': Unit(
              id: '1', uid: 'U-PCS', code: 'PCS', name: 'Pieces', symbol: 'pc',
              decimalPlaces: 0, fractional: false),
        },
      );
}

class _Api extends ApiClient {
  _Api()
      : super(
            apiBase: 'http://erp.test/api/v1',
            tokens: TokenManager(apiBase: 'http://erp.test/api/v1', store: SecureStore()));
  final paths = <String>[];

  @override
  Future<dynamic> get(String path, {Map<String, dynamic>? query}) async {
    paths.add(path);
    return [_small.toJson()];
  }
}

/// A restaurant with one table and one open order on it.
class _RestaurantApi extends ApiClient {
  _RestaurantApi()
      : super(
            apiBase: 'http://erp.test/api/v1',
            tokens: TokenManager(apiBase: 'http://erp.test/api/v1', store: SecureStore()));

  /// The product ids put on the order.
  final added = <String>[];
  static const _order = {
    'uid': 'O1', 'orderNumber': '1', 'orderType': 'DINE_IN', 'status': 'OPEN',
    'tableUid': 'T1', 'tableName': 'Table 1', 'lines': [],
  };

  @override
  Future<dynamic> get(String path, {Map<String, dynamic>? query}) async => switch (path) {
        '/restaurant/tables' => [{'uid': 'T1', 'name': 'Table 1', 'active': true, 'status': 'ACTIVE'}],
        '/restaurant/orders' => [_order],
        '/restaurant/orders/uid/O1' => _order,
        _ => [],
      };

  @override
  Future<dynamic> post(String path,
      {Object? body, Map<String, dynamic>? query, String? idempotencyKey, String? xRequestId,
      bool noAuth = false}) async {
    if (path.endsWith('/lines')) added.add('${(body as Map)['productId']}');
    return _order;
  }
}

void main() {
  group('collapseVariants', () {
    test('several hits of one group become one row, in the place of the first', () {
      final r = collapseVariants([_plain('9'), _small, _smallBlue, _plain('8'), _big], 'x');
      expect(r.rows.map((p) => p.id), ['9', '1', '8']);
      expect(r.groups, {'P-1'});
    });

    test('a lone hit and ungrouped products stay as they are', () {
      final hits = [_small, _plain('8'), _plain('9')];
      final r = collapseVariants(hits, 'x');
      expect(r.rows, hits);
      expect(r.groups, isEmpty);
    });

    test('the product whose code was typed in full stays itself', () {
      final r = collapseVariants([_smallBlue, _small, _big], 'code-2');
      expect(r.rows.map((p) => p.id), ['2', '1']);
      expect(r.groups, {'P-1'});
    });

    test('two groups are two rows', () {
      final other = [
        _phone('5', 'S', 1, 'Red', 1, group: 'G2'),
        _phone('6', 'M', 2, 'Red', 1, group: 'G2')
      ];
      expect(collapseVariants([_small, ...other, _big], '').groups, {'P-1', 'P-5'});
    });
  });

  group('the group on the product', () {
    test('survives the offline cache, and is absent from a product without one', () {
      final back = Product.fromJson(_smallBlue.toJson());
      expect(back.variantGroupUid, 'G1');
      expect(back.variantGroupName, 'Phone X');
      expect(back.attributes.map((a) => '${a.name}=${a.value}/${a.sortOrder}'),
          ['Storage=64GB/10', 'Colour=Blue/20']);
      expect(_plain('9').toJson().keys, isNot(contains('variantGroupUid')));
      expect(Product.fromJson(_plain('9').toJson()).attributes, isEmpty);
    });

    test('offline the picker is answered from the cache, in the office order', () async {
      final api = _Api();
      final cache = OfflineCatalog(MemoryBlobStore());
      await cache.save(CatalogSnapshot(companyId: '1', branchUid: 'B-1', products: {
        for (final p in [_big, _plain('9'), _smallBlue, _small]) p.uid: p
      }));
      var offline = true;
      String branch = 'B-1';
      final svc = OfflineAwareCatalogService(api,
          cache: cache, isOffline: () => offline, activeBranchUid: () => branch);

      expect((await svc.variantsOfGroup('1', 'G1')).map((p) => p.id), ['1', '2', '3']);
      branch = 'B-2';
      expect(await svc.variantsOfGroup('1', 'G1'), isEmpty);
      expect(api.paths, isEmpty);

      offline = false;
      expect((await svc.variantsOfGroup('1', 'G1')).single.uid, 'P-1');
      expect(api.paths, ['/product-variant-groups/uid/G1/sellable']);
    });
  });

  group('the register', () {
    late _FakeCatalog catalog;

    Future<void> pump(WidgetTester tester, {Widget till = const SupermarketRegister()}) async {
      tester.view.physicalSize = const Size(1600, 1000);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      catalog = _FakeCatalog();
      await tester.pumpWidget(ProviderScope(
        overrides: [
          catalogServiceProvider.overrideWithValue(catalog),
          appControllerProvider.overrideWith(_TestApp.new),
        ],
        child: MaterialApp(home: Scaffold(body: till)),
      ));
      await tester.pump();
    }

    Future<void> settle(WidgetTester tester) async {
      for (var i = 0; i < 10; i++) {
        await tester.pump(const Duration(milliseconds: 100));
      }
    }

    Future<void> type(WidgetTester tester, String text) async {
      await tester.enterText(find.byWidgetPredicate((w) => w is TextField && w.onSubmitted != null).first, text);
      await settle(tester);
    }

    Future<void> enter(WidgetTester tester) async {
      await tester.testTextInput.receiveAction(TextInputAction.go);
      await settle(tester);
    }

    List<String> cart(WidgetTester tester) => ProviderScope.containerOf(
            tester.element(find.byType(Scaffold).first))
        .read(cartProvider)
        .activeLines
        .map((l) => l.product.name)
        .toList();

    testWidgets('the restaurant menu shows the group once and sends the chosen one', (tester) async {
      tester.view.physicalSize = const Size(1600, 1000);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      SharedPreferences.setMockInitialValues({});
      catalog = _FakeCatalog();
      final api = _RestaurantApi();
      await tester.pumpWidget(ProviderScope(
        overrides: [
          catalogServiceProvider.overrideWithValue(catalog),
          restaurantServiceProvider.overrideWithValue(RestaurantService(api)),
          appControllerProvider.overrideWith(_TestApp.new),
        ],
        child: const MaterialApp(home: Scaffold(body: RestaurantRegister())),
      ));
      await settle(tester);
      await tester.tap(find.text('Table 1').first);
      await settle(tester);

      expect(find.text('Phone X'), findsOneWidget);
      expect(find.text('Phone X 64GB Blue'), findsNothing);
      await tester.tap(find.text('Phone X'));
      await settle(tester);
      expect(api.added, isEmpty, reason: 'it asks first');
      await tester.tap(find.text('Phone X 64GB Blue'));
      await settle(tester);
      await tester.tap(find.text('Case 9'));
      await settle(tester);

      expect(api.added, ['2', '9']);
      await tester.pumpWidget(const SizedBox()); // stops the floor's timer
    });

    testWidgets('the pharmacy till asks which one instead of taking the first', (tester) async {
      await pump(tester, till: const PharmacyRegister());
      await type(tester, 'phone');
      await enter(tester);
      expect(cart(tester), isEmpty);
      await tester.tap(find.text('Phone X 64GB Blue'));
      await settle(tester);
      expect(cart(tester), ['Phone X 64GB Blue']);
      expect(catalog.groupReads, ['G1']);
    });

    testWidgets('pharmacy: closing adds nothing; a full code or a single hit adds at once',
        (tester) async {
      await pump(tester, till: const PharmacyRegister());
      await type(tester, 'phone');
      await enter(tester);
      await tester.tap(find.byIcon(Icons.close));
      await settle(tester);
      expect(cart(tester), isEmpty);
      await type(tester, 'code-2');
      await enter(tester);
      await type(tester, 'case');
      await enter(tester);
      expect(cart(tester), ['Phone X 64GB Blue', 'Case 9']);
    });

    testWidgets('pharmacy: with nothing in the group read, what was found is offered',
        (tester) async {
      await pump(tester, till: const PharmacyRegister());
      catalog.noneSold = true;
      await type(tester, 'phone');
      await enter(tester);
      await tester.tap(find.text('Phone X 128GB Black'));
      await settle(tester);
      expect(cart(tester), ['Phone X 128GB Black']);
    });

    testWidgets('one row for the group; the picker adds the chosen variant', (tester) async {
      await pump(tester);
      await type(tester, 'phone');
      expect(find.text('Phone X'), findsOneWidget);
      expect(find.text('Several options'), findsOneWidget);
      expect(find.text('Phone X 64GB Black'), findsNothing);

      await tester.tap(find.text('Phone X'));
      await settle(tester);
      expect(cart(tester), isEmpty);
      expect(find.byType(ListTile), findsNWidgets(3));

      await tester.tap(find.widgetWithText(ChoiceChip, 'Blue'));
      await settle(tester);
      expect(find.byType(ListTile), findsOneWidget);
      await tester.tap(find.text('Phone X 64GB Blue'));
      await settle(tester);

      expect(cart(tester), ['Phone X 64GB Blue']);
      expect(find.byType(Dialog), findsNothing);
      expect(tester.widget<TextField>(find.byWidgetPredicate((w) => w is TextField && w.onSubmitted != null).first).controller!.text, isEmpty);
    });

    testWidgets('Enter opens the picker too; closing it adds nothing', (tester) async {
      await pump(tester);
      await type(tester, 'phone');
      await enter(tester);
      expect(find.byType(Dialog), findsOneWidget);
      await tester.tap(find.byIcon(Icons.close));
      await settle(tester);
      expect(cart(tester), isEmpty);
      expect(find.text('Several options'), findsOneWidget);
    });

    testWidgets('values that no variant has together say so', (tester) async {
      await pump(tester);
      await type(tester, 'phone');
      await enter(tester);
      await tester.tap(find.widgetWithText(ChoiceChip, '128GB'));
      await tester.tap(find.widgetWithText(ChoiceChip, 'Blue'));
      await settle(tester);
      expect(find.textContaining('None like that'), findsOneWidget);
    });

    testWidgets('a scan, a full code and a single hit add that variant at once', (tester) async {
      await pump(tester);
      for (final text in ['6001', 'CODE-3', '64gb black']) {
        await tester.enterText(find.byWidgetPredicate((w) => w is TextField && w.onSubmitted != null).first, text);
        await enter(tester);
      }
      expect(cart(tester).toSet(),
          {'Phone X 64GB Blue', 'Phone X 128GB Black', 'Phone X 64GB Black'});
      expect(catalog.groupReads, isEmpty);
    });

    testWidgets('stock is only called missing where the read covered the product', (tester) async {
      await pump(tester);
      catalog.all = [_small, _smallBlue, _phone('4', '128GB', 20, 'Blue', 20, name: 'Old phone')];
      await type(tester, 'phone');
      await enter(tester);
      Finder on(String name, String text) => find.descendant(
          of: find.widgetWithText(ListTile, name), matching: find.textContaining(text));
      expect(on('Phone X 64GB Black', '5'), findsWidgets);
      expect(on('Phone X 64GB Blue', 'Out of stock'), findsOneWidget);
      expect(on('Old phone', 'Out of stock'), findsNothing);
    });

    testWidgets('a group with nothing on sale here lists what was found', (tester) async {
      await pump(tester);
      await type(tester, 'phone');
      catalog.noneSold = true;
      await enter(tester);
      expect(find.byType(Dialog), findsNothing);
      expect(find.text('Several options'), findsNothing);
      expect(find.text('Phone X 64GB Blue'), findsOneWidget);
      await tester.tap(find.text('Phone X 64GB Blue'));
      await settle(tester);
      expect(cart(tester), ['Phone X 64GB Blue']);
    });

    testWidgets('a lost connection says so and keeps the results', (tester) async {
      await pump(tester);
      await type(tester, 'phone');
      catalog.down = true;
      await enter(tester);
      expect(find.byType(Dialog), findsNothing);
      expect(find.text(ApiException.unreachableMessage), findsOneWidget);
      expect(find.text('Several options'), findsOneWidget);
      await tester.pump(const Duration(seconds: 5));
    });
  });
}
