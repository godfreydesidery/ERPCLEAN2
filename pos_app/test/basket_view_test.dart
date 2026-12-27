import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/money.dart';
import 'package:pos_app/features/register/pharmacy_register.dart';
import 'package:pos_app/features/register/supermarket_register.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/context.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/services/catalog_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/providers.dart';

/// What the cashier can see of the basket: the line just rung, its unit, its
/// whole name and the column headings (issue #563).
void main() {
  final pcs = Unit(
      id: '1', uid: 'U-PCS', code: 'PCS', name: 'Pieces', symbol: 'pc',
      decimalPlaces: 0, fractional: false);
  final ctn = Unit(
      id: '2', uid: 'U-CTN', code: 'CTN', name: 'Carton', symbol: null,
      decimalPlaces: 0, fractional: false);
  Product item(int n, {String? name}) => Product(
      id: '$n', uid: 'P-$n', code: 'CODE-$n', name: name ?? 'Item no $n', sellable: true,
      baseUnitUid: pcs.uid, baseUnitCode: pcs.code, baseUnitName: pcs.name,
      cost: const Money(0, 'TZS'), vatStatus: 'STANDARD',
      restrictedKind: RestrictedKind.none, status: 'ACTIVE');

  Future<ProviderContainer> show(WidgetTester t, Size size,
      {Widget child = const SupermarketRegister(), String locale = 'en'}) async {
    t.view.physicalSize = size;
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    await t.pumpWidget(ProviderScope(
      overrides: [
        catalogServiceProvider.overrideWithValue(_NoCatalog()),
        appControllerProvider.overrideWith(() => _TestApp([pcs, ctn])),
      ],
      child: MaterialApp(
          locale: Locale(locale),
          supportedLocales: AppLocalizations.supportedLocales,
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          home: Scaffold(body: child)),
    ));
    await t.pump();
    return ProviderScope.containerOf(t.element(find.byWidget(child)));
  }

  /// Whether the row of [text] is wholly inside the list.
  void expectInView(WidgetTester t, String text) {
    final f = find.text(text);
    expect(f, findsOneWidget, reason: '$text is not on screen');
    final list = t.getRect(find.ancestor(of: f, matching: find.byType(Scrollable)).first);
    final r = t.getRect(f);
    expect(r.top >= list.top && r.bottom <= list.bottom, isTrue, reason: '$text $r in $list');
  }

  group('the line just rung is in view', () {
    for (final (name, size, child) in [
      ('till', const Size(1366, 637), const SupermarketRegister() as Widget),
      ('small till', const Size(1024, 469), const SupermarketRegister()),
      ('phone', const Size(360, 640), const SupermarketRegister()),
      ('pharmacy', const Size(1024, 700), const PharmacyRegister()),
    ]) {
      testWidgets('$name: added at the end, or scanned again at the top', (t) async {
        final c = await show(t, size, child: child);
        final cart = c.read(cartProvider.notifier);
        for (var i = 1; i <= 60; i++) {
          cart.addProduct(item(i), pcs);
        }
        await t.pump();
        cart.addProduct(item(61), pcs);
        await t.pumpAndSettle();
        expectInView(t, 'Item no 61');
        cart.addProduct(item(2), pcs);
        await t.pumpAndSettle();
        expectInView(t, 'Item no 2');
        expect(find.text('Item no 61'), findsNothing);
        cart.addProduct(item(33), pcs);
        await t.pumpAndSettle();
        expectInView(t, 'Item no 33');
        // Looking around the basket is left alone.
        await t.drag(find.text('Item no 33'), const Offset(0, -900));
        await t.pumpAndSettle();
        cart.select(c.read(cartProvider).lines.first.localId);
        await t.pumpAndSettle();
        expect(find.text('Item no 1'), findsNothing);
        expect(t.takeException(), isNull);
      });
    }
  });

  bool cut(WidgetTester t, Finder f) {
    final p = t.renderObject<RenderParagraph>(
        find.descendant(of: f, matching: find.byType(RichText)).first);
    return p.didExceedMaxLines;
  }

  for (final width in [1024.0, 1093.0, 1366.0]) {
    testWidgets('unit and long name are read in full at ${width.round()}', (t) async {
      final c = await show(t, Size(width, 700));
      final cart = c.read(cartProvider.notifier);
      cart.addProduct(item(1, name: 'Cooking oil 5 l'), pcs);
      cart.addProduct(item(2, name: 'Cooking oil 1 l'), ctn, unitFactor: 12);
      await t.pumpAndSettle();
      expect(t.takeException(), isNull);
      for (final text in ['PCS', 'CTN', 'Cooking oil 5 l', 'Cooking oil 1 l']) {
        expect(cut(t, find.text(text)), isFalse, reason: text);
      }
    });
  }

  testWidgets('Swahili headings are not cut on a small till', (t) async {
    final c = await show(t, const Size(1024, 700), locale: 'sw');
    c.read(cartProvider.notifier).addProduct(item(1), pcs);
    await t.pumpAndSettle();
    for (final h in ['BIDHAA', 'KIPIMO', 'IDADI', 'BEI', 'PUNGUZO', 'JUMLA']) {
      expect(cut(t, find.text(h)), isFalse, reason: h);
    }
    expect(t.takeException(), isNull);
  });
}

class _NoCatalog implements CatalogService {
  @override
  Future<List<String>> listCategories(String companyId) async => const [];
  @override
  Future<Map<String, StockLevel>> stockByProduct({String? q, int page = 0, int size = 200}) async =>
      const {};
  @override
  dynamic noSuchMethod(Invocation i) => throw UnimplementedError(i.memberName.toString());
}

class _TestApp extends AppController {
  _TestApp(this._units);
  final List<Unit> _units;
  @override
  AppData build() => AppData(
        context: PosContext(
          organisationUid: 'ORG',
          company: Company(id: '1', uid: 'C-1', name: 'Test Co'),
          branch: Branch(
              id: '1', uid: 'B-1', companyId: '1', companyUid: 'C-1',
              code: 'HQ', name: 'HQ', isDefault: true, status: 'ACTIVE'),
        ),
        unitsByUid: {for (final u in _units) u.uid: u},
      );
}
