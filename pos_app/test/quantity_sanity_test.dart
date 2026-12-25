import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/state/cart_controller.dart';

/// POS-G23: 1.5 bottles could be sold (stock went fractional), and a barcode
/// keyed into the Qty box (6001234567) could post as a quantity.
void main() {
  Unit unit(String code, {required bool fractional}) => Unit.fromJson({
        'id': code,
        'uid': 'u-$code',
        'code': code,
        'name': code == 'PCS' ? 'Pieces' : 'Kilogram',
        'decimalPlaces': fractional ? 3 : 0,
        'fractional': fractional,
      });

  final pcs = unit('PCS', fractional: false);
  final kg = unit('KG', fractional: true);

  Product product(String id, Unit base) => Product.fromJson({
        'id': id,
        'uid': 'p-$id',
        'code': 'P$id',
        'name': 'Product $id',
        'sellable': true,
        'baseUnitUid': base.uid,
        'baseUnitCode': base.code,
        'baseUnitName': base.name,
        'vatStatus': 'STANDARD',
        'status': 'ACTIVE',
      });

  group('quantityProblem', () {
    test('a piece unit takes whole numbers only', () {
      expect(quantityProblem(pcs, 2), isNull);
      expect(quantityProblem(pcs, 1.5), 'Pieces is sold in whole numbers only.');
    });

    test('a fractional unit takes a fraction', () {
      expect(quantityProblem(kg, 1.25), isNull);
    });

    test('nothing above the line cap', () {
      expect(quantityProblem(pcs, kMaxLineQuantity), isNull);
      expect(quantityProblem(pcs, 6001234567), contains('too large'));
      expect(quantityProblem(kg, kMaxLineQuantity + 0.5), contains('too large'));
    });
  });

  group('CartController.setQuantity', () {
    late ProviderContainer container;
    late CartController cart;

    setUp(() {
      container = ProviderContainer();
      cart = container.read(cartProvider.notifier);
    });
    tearDown(() => container.dispose());

    String addLine(Unit u) {
      cart.addProduct(product(u.code, u), u);
      return container.read(cartProvider).selectedId!;
    }

    test('refuses a refused quantity and leaves the line as it was', () {
      final id = addLine(pcs);
      expect(cart.setQuantity(id, 1.5), isNotNull);
      expect(cart.setQuantity(id, 6001234567), isNotNull);
      expect(container.read(cartProvider).lines.single.quantity, 1);
    });

    test('sets a sane one', () {
      final id = addLine(kg);
      expect(cart.setQuantity(id, 2.5), isNull);
      expect(container.read(cartProvider).lines.single.quantity, 2.5);
    });

    test('zero still means one', () {
      final id = addLine(pcs);
      expect(cart.setQuantity(id, 0), isNull);
      expect(container.read(cartProvider).lines.single.quantity, 1);
    });

    test('the + button stops at the cap', () {
      final id = addLine(pcs);
      cart.setQuantity(id, kMaxLineQuantity);
      cart.addQuantity(id, 1);
      expect(container.read(cartProvider).lines.single.quantity, kMaxLineQuantity);
    });
  });
}
