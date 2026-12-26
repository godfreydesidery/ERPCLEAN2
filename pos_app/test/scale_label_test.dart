import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_client.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/core/api/token_manager.dart';
import 'package:pos_app/core/storage/secure_store.dart';
import 'package:pos_app/features/register/pharmacy_register.dart';
import 'package:pos_app/features/register/supermarket_register.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/context.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/pos_scan.dart';
import 'package:pos_app/offline/blob_store.dart';
import 'package:pos_app/offline/offline_catalog.dart';
import 'package:pos_app/offline/offline_catalog_service.dart';
import 'package:pos_app/services/catalog_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/providers.dart';

/// #494: a scale label with the price on it ("beef, 7,450") rings at exactly
/// that price; the weight follows from today's price.

const _priceLabel = '2200001074503'; // 22 + 00001 + 07450 + check digit
const _weightLabel = '2100001015006'; // 21 + 00001 + 01500 (1.5 kg)

Product _product(String unit, {bool serials = false}) => Product.fromJson({
      'id': '1', 'uid': 'P1', 'code': 'MEAT', 'name': 'Beef', 'sellable': true,
      'status': 'ACTIVE', 'vatStatus': 'STANDARD', 'baseUnitUid': unit, 'serialTracked': serials,
    });

final _kg = Unit.fromJson({'id': '1', 'uid': 'KG', 'code': 'KG', 'name': 'Kilogram',
  'fractional': true, 'dimensionType': 'WEIGHT'});
final _pcs = Unit.fromJson({'id': '2', 'uid': 'PC', 'code': 'PCS', 'name': 'Piece',
  'fractional': true, 'dimensionType': 'COUNT'});

ScaleLabelRule _rule(String prefix, String kind, int decimals) => ScaleLabelRule(
    prefix: prefix, valueKind: kind, itemStart: 2, itemLength: 5,
    valueStart: 7, valueLength: 5, valueDecimals: decimals);

ProductBarcode _label(double? amount) => ProductBarcode(uid: 'B', productId: '1',
    productUid: 'P1', barcode: _priceLabel, barcodeType: 'EAN13', uomId: null, primary: true,
    derivedQuantity: null, derivedAmount: amount, valueKind: 'PRICE');

ResolvedUnitPrice _price(double amount, String unit, {bool inclusive = true}) => ResolvedUnitPrice(
    productUid: 'P1', unitUid: unit, status: UnitPriceStatus.resolved, amount: amount,
    currency: 'TZS', vatInclusive: inclusive);

/// A server with or without the one-trip scan.
class _Catalog implements CatalogService {
  _Catalog({required this.product, required this.oneTrip, this.amount = 7450, this.unitPrice = 12000});
  final Product product;
  final bool oneTrip;
  final double? amount;
  final double unitPrice;

  @override
  Future<PosScanResult?> scan(String companyId, String code,
          {String? customerUid, String? currency}) async =>
      oneTrip
          ? PosScanResult(found: true, matchedBy: 'BARCODE', product: product,
              barcode: _label(amount), price: _price(unitPrice, product.baseUnitUid!))
          : null;

  @override
  Future<ProductBarcode> lookupBarcode(String companyId, String barcode) async =>
      barcode == _priceLabel ? _label(amount) : throw ApiException(statusCode: 404, message: 'x');

  @override
  Future<Product> getProduct(String uid) async => product;

  @override
  Future<List<ResolvedUnitPrice>> resolvePrices(List<String> productUids,
          {String? unitUid, String? customerUid, String? currency}) async =>
      [_price(unitPrice, product.baseUnitUid!)];

  @override
  Future<List<String>> listCategories(String companyId) async => const [];
  @override
  Future<List<Product>> searchProducts(String companyId,
          {String? q, String? category, int page = 0, int size = 50}) async => const [];
  @override
  Future<List<Product>> searchMedicines(String companyId, {required String q, int size = 50}) =>
      searchProducts(companyId, q: q, size: size);

  @override
  Future<Map<String, StockLevel>> stockByProduct({String? q, int page = 0, int size = 200}) async =>
      const {};
  @override
  Future<List<ProductPack>> listPacks(String productUid) async => const [];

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
          branch: Branch(id: '1', uid: 'B-1', companyId: '1', companyUid: 'C-1',
              code: 'HQ', name: 'HQ', isDefault: true, status: 'ACTIVE'),
        ),
        unitsByUid: {'KG': _kg, 'PC': _pcs},
      );
}

/// The server's list of label rules, or a refusal.
class _RuleServer implements CatalogService {
  _RuleServer(this.rules);
  List<ScaleLabelRule>? rules;

  @override
  Future<List<ScaleLabelRule>> listScaleLabelRules(String companyId) async =>
      rules ?? (throw ApiException(statusCode: 403, message: 'no'));
  @override
  Future<List<PosCatalogueItem>?> posCataloguePage(String companyId,
          {required int page, int size = 200}) async =>
      [PosCatalogueItem(product: _product('KG'), barcodes: const [], packs: const [])];
  @override
  Future<List<String>> listCategories(String companyId) async => const [];
  @override
  Future<List<ResolvedUnitPrice>> resolvePrices(List<String> productUids,
          {String? unitUid, String? customerUid, String? currency}) async =>
      const [];
  @override
  dynamic noSuchMethod(Invocation invocation) =>
      throw UnimplementedError(invocation.memberName.toString());
}

