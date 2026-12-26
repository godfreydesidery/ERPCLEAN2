import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/money.dart';
import 'package:pos_app/features/register/supermarket_register.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/context.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/services/catalog_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/providers.dart';

/// The number keys of the till on small screens: a client's 1366x768 screen at
/// 125% Windows scaling cut every digit in half.
void main() {
  final pcs = Unit(
      id: '1', uid: 'U-PCS', code: 'PCS', name: 'Pieces', symbol: 'pc',
      decimalPlaces: 0, fractional: false);
  final item = Product(
      id: 'A', uid: 'P-A', code: 'CODE-A', name: 'Product A', sellable: true,
      baseUnitUid: pcs.uid, baseUnitCode: pcs.code, baseUnitName: pcs.name,
      cost: const Money(0, 'TZS'), vatStatus: 'STANDARD',
      restrictedKind: RestrictedKind.none, status: 'ACTIVE');

  // What the register gets once the till's top bar has taken its part.
  for (final (size, minKey) in [
    (const Size(1093, 558), 32.0),
    (const Size(1024, 544), 32.0),
    (const Size(1280, 664), 32.0),
    (const Size(1366, 712), 32.0),
    (const Size(1920, 1024), 60.0),
  ]) {
    for (final discount in [false, true]) {
      testWidgets(
          'every digit fits inside its key at ${size.width.round()}x${size.height.round()}'
          '${discount ? ', with a discount to approve' : ''}', (t) async {
        t.view.physicalSize = size;
        t.view.devicePixelRatio = 1;
        addTearDown(t.view.reset);
        await t.pumpWidget(ProviderScope(
          overrides: [
            catalogServiceProvider.overrideWithValue(_NoCatalog()),
            appControllerProvider.overrideWith(() => _TestApp(pcs)),
          ],
          child: const MaterialApp(home: Scaffold(body: SupermarketRegister())),
        ));
        await t.pump();
        if (discount) {
          final c = ProviderScope.containerOf(t.element(find.byType(SupermarketRegister)));
          final cart = c.read(cartProvider.notifier);
          cart.addProduct(item, pcs);
          final id = c.read(cartProvider).lines.single.localId;
          cart.setLinePrice(id, 1000);
          cart.setDiscount(id, 100);
          await t.pump();
          expect(find.textContaining('pprove'), findsOneWidget);
        }
        expect(t.takeException(), isNull);
        for (final d in ['7', '8', '9', '4', '5', '6', '1', '2', '3', '0']) {
          final text = find.descendant(
              of: find.byType(InkWell), matching: find.text(d, findRichText: false));
          final key = find.ancestor(of: text.last, matching: find.byType(InkWell)).first;
          final k = t.getRect(key), r = t.getRect(text.last);
          expect(k.top <= r.top + .01 && r.bottom <= k.bottom + .01, isTrue,
              reason: '$d is cut: key $k, digit $r');
          expect(k.height, greaterThanOrEqualTo(discount ? 22 : minKey), reason: 'key $d');
        }
        await t.pump(const Duration(seconds: 1));
      });
    }
  }
}

class _NoCatalog implements CatalogService {
  @override
  Future<List<String>> listCategories(String companyId) async => const ['Drinks', 'Soap'];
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

class _TestApp extends AppController {
  _TestApp(this._pcs);
  final Unit _pcs;
  @override
  AppData build() => AppData(
        context: PosContext(
          organisationUid: 'ORG',
          company: Company(id: '1', uid: 'C-1', name: 'Test Co'),
          branch: Branch(
              id: '1', uid: 'B-1', companyId: '1', companyUid: 'C-1',
              code: 'HQ', name: 'HQ', isDefault: true, status: 'ACTIVE'),
        ),
        unitsByUid: {_pcs.uid: _pcs},
      );
}
