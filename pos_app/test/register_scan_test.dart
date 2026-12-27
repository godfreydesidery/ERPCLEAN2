import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/core/money.dart';
import 'package:pos_app/features/register/supermarket_register.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/context.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/services/catalog_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/providers.dart';

/// A barcode scanner is a keyboard that types the whole symbol and presses
/// Enter within a few milliseconds. The register runs TWO searches off that:
/// the Enter-driven barcode lookup, and a 250 ms debounced search-as-you-type.
/// Nothing cancelled the debounced one, so its reply landed after the item was
/// added and re-opened the dropdown (the client's report) — and the next scan's
/// Enter then added the stale highlighted row, i.e. the PREVIOUS item.
void main() {
  final pcs = Unit(
      id: '1', uid: 'U-PCS', code: 'PCS', name: 'Pieces', symbol: 'pc',
      decimalPlaces: 0, fractional: false);
  final ctn = Unit(
      id: '2', uid: 'U-CTN', code: 'CTN', name: 'Carton', symbol: null,
      decimalPlaces: 0, fractional: false);

  Product product(String n) => Product(
      id: n, uid: 'P-$n', code: 'CODE-$n', name: 'Product $n', sellable: true,
      baseUnitUid: pcs.uid, baseUnitCode: pcs.code, baseUnitName: pcs.name,
      cost: const Money(0, 'TZS'), vatStatus: 'STANDARD',
      restrictedKind: RestrictedKind.none, status: 'ACTIVE');

  final a = product('A');
  final b = product('B');
  final c = product('1'); // code CODE-1: has a digit, so it may be a barcode
  final byBarcode = {'1111111111111': a, '2222222222222': b, '5555555555555': c};

  late _FakeCatalog catalog;

  Future<void> pumpRegister(WidgetTester tester) async {
    tester.view.physicalSize = const Size(1600, 1000);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    catalog = _FakeCatalog(byBarcode);
    await tester.pumpWidget(ProviderScope(
      overrides: [
        catalogServiceProvider.overrideWithValue(catalog),
        appControllerProvider.overrideWith(() => _TestApp(pcs, ctn)),
      ],
      child: const MaterialApp(home: Scaffold(body: SupermarketRegister())),
    ));
    await tester.pump();
  }

  /// Scanner-speed input: the whole symbol in one edit, then Enter at once.
  Future<void> scan(WidgetTester tester, String code) async {
    await tester.enterText(find.byType(TextField).first, code);
    await tester.testTextInput.receiveAction(TextInputAction.go);
    await tester.pump();
  }

  /// Let every timer and slow reply finish.
  Future<void> settle(WidgetTester tester) async {
    for (var i = 0; i < 10; i++) {
      await tester.pump(const Duration(milliseconds: 100));
    }
  }

  Finder dropdownRow(Product p) =>
      find.descendant(of: find.byType(Scrollbar), matching: find.text(p.name));

  List<String> cartNames(WidgetTester tester) {
    final container = ProviderScope.containerOf(
        tester.element(find.byType(SupermarketRegister)));
    return container
        .read(cartProvider)
        .activeLines
        .expand((l) => List.filled(l.quantity.round(), l.product.name))
        .toList();
  }

  testWidgets('a scan adds the item and the dropdown stays closed',
      (tester) async {
    await pumpRegister(tester);

    await scan(tester, '1111111111111');
    await settle(tester);

    expect(cartNames(tester), ['Product A']);
    expect(dropdownRow(a), findsNothing,
        reason: 'the debounced search must not re-open the dropdown');
    expect(tester.widget<TextField>(find.byType(TextField).first).controller!.text,
        isEmpty);
  });

  testWidgets('a scanner wedge does not read stock per keystroke (POS-G08)',
      (tester) async {
    await pumpRegister(tester);

    // A wedge types the symbol a character at a time, then presses Enter.
    const code = '1111111111111';
    for (var i = 1; i <= code.length; i++) {
      await tester.enterText(find.byType(TextField).first, code.substring(0, i));
      await tester.pump(const Duration(milliseconds: 5));
    }
    await tester.testTextInput.receiveAction(TextInputAction.go);
    await settle(tester);

    expect(cartNames(tester), ['Product A']);
    expect(catalog.stockQueries, [a.code],
        reason: 'one stock read, for the item added — none while typing');
  });

  testWidgets('an alphanumeric carton label rings the carton (POS-G27)',
      (tester) async {
    await pumpRegister(tester);
    catalog.cartonLabels['CTN-A24'] = (a, ctn.id);
    catalog.packs[a.uid] = [
      ProductPack(uid: 'PK-1', unitUid: ctn.uid, unitCode: 'CTN', unitName: 'Carton',
          factorToBase: 24, barcode: 'CTN-A24', saleDefault: false),
    ];

    await scan(tester, 'CTN-A24');
    await settle(tester);

    final container = ProviderScope.containerOf(
        tester.element(find.byType(SupermarketRegister)));
    final lines = container.read(cartProvider).activeLines;
    expect(lines, hasLength(1));
    expect(lines.single.product.uid, a.uid);
    expect(lines.single.unit.code, 'CTN', reason: 'the label names a carton');
    expect(lines.single.unitFactor, 24);
  });

  testWidgets('a product code typed by hand still adds that product',
      (tester) async {
    await pumpRegister(tester);

    await scan(tester, 'CODE-1');
    await settle(tester);

    expect(cartNames(tester), ['Product 1']);
    expect(catalog.lookups, isEmpty,
        reason: 'an exact product code wins without a barcode lookup');
  });

  testWidgets('F-keys: F4 keys the quantity, F8 voids the line, F2 back to search (POS-G21)',
      (tester) async {
    await pumpRegister(tester);
    await scan(tester, '1111111111111');
    await settle(tester);
    final container = ProviderScope.containerOf(
        tester.element(find.byType(SupermarketRegister)));
    TextField field(int i) => tester.widget<TextField>(find.byType(TextField).at(i));

    await tester.sendKeyEvent(LogicalKeyboardKey.f4);
    await tester.pump();
    expect(field(1).focusNode!.hasFocus, isTrue, reason: 'F4 focuses the quantity box');
    await tester.enterText(find.byType(TextField).at(1), '3');
    await tester.testTextInput.receiveAction(TextInputAction.done);
    await tester.pump();
    expect(container.read(cartProvider).activeLines.single.quantity, 3);
    expect(field(0).focusNode!.hasFocus, isTrue, reason: 'back to the scanner');

    await tester.sendKeyEvent(LogicalKeyboardKey.f8);
    await tester.pump();
    expect(container.read(cartProvider).lines.single.voided, isTrue);

    await tester.sendKeyEvent(LogicalKeyboardKey.f4);
    await tester.pump();
    await tester.sendKeyEvent(LogicalKeyboardKey.f2);
    await tester.pump();
    expect(field(0).focusNode!.hasFocus, isTrue, reason: 'F2 focuses the search box');
    await tester.pump(const Duration(seconds: 4)); // let any toast expire
  });

  testWidgets('a fraction of a piece, or a barcode in Qty, is refused (POS-G23)',
      (tester) async {
    await pumpRegister(tester);
    await scan(tester, '1111111111111');
    await settle(tester);
    final container = ProviderScope.containerOf(
        tester.element(find.byType(SupermarketRegister)));

    for (final keyed in ['1.5', '6001234567']) {
      await tester.sendKeyEvent(LogicalKeyboardKey.f4);
      await tester.pump();
      await tester.enterText(find.byType(TextField).at(1), keyed);
      await tester.testTextInput.receiveAction(TextInputAction.done);
      await tester.pump();
      expect(container.read(cartProvider).activeLines.single.quantity, 1,
          reason: '$keyed must not be rung');
      await tester.pump(const Duration(seconds: 4)); // let the toast expire
    }
  });

  testWidgets('back-to-back scans each add the item that was scanned',
      (tester) async {
    await pumpRegister(tester);

    await scan(tester, '1111111111111');
    await settle(tester);
    await scan(tester, '2222222222222');
    await settle(tester);

    expect(cartNames(tester), ['Product A', 'Product B'],
        reason: 'the second scan must not add the stale highlighted row');
    expect(dropdownRow(b), findsNothing);
  });

  testWidgets('typed search still opens the dropdown and Enter adds the row',
      (tester) async {
    await pumpRegister(tester);

    await tester.enterText(find.byType(TextField).first, 'Product');
    await settle(tester);
    expect(dropdownRow(a), findsOneWidget);
    expect(dropdownRow(b), findsOneWidget);

    await tester.sendKeyEvent(LogicalKeyboardKey.arrowDown);
    await tester.testTextInput.receiveAction(TextInputAction.go);
    await settle(tester);

    expect(cartNames(tester), ['Product B']);
    expect(dropdownRow(a), findsNothing);
  });

  testWidgets('typing something unknown says so at once, before Enter', (tester) async {
    await pumpRegister(tester);
    final row = find.byKey(const Key('no-item-found'));

    await tester.enterText(find.byType(TextField).first, 'zzz');
    await settle(tester);
    expect(row, findsOneWidget);
    expect(find.text('No item found for "zzz".'), findsOneWidget);

    // Digits may be a barcode, which only Enter looks up: not called unknown.
    await tester.enterText(find.byType(TextField).first, '999999');
    await settle(tester);
    expect(find.textContaining('Press Enter to look it up as a barcode'), findsOneWidget);

    await tester.enterText(find.byType(TextField).first, 'Product');
    await settle(tester);
    expect(row, findsNothing);
    await tester.enterText(find.byType(TextField).first, '');
    await settle(tester);
    expect(row, findsNothing);

    // No answer is not "nothing found".
    catalog.offline = true;
    await tester.enterText(find.byType(TextField).first, 'zzz');
    await settle(tester);
    expect(row, findsNothing);
    await tester.pump(const Duration(seconds: 4));
  });

  testWidgets('a dropped connection says so instead of "No match" (POS-17)',
      (tester) async {
    await pumpRegister(tester);
    catalog.offline = true;

    await tester.enterText(find.byType(TextField).first, 'sugar');
    await tester.testTextInput.receiveAction(TextInputAction.go);
    await settle(tester);

    expect(find.text(ApiException.unreachableMessage), findsOneWidget);
    expect(find.textContaining('No match'), findsNothing);
    await tester.pump(const Duration(seconds: 4)); // let the toast expire
  });

  testWidgets("a scan refused as not sold here shows the server's words (ADR-0073)",
      (tester) async {
    await pumpRegister(tester);
    catalog.refusals['3333333333333'] = 'This item is not sold at this branch.';

    await scan(tester, '3333333333333');
    await settle(tester);

    expect(cartNames(tester), isEmpty);
    expect(find.text('This item is not sold at this branch.'), findsOneWidget);
    expect(find.textContaining('No match'), findsNothing);
    await tester.pump(const Duration(seconds: 4)); // let the toast expire
  });

  testWidgets('an unknown barcode with no server words still reads "No match"',
      (tester) async {
    await pumpRegister(tester);

    await scan(tester, '4444444444444');
    await settle(tester);

    expect(cartNames(tester), isEmpty);
    expect(find.text('No match for "4444444444444".'), findsOneWidget);
    await tester.pump(const Duration(seconds: 4)); // let the toast expire
  });
}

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

