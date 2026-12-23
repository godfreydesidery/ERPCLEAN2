import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_client.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/core/api/token_manager.dart';
import 'package:pos_app/core/money.dart';
import 'package:pos_app/core/storage/secure_store.dart';
import 'package:pos_app/features/register/supermarket_register.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/context.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/pos_scan.dart';
import 'package:pos_app/offline/offline_catalog.dart';
import 'package:pos_app/services/catalog_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/providers.dart';
import 'package:pos_app/state/stock_cache.dart';

/// ERP G-54 — POS lane speed: one round trip per scan, one request per page of
/// the offline catalogue, and the old calls whenever the server predates them.
void main() {
  final pcs = Unit(
      id: '1', uid: 'U-PCS', code: 'PCS', name: 'Pieces', symbol: 'pc',
      decimalPlaces: 0, fractional: false);
  final ctn = Unit(
      id: '2', uid: 'U-CTN', code: 'CTN', name: 'Carton', symbol: null,
      decimalPlaces: 0, fractional: false);

  Product product(String n, {String status = 'ACTIVE'}) => Product(
      id: n, uid: 'P-$n', code: 'CODE-$n', name: 'Product $n', sellable: true,
      baseUnitUid: pcs.uid, baseUnitCode: pcs.code, baseUnitName: pcs.name,
      cost: const Money(0, 'TZS'), vatStatus: 'STANDARD',
      restrictedKind: RestrictedKind.none, status: status);

  final a = product('A');
  final cartonPack = ProductPack(uid: 'PK-1', unitUid: ctn.uid, unitCode: 'CTN',
      unitName: 'Carton', factorToBase: 24, barcode: 'CTN-A24', saleDefault: false);

  // ------------------------------------------------------------------ register

  group('register scan (POS-G08)', () {
    late _LaneCatalog catalog;

    Future<ProviderContainer> pumpRegister(WidgetTester tester) async {
      tester.view.physicalSize = const Size(1600, 1000);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      await tester.pumpWidget(ProviderScope(
        overrides: [
          catalogServiceProvider.overrideWithValue(catalog),
          appControllerProvider.overrideWith(() => _TestApp(pcs, ctn)),
        ],
        child: const MaterialApp(home: Scaffold(body: SupermarketRegister())),
      ));
      await tester.pump();
      return ProviderScope.containerOf(tester.element(find.byType(SupermarketRegister)));
    }

    Future<void> scan(WidgetTester tester, String code) async {
      await tester.enterText(find.byType(TextField).first, code);
      await tester.testTextInput.receiveAction(TextInputAction.go);
      for (var i = 0; i < 10; i++) {
        await tester.pump(const Duration(milliseconds: 100));
      }
    }

    setUp(() => catalog = _LaneCatalog(a));

    testWidgets('one request rings, prices and stock-checks the item', (tester) async {
      catalog.scans['6001234567890'] = PosScanResult(
        found: true, matchedBy: 'BARCODE', product: a,
        barcode: _barcode('6001234567890', a, null),
        price: const ResolvedUnitPrice(productUid: 'P-A', unitUid: 'U-PCS',
            status: UnitPriceStatus.resolved, amount: 1180, currency: 'TZS', vatInclusive: true),
        stock: {'A': const StockLevel(quantity: 7)},
      );
      final c = await pumpRegister(tester);

      await scan(tester, '6001234567890');

      final line = c.read(cartProvider).activeLines.single;
      expect(line.product.uid, 'P-A');
      expect(line.unitPricePreview, 1180, reason: 'the scan carried the price');
      expect(c.read(stockCacheProvider).levelForProduct('A')?.quantity, 7);
      expect(catalog.calls, ['scan:6001234567890'],
          reason: 'no lookup, product, pack, price or stock request of its own');
    });

    testWidgets('a carton label rings the carton at the carton price', (tester) async {
      catalog.scans['CTN-A24'] = PosScanResult(
        found: true, matchedBy: 'BARCODE', product: a,
        barcode: _barcode('CTN-A24', a, ctn.id), packs: [cartonPack], unitUid: ctn.uid,
        price: const ResolvedUnitPrice(productUid: 'P-A', unitUid: 'U-CTN',
            status: UnitPriceStatus.resolved, amount: 24000, currency: 'TZS', vatInclusive: true),
      );
      final c = await pumpRegister(tester);

      await scan(tester, 'CTN-A24');

      final line = c.read(cartProvider).activeLines.single;
      expect(line.unit.code, 'CTN');
      expect(line.unitFactor, 24);
      expect(line.unitPricePreview, 24000);
      expect(catalog.calls.where((x) => x.startsWith('resolve')), isEmpty);
      expect(catalog.calls, contains('stock:CODE-A'),
          reason: 'no stock in the answer (no STOCK.VIEW): read as before');
    });

    testWidgets("a refused scan shows the server's words", (tester) async {
      catalog.scans['6009999999999'] =
          const PosScanResult(found: false, refusal: 'This item is not sold at this branch.');
      final c = await pumpRegister(tester);

      await scan(tester, '6009999999999');

      expect(c.read(cartProvider).activeLines, isEmpty);
      expect(find.text('This item is not sold at this branch.'), findsOneWidget);
      expect(catalog.calls.where((x) => x.startsWith('lookup')), isEmpty);
      await tester.pump(const Duration(seconds: 4));
    });

    testWidgets('an older server (no one-trip read) still scans with the separate calls',
        (tester) async {
      catalog.scanSupported = false;
      final c = await pumpRegister(tester);

      await scan(tester, '1111111111111');

      expect(c.read(cartProvider).activeLines.single.product.uid, 'P-A');
      expect(catalog.calls, containsAllInOrder(
          ['scan:1111111111111', 'lookup:1111111111111', 'product:P-A']));
    });

    testWidgets('a price label goes to the existing refusal, never rung', (tester) async {
      catalog.scans['2100012001234'] = PosScanResult(
        found: true, matchedBy: 'BARCODE', product: a,
        barcode: ProductBarcode(uid: 'BC', productId: 'A', productUid: 'P-A',
            barcode: '2100012001234', barcodeType: 'EMBEDDED_PRICE', uomId: null,
            primary: false, derivedQuantity: null, derivedAmount: 1200, valueKind: 'PRICE'),
      );
      catalog.priceLabels.add('2100012001234');
      final c = await pumpRegister(tester);

      await scan(tester, '2100012001234');

      expect(c.read(cartProvider).activeLines, isEmpty);
      expect(find.textContaining("Price-embedded labels aren't supported yet"), findsOneWidget);
      await tester.pump(const Duration(seconds: 4));
    });
  });

  // ------------------------------------------------------------ service / wire

  group('CatalogService one-trip reads', () {
    test('scan parses the answer and sums stock rows per product', () async {
      final api = _ScriptedApi({
        '/pos/scan': {
          'found': true,
          'matchedBy': 'CODE',
          'product': _productJson('A'),
          'packs': [],
          'price': {'productUid': 'P-A', 'unitUid': 'U-PCS', 'amount': 500, 'status': 'RESOLVED'},
          'stock': [
            {'productId': 'A', 'quantity': 2},
            {'productId': 'A', 'quantity': 3},
          ],
        },
      });
      final r = await CatalogService(api).scan('10', 'code-a', currency: 'TZS');

      expect(r!.found, isTrue);
      expect(r.product!.uid, 'P-A');
      expect(r.price!.amount, 500);
      expect(r.stock!['A']!.quantity, 5);
      expect(api.gets.single.query, {'companyId': '10', 'code': 'code-a', 'currency': 'TZS'});
    });

    test('a 404 means an older server: null, and never asked again', () async {
      final api = _ScriptedApi({}, notFound: {'/pos/scan', '/pos/catalogue'});
      final svc = CatalogService(api);

      expect(await svc.scan('10', 'x'), isNull);
      expect(await svc.posCataloguePage('10', page: 0), isNull);
      expect(await svc.scan('10', 'y'), isNull);
      expect(api.gets.map((g) => g.path), ['/pos/scan'], reason: 'latched after the first 404');
    });

    test('an unreachable server is still reported as unreachable', () async {
      final api = _ScriptedApi({}, unreachable: true);
      expect(() => CatalogService(api).scan('10', 'x'),
          throwsA(isA<ApiException>().having((e) => e.isUnreachable, 'unreachable', isTrue)));
    });
  });

  // ----------------------------------------------------------- offline sweep

  group('offline catalogue (POS-G30)', () {
    test('pages the catalogue with barcodes and packs — no request per product', () async {
      final b = product('B');
      final archived = product('Z', status: 'ARCHIVED');
      final svc = _SweepServer(pages: [
        [
          PosCatalogueItem(product: a, barcodes: [_barcode('6001', a, null), _barcode('CTN-A24', a, ctn.id)],
              packs: [cartonPack]),
          PosCatalogueItem(product: b),
          PosCatalogueItem(product: archived, barcodes: [_barcode('999', archived, null)]),
        ],
      ]);
      final snap = await OfflineCatalogRefresher(svc, clock: () => DateTime.utc(2026, 12, 23, 8))
          .build(
        previous: const CatalogSnapshot(),
        companyId: '10',
        branchUid: 'BR1',
        currency: 'TZS',
        walkIn: null,
        unitsByUid: {pcs.uid: pcs, ctn.uid: ctn},
        vatRates: const {},
      );

      expect(snap.products.keys, unorderedEquals(['P-A', 'P-B']));
      expect(snap.barcodes['6001']!.productUid, 'P-A');
      expect(snap.barcodes['CTN-A24']!.unitId, ctn.id);
      expect(snap.barcodes.containsKey('999'), isFalse);
      expect(snap.packs['P-A']!.single.factor, 24);
      expect(snap.sweptAt, DateTime.utc(2026, 12, 23, 8));
      expect(snap.prices.containsKey(CatalogSnapshot.priceKey('P-A', ctn.uid)), isTrue);
      expect(svc.perProduct, isEmpty, reason: 'no barcode or pack request per product');
      expect(svc.listPages, isEmpty, reason: 'the old product list is not paged too');

      // The saved format is the one older builds read.
      final again = CatalogSnapshot.fromJson(snap.toJson());
      expect(again.barcodes['CTN-A24']!.unitId, ctn.id);
      expect(again.packs['P-A']!.single.unitUid, ctn.uid);
    });

    test('against an older server it pages and sweeps product by product, as before', () async {
      final svc = _SweepServer(pages: null, listed: [a]);
      final snap = await OfflineCatalogRefresher(svc).build(
        previous: const CatalogSnapshot(),
        companyId: '10',
        branchUid: 'BR1',
        currency: 'TZS',
        walkIn: null,
        unitsByUid: {pcs.uid: pcs},
        vatRates: const {},
      );

      expect(snap.products.keys, ['P-A']);
      expect(svc.listPages, [0]);
      expect(svc.perProduct, ['barcodes:P-A', 'packs:P-A']);
      expect(snap.barcodes['BC-P-A']!.productUid, 'P-A');
    });
  });
}

