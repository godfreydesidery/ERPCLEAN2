import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/offline/offline_models.dart';
import 'package:pos_app/offline/offline_sale.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/parked_sale_store.dart';

/// #487 — "sugar for 500 shillings".
void main() {
  final sugar = Product.fromJson({'id': '1', 'uid': 'P1', 'code': 'SUG', 'name': 'Sugar', 'vatStatus': 'STANDARD'});
  final kg = Unit.fromJson({'id': '1', 'uid': 'KG', 'code': 'KG', 'name': 'Kilogram', 'fractional': true, 'dimensionType': 'WEIGHT'});
  final pcs = Unit.fromJson({'id': '2', 'uid': 'PC', 'code': 'PCS', 'name': 'Piece', 'fractional': true, 'dimensionType': 'COUNT'});

  late ProviderContainer box;
  CartController ctrl() => box.read(cartProvider.notifier);
  CartLine line() => box.read(cartProvider).lines.first;
  String add({Unit? unit, double? price = 3000, bool inclusive = true}) {
    ctrl().addProduct(sugar, unit ?? kg);
    final id = line().localId;
    ctrl().setLinePricing(id, amount: price, vatInclusive: inclusive, vatFraction: .18, minorUnits: 0);
    return id;
  }

  setUp(() => box = ProviderContainer());
  tearDown(() => box.dispose());

  test('500 of sugar at 3,000 a kilo is 0.166667 kg and totals 500', () {
    final id = add();
    expect(ctrl().setSaleAmount(id, 500), isNull);
    expect(line().quantity, 0.166667);
    expect(line().previewGross, 500);
    final sent = (box.read(cartProvider).buildRequest('S')['lines'] as List).first as Map;
    expect(sent['saleAmount'], 500);
    expect(sent['quantity'], 0.166667);
  });

  test('every amount totals exactly on a VAT-inclusive price', () {
    final id = add(price: 2999);
    for (var a = 50.0; a <= 20000; a += 50) {
      expect(ctrl().setSaleAmount(id, a), isNull);
      expect(line().previewGross, a);
    }
  });

  test('a VAT-exclusive price shows the total the server will charge', () {
    final id = add(price: 1000, inclusive: false);
    ctrl().setSaleAmount(id, 1000);
    // 847 + 152 or 848 + 153: exactly 1,000 cannot be reached.
    expect((line().previewGross - 1000).abs(), 1);
  });

  test('a new price keeps the amount and changes the quantity', () {
    final id = add();
    ctrl().setSaleAmount(id, 500);
    ctrl().setLinePricing(id, amount: 2500, vatInclusive: true, vatFraction: .18, minorUnits: 0);
    expect(line().quantity, 0.2);
    expect(line().previewGross, 500);
  });

  test('keying a quantity or a discount goes back to selling by quantity', () {
    final id = add();
    ctrl().setSaleAmount(id, 500);
    ctrl().setQuantity(id, 2);
    expect(line().saleAmount, isNull);
    ctrl().setSaleAmount(id, 500);
    ctrl().setDiscount(id, 50);
    expect(line().saleAmount, isNull);
    ctrl().setSaleAmount(id, 500);
    expect(line().lineDiscountAmount, 0);
  });

  test('scanning the item again starts a new line', () {
    ctrl().setSaleAmount(add(), 500);
    ctrl().addProduct(sugar, kg);
    expect(box.read(cartProvider).lines.map((l) => l.quantity), [0.166667, 1]);
  });

  test('refuses zero, a missing price and whole-number units', () {
    final id = add();
    expect(ctrl().setSaleAmount(id, 0), isNotNull);
    ctrl().setLinePricing(id, amount: null, vatInclusive: true, vatFraction: .18, minorUnits: 0);
    expect(ctrl().setSaleAmount(id, 500), isNotNull);
    ctrl().clearLines();
    expect(ctrl().setSaleAmount(add(unit: pcs), 500), isNotNull);
    expect(line().quantity, 1);
    expect(line().saleAmount, isNull);
  });

  test('hold and the offline queue both keep the amount', () {
    ctrl().setSaleAmount(add(), 500);
    final cart = box.read(cartProvider);
    final held = ParkedSale.fromCart(cart, id: 'a', sessionUid: 's', now: DateTime(2026));
    expect(ParkedLine.fromJson(held.lines.first.toJson()).saleAmount, 500);
    final off = OfflineLine.fromJson(offlineLinesFrom(cart).first.toJson());
    expect(off.toWire()['saleAmount'], 500);
    expect(off.amounts(0).gross, 500);
  });
}