/// A catalogue server that answers slowly, the way a real one over a network
/// does — slow enough that the debounced search replies after the scan's own
/// lookup has already added the item.
class _FakeCatalog implements CatalogService {
  _FakeCatalog(this.byBarcode);
  final Map<String, Product> byBarcode;

  List<Product> get all => byBarcode.values.toList();

  /// When true every call fails the way a dropped link does (no HTTP answer).
  bool offline = false;

  ApiException get _down => ApiException(
      statusCode: null, isNetwork: true, message: 'Cannot reach the ERP.');

  /// Barcodes the server refuses with its own words (a 404 with `errors`), e.g.
  /// "This item is not sold at this branch." (ERP ADR-0073).
  final refusals = <String, String>{};

  /// Alphanumeric carton labels: barcode → (product, pack unit id).
  final cartonLabels = <String, (Product, String)>{};

  /// Packs per product uid.
  final packs = <String, List<ProductPack>>{};

  /// Every barcode the register looked up.
  final lookups = <String>[];

  @override
  Future<ProductBarcode> lookupBarcode(String companyId, String barcode) async {
    lookups.add(barcode);
    await Future<void>.delayed(const Duration(milliseconds: 40));
    final carton = cartonLabels[barcode];
    if (carton != null) {
      return ProductBarcode(
          uid: 'BC-$barcode', productId: carton.$1.id, productUid: carton.$1.uid,
          barcode: barcode, barcodeType: 'CODE128', uomId: carton.$2, primary: false,
          derivedQuantity: null, derivedAmount: null, valueKind: null);
    }
    final refusal = refusals[barcode];
    if (refusal != null) {
      throw ApiException(statusCode: 404, message: refusal, errors: [ApiError('', refusal)]);
    }
    final p = byBarcode[barcode];
    if (p == null) throw ApiException(statusCode: 404, message: 'Not found.');
    return ProductBarcode(
        uid: 'BC-$barcode', productId: p.id, productUid: p.uid,
        barcode: barcode, barcodeType: 'EAN13', uomId: null, primary: true,
        derivedQuantity: null, derivedAmount: null, valueKind: null);
  }