ProductBarcode _barcode(String value, Product p, String? uomId) => ProductBarcode(
    uid: 'BC-$value', productId: p.id, productUid: p.uid, barcode: value,
    barcodeType: 'CODE128', uomId: uomId, primary: uomId == null,
    derivedQuantity: null, derivedAmount: null, valueKind: null);

Map<String, dynamic> _productJson(String n) => {
      'id': n,
      'uid': 'P-$n',
      'code': 'CODE-$n',
      'name': 'Product $n',
      'sellable': true,
      'baseUnitUid': 'U-PCS',
      'baseUnitCode': 'PCS',
      'baseUnitName': 'Pieces',
      'cost': {'amount': '0', 'currency': 'TZS'},
      'vatStatus': 'STANDARD',
      'status': 'ACTIVE',
    };

class _TestApp extends AppController {
  _TestApp(this.pcs, this.ctn);
  final Unit pcs;
  final Unit ctn;

  @override
  AppData build() => AppData(
        context: PosContext(
          organisationUid: 'ORG',
          company: Company(id: '1', uid: 'C-1', name: 'Test Co'),
          branch: Branch(
              id: '1', uid: 'B-1', companyId: '1', companyUid: 'C-1',
              code: 'HQ', name: 'HQ', isDefault: true, status: 'ACTIVE'),
        ),
        unitsByUid: {pcs.uid: pcs, ctn.uid: ctn},
      );
}