void main() {
  for (final (name, till) in <(String, Widget)>[
    ('supermarket', const SupermarketRegister()),
    ('pharmacy', const PharmacyRegister()),
  ]) {
    for (final oneTrip in [true, false]) {
      group('$name till, ${oneTrip ? 'one-trip' : 'older'} server:', () {
        late ProviderContainer box;

        Future<void> scan(WidgetTester t, _Catalog catalog, {int times = 1}) async {
          t.view.physicalSize = const Size(1600, 1000);
          t.view.devicePixelRatio = 1;
          addTearDown(t.view.reset);
          await t.pumpWidget(ProviderScope(
            overrides: [
              catalogServiceProvider.overrideWithValue(catalog),
              appControllerProvider.overrideWith(_TestApp.new),
            ],
            child: MaterialApp(home: Scaffold(body: till)),
          ));
          await t.pump();
          box = ProviderScope.containerOf(t.element(find.byType(Scaffold).first));
          for (var n = 0; n < times; n++) {
            await t.enterText(find.byWidgetPredicate((w) => w is TextField && w.onSubmitted != null).first, _priceLabel);
            await t.testTextInput.receiveAction(TextInputAction.go);
            for (var i = 0; i < 10; i++) {
              await t.pump(const Duration(milliseconds: 100));
            }
          }
        }

        testWidgets('the line totals the label price and sends it', (t) async {
          await scan(t, _Catalog(product: _product('KG'), oneTrip: oneTrip));
          final line = box.read(cartProvider).activeLines.single;
          expect(line.saleAmount, 7450);
          expect(line.previewGross, 7450);
          expect(line.quantity, closeTo(0.620833, 1e-9)); // 7,450 / 12,000 a kilo
          final sent = (box.read(cartProvider).buildRequest('S')['lines'] as List).single as Map;
          expect(sent['saleAmount'], 7450);
        });

        testWidgets('a price changed since the label was printed: the label is honoured',
            (t) async {
          await scan(t, _Catalog(product: _product('KG'), oneTrip: oneTrip, unitPrice: 14900));
          final line = box.read(cartProvider).activeLines.single;
          expect(line.previewGross, 7450);
          expect(line.quantity, 0.5);
        });

        testWidgets('two trays are two lines', (t) async {
          await scan(t, _Catalog(product: _product('KG'), oneTrip: oneTrip), times: 2);
          expect(box.read(cartProvider).activeLines.map((l) => l.previewGross), [7450, 7450]);
        });

        testWidgets('an item sold in whole pieces is refused, never rung', (t) async {
          await scan(t, _Catalog(product: _product('PC'), oneTrip: oneTrip));
          expect(box.read(cartProvider).activeLines, isEmpty);
          expect(find.textContaining('is sold in whole Piece'), findsOneWidget);
          await t.pump(const Duration(seconds: 4));
        });

        testWidgets('a label with no price is refused', (t) async {
          await scan(t, _Catalog(product: _product('KG'), oneTrip: oneTrip, amount: null));
          expect(box.read(cartProvider).activeLines, isEmpty);
          expect(find.textContaining('has no price on it'), findsOneWidget);
          await t.pump(const Duration(seconds: 4));
        });
      });
    }
  }

  group('offline', () {
    late OfflineCatalog cache;
    late OfflineAwareCatalogService svc;

    setUp(() async {
      final store = MemoryBlobStore();
      final first = OfflineCatalog(store);
      await first.save(CatalogSnapshot(
        companyId: '1', branchUid: 'B-1',
        products: {'P1': _product('KG')},
        barcodes: const {'00001': CachedBarcode('P1', null)},
        labelRules: [_rule('21', 'WEIGHT', 3), _rule('22', 'PRICE', 0)],
      ));
      cache = OfflineCatalog(store); // as after a restart
      await cache.load();
      svc = OfflineAwareCatalogService(
          ApiClient(apiBase: 'http://erp.test/api/v1',
              tokens: TokenManager(apiBase: 'http://erp.test/api/v1', store: SecureStore())),
          cache: cache, isOffline: () => true, activeBranchUid: () => 'B-1');
    });

    test('a price label and a weight label read as the server reads them', () async {
      final price = await svc.lookupBarcode('1', _priceLabel);
      expect((price.productUid, price.labelAmount, price.derivedQuantity), ('P1', 7450.0, null));
      final weight = await svc.lookupBarcode('1', _weightLabel);
      expect((weight.productUid, weight.derivedQuantity, weight.labelAmount), ('P1', 1.5, null));
    });

    test('an unknown item, another prefix and a short code are not found', () {
      for (final code in ['2299999074503', '2300001074503', '220000107']) {
        expect(svc.lookupBarcode('1', code), throwsA(isA<ApiException>()), reason: code);
      }
    });

    test('a real barcode wins over a label rule', () async {
      cache.learnBarcode(_priceLabel, 'P1', null);
      expect((await svc.lookupBarcode('1', _priceLabel)).labelAmount, isNull);
    });
  });

  test('the rules come with the refresh, survive a refusal, and never cross companies', () async {
    final server = _RuleServer([_rule('22', 'PRICE', 0)]);
    Future<CatalogSnapshot> refresh(CatalogSnapshot previous, String company) =>
        OfflineCatalogRefresher(server).build(previous: previous, companyId: company,
            branchUid: 'B-1', currency: 'TZS', walkIn: null, unitsByUid: {'KG': _kg}, vatRates: const {});
    final a = await refresh(const CatalogSnapshot(), '1');
    expect(a.labelRules.single.prefix, '22');
    server.rules = null;
    expect((await refresh(a, '1')).labelRules.single.prefix, '22');
    expect((await refresh(a, '2')).labelRules, isEmpty);
  });
}