  @override
  Future<Product> getProduct(String uid) async =>
      all.firstWhere((p) => p.uid == uid);

  @override
  Future<List<String>> listCategories(String companyId) async => const [];

  /// Mirrors the backend: name/code contains, or an exact barcode match.
  @override
  Future<List<Product>> searchProducts(String companyId,
      {String? q, String? category, int page = 0, int size = 50}) async {
    await Future<void>.delayed(const Duration(milliseconds: 150));
    if (offline) throw _down;
    final s = (q ?? '').toLowerCase();
    return [
      for (final e in byBarcode.entries)
        if (e.key == q ||
            e.value.name.toLowerCase().contains(s) ||
            e.value.code.toLowerCase().contains(s))
          e.value
    ];
  }

  /// Every stock query the register made, by its `q`.
  final stockQueries = <String?>[];

  @override
  Future<Map<String, StockLevel>> stockByProduct(
      {String? q, int page = 0, int size = 200}) async {
    stockQueries.add(q);
    return const {};
  }

  @override
  Future<List<ResolvedUnitPrice>> resolvePrices(List<String> productUids,
          {String? unitUid, String? customerUid, String? currency}) async =>
      const [];

  @override
  Future<List<ProductPrice>> listPrices(String productUid) async => const [];

  @override
  Future<List<ProductPack>> listPacks(String productUid) async =>
      packs[productUid] ?? const [];

  @override
  dynamic noSuchMethod(Invocation invocation) =>
      throw UnimplementedError(invocation.memberName.toString());
}