/// A catalogue server that records every call. [scans] answers the one-trip
/// read; with [scanSupported] false it behaves like an older ERP.
class _LaneCatalog implements CatalogService {
  _LaneCatalog(this.a);
  final Product a;

  final scans = <String, PosScanResult>{};
  final priceLabels = <String>{};
  bool scanSupported = true;
  final calls = <String>[];

  @override
  Future<PosScanResult?> scan(String companyId, String code,
      {String? customerUid, String? currency}) async {
    calls.add('scan:$code');
    await Future<void>.delayed(const Duration(milliseconds: 30));
    if (!scanSupported) return null;
    return scans[code] ?? const PosScanResult(found: false);
  }

  @override
  Future<ProductBarcode> lookupBarcode(String companyId, String barcode) async {
    calls.add('lookup:$barcode');
    if (priceLabels.contains(barcode)) {
      return ProductBarcode(uid: 'BC', productId: a.id, productUid: a.uid, barcode: barcode,
          barcodeType: 'EMBEDDED_PRICE', uomId: null, primary: false,
          derivedQuantity: null, derivedAmount: 1200, valueKind: 'PRICE');
    }
    if (barcode != '1111111111111') throw ApiException(statusCode: 404, message: 'Not found.');
    return _barcode(barcode, a, null);
  }

  @override
  Future<Product> getProduct(String uid) async {
    calls.add('product:$uid');
    return a;
  }

  @override
  Future<List<String>> listCategories(String companyId) async => const [];

  @override
  Future<List<Product>> searchProducts(String companyId,
      {String? q, String? category, int page = 0, int size = 50}) async {
    calls.add('search:$q');
    return const [];
  }

  @override
  Future<Map<String, StockLevel>> stockByProduct({String? q, int page = 0, int size = 200}) async {
    calls.add('stock:$q');
    return const {};
  }

  @override
  Future<List<ResolvedUnitPrice>> resolvePrices(List<String> productUids,
      {String? unitUid, String? customerUid, String? currency}) async {
    calls.add('resolve:${productUids.join(',')}');
    return const [];
  }

  @override
  Future<List<ProductPack>> listPacks(String productUid) async {
    calls.add('packs:$productUid');
    return const [];
  }

  @override
  dynamic noSuchMethod(Invocation invocation) =>
      throw UnimplementedError(invocation.memberName.toString());
}

/// The refresher's server: [pages] answers the paged catalogue (null = an
/// older ERP without it), [listed] the old product list.
class _SweepServer implements CatalogService {
  _SweepServer({required this.pages, this.listed = const []});
  final List<List<PosCatalogueItem>>? pages;
  final List<Product> listed;
  final listPages = <int>[];
  final perProduct = <String>[];

  @override
  Future<List<PosCatalogueItem>?> posCataloguePage(String companyId,
      {required int page, int size = 200}) async {
    final p = pages;
    if (p == null) return null;
    return page < p.length ? p[page] : const [];
  }

  @override
  Future<List<Product>> listProductsPage(String companyId, {required int page, int size = 200}) async {
    listPages.add(page);
    return page == 0 ? listed : const [];
  }

  @override
  Future<List<String>> listCategories(String companyId) async => const [];

  @override
  Future<List<ProductBarcode>> listBarcodes(String productUid) async {
    perProduct.add('barcodes:$productUid');
    return [
      ProductBarcode(uid: 'B', productId: '1', productUid: productUid, barcode: 'BC-$productUid',
          barcodeType: 'EAN13', uomId: null, primary: true,
          derivedQuantity: null, derivedAmount: null, valueKind: null),
    ];
  }

  @override
  Future<List<ProductPack>> listPacks(String productUid) async {
    perProduct.add('packs:$productUid');
    return const [];
  }

  @override
  Future<List<ResolvedUnitPrice>> resolvePrices(List<String> productUids,
          {String? unitUid, String? customerUid, String? currency}) async =>
      [
        for (final uid in productUids)
          ResolvedUnitPrice(productUid: uid, unitUid: unitUid ?? 'U-PCS',
              status: UnitPriceStatus.resolved, amount: 1000, currency: 'TZS'),
      ];

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

/// An API client that answers scripted GETs, a 404 for [notFound] paths, or
/// fails as an unreachable server.
class _ScriptedApi extends ApiClient {
  _ScriptedApi(this.answers, {this.notFound = const {}, this.unreachable = false})
      : super(
            apiBase: 'http://erp.test/api/v1',
            tokens: TokenManager(apiBase: 'http://erp.test/api/v1', store: SecureStore()));

  final Map<String, dynamic> answers;
  final Set<String> notFound;
  final bool unreachable;
  final gets = <({String path, Map<String, dynamic> query})>[];

  @override
  Future<dynamic> get(String path, {Map<String, dynamic>? query}) async {
    gets.add((path: path, query: {...?query}));
    if (unreachable) {
      throw ApiException(statusCode: null, isNetwork: true, message: 'Cannot reach the ERP.');
    }
    if (notFound.contains(path)) throw ApiException(statusCode: 404, message: 'Not found.');
    return answers[path];
  }
}
