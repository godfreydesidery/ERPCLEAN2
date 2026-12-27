// Quick sale (ERP ADR-0074): the phone's side of a till sale.
//
// The server prices and totals every sale; the phone previews the total so the
// attendant can say "that is 12,400" before charging. These tests pin the
// preview to the server's own maths (discount off the NET, VAT after, each line
// rounded), the request the phone sends, the receipt it prints, and who the app
// opens on Quick sale for.
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:orbix_hq/app/theme.dart';
import 'package:orbix_hq/features/quick_sale_screen.dart';
import 'package:orbix_hq/main.dart';
import 'package:orbix_hq/services/quick_sale_service.dart';
import 'package:orbix_hq/services/receipt_printer.dart';

QsLine line({
  double price = 1000,
  bool inclusive = true,
  double vat = 0.18,
  double qty = 1,
  double discount = 0,
  int minor = 0,
  bool restricted = false,
}) => QsLine(
  product: QsProduct(
    id: '7',
    uid: 'P7',
    code: 'MLK',
    name: 'Milk',
    baseUnitUid: 'U1',
    baseUnitCode: 'PCS',
    restricted: restricted,
  ),
  unitId: '3',
  unitUid: 'U1',
  unitCode: 'PCS',
  price: QsPrice(amount: price, vatInclusive: inclusive),
  vatFraction: vat,
  minorUnits: minor,
  quantity: qty,
)..discount = discount;

void main() {
  group('line total matches the server', () {
    test('VAT-inclusive price: quantity × price − discount', () {
      expect(line(price: 1000, qty: 3, discount: 500).gross, 2500);
    });

    test('VAT-exclusive price: discount off the net, VAT added after', () {
      // net = 3 × 1000 − 500 = 2500; VAT = 450; gross = 2950.
      expect(
        line(price: 1000, inclusive: false, qty: 3, discount: 500).gross,
        2950,
      );
    });

    test('rounds each line to the currency (TZS has no cents)', () {
      // 0.333 × 1000 = 333 net, VAT 59.94 → 60 → 393.
      expect(line(price: 1000, inclusive: false, qty: 0.333).gross, 393);
    });

    test('two decimals for USD', () {
      expect(line(price: 1.5, inclusive: false, qty: 3, minor: 2).gross, 5.31);
    });

    test('a discount larger than the line never goes negative', () {
      expect(line(price: 100, discount: 500).gross, 0);
    });

    test('basket total is the sum of the lines', () {
      expect(basketTotal([line(qty: 2), line(price: 500)]), 2500);
    });
  });

  group('cash', () {
    test('change only when more was handed over', () {
      expect(changeFor(total: 2500, tendered: 3000), 500);
      expect(changeFor(total: 2500, tendered: 2500), 0);
      expect(changeFor(total: 2500, tendered: 2000), 0);
    });

    test('a price label rings exactly its price, and the server is told it', () {
      final l = line(price: 12000)..saleAmount = 7450;
      l.applySaleAmount();
      expect(l.quantity, 0.620833);
      expect(l.gross, 7450);
      expect(l.toJson()['saleAmount'], 7450);
      // Another customer pays another price: the label still rules.
      l.price = const QsPrice(amount: 14900, vatInclusive: true);
      l.applySaleAmount();
      expect(l.quantity, 0.5);
      expect(l.gross, 7450);
      expect(line().toJson().containsKey('saleAmount'), isFalse);
    });

    test('a price without VAT is grossed up before the label is divided', () {
      final l = line(price: 10000, inclusive: false)..saleAmount = 11800;
      l.applySaleAmount();
      expect(l.quantity, 1);
      expect(l.gross, 11800);
      const free = QsPrice(amount: 0, vatInclusive: true);
      expect(quantityForAmount(2500, free, 0), isNull);
    });

    test('only weight, volume and length sell by amount', () {
      QsUnit unit(String? dimension, bool fractional) => QsUnit.fromJson(
          {'id': '1', 'uid': 'U', 'code': 'X', 'fractional': fractional, 'dimensionType': dimension});
      expect(unit('WEIGHT', true).sellsByAmount, isTrue);
      expect(unit('COUNT', true).sellsByAmount, isFalse);
      expect(unit('WEIGHT', false).sellsByAmount, isFalse);
      expect(unit(null, true).sellsByAmount, isFalse);
    });

    test('currency minor units', () {
      expect(minorUnitsFor('TZS'), 0);
      expect(minorUnitsFor('usd'), 2);
      expect(minorUnitsFor(null), 0);
    });
  });

  group('the sale request', () {
    test(
      'exact cash sends no tendered amount: the server takes its own total',
      () {
        final body = saleBody(
          sessionUid: 'S1',
          customerId: '9',
          currency: 'TZS',
          lines: [line(qty: 2)],
          tender: QsTender.cash,
          total: 2000,
          ageVerified: false,
        );
        expect(body.containsKey('tenderedAmount'), isFalse);
        expect(body.containsKey('tenders'), isFalse);
        expect(body.containsKey('ageVerified'), isFalse);
        expect(body['customerId'], '9');
        expect(body['lines'], [
          {'productId': '7', 'unitId': '3', 'quantity': 2.0},
        ]);
      },
    );

    test('cash with an amount handed over sends it for the change', () {
      final body = saleBody(
        sessionUid: 'S1',
        customerId: '9',
        currency: 'TZS',
        lines: [line()],
        tender: QsTender.cash,
        total: 1000,
        tendered: 5000,
        ageVerified: false,
      );
      expect(body['tenderedAmount'], 5000);
    });

    test('mobile money pays the amount due in one tender', () {
      final body = saleBody(
        sessionUid: 'S1',
        customerId: '9',
        currency: 'TZS',
        lines: [line()],
        tender: QsTender.mobileMoney,
        total: 1000,
        ageVerified: true,
      );
      expect(body['tenders'], [
        {'tenderType': 'MOBILE_MONEY', 'amount': 1000.0},
      ]);
      expect(body.containsKey('tenderedAmount'), isFalse);
      expect(body['ageVerified'], isTrue);
    });

    test('a discount travels with its approval, per line', () {
      final approved = line(discount: 100)..discountAuthorisedByUid = 'SUP1';
      final unapproved = line(discount: 50);
      expect(approved.toJson()['lineDiscountAmount'], 100);
      expect(approved.toJson()['discountAuthorisedByUid'], 'SUP1');
      expect(
        unapproved.toJson().containsKey('discountAuthorisedByUid'),
        isFalse,
      );
      expect(unapproved.hasUnapprovedDiscount, isTrue);
      expect(approved.hasUnapprovedDiscount, isFalse);
    });
  });

  group('till status', () {
    test('ready only with an open shift', () {
      final noShift = MobileTillStatus.fromJson(const {'canSell': true});
      final open = MobileTillStatus.fromJson(const {
        'canSell': true,
        'sessionUid': 'S1',
        'salesCount': 3,
      });
      expect(noShift.ready, isFalse);
      expect(open.ready, isTrue);
      expect(open.salesCount, 3);
      // Withheld from a seller who counts blind: unknown, not zero (P7).
      expect(
        MobileTillStatus.fromJson(const {
          'canSell': true,
          'salesCount': 3,
          'salesTotal': null,
        }).salesTotal,
        isNull,
      );
    });

    test('an old shift must be closed first', () {
      final s = MobileTillStatus.fromJson(const {
        'canSell': false,
        'reason': 'SHIFT_TOO_OLD',
        'message': 'Close it first',
        'sessionUid': 'S0',
        'walkInCustomerId': '12',
      });
      expect(s.mustCloseShift, isTrue);
      expect(s.walkInCustomerId, '12');
    });

    test('age-restricted products are marked', () {
      expect(
        QsProduct.fromJson(const {'restrictedKind': 'ALCOHOL'}).restricted,
        isTrue,
      );
      expect(
        QsProduct.fromJson(const {'restrictedKind': null}).restricted,
        isFalse,
      );
    });
  });

  group('receipt', () {
    final r = QsReceipt(
      invoiceUid: 'I1',
      invoiceNumber: 'INV-1',
      currency: 'TZS',
      total: 2500,
      vat: 381,
      lines: [QsReceiptLine.of(line(qty: 3, discount: 500))],
      tender: QsTender.cash,
      tendered: 3000,
      customerName: 'Walk-in',
      at: DateTime(2026, 12, 9, 8, 30),
      companyName: 'Tembo Group',
      tillName: 'Mobile — Asha',
    );

    test('says it is not a fiscal receipt, with the change', () {
      final text = receiptText(r);
      expect(text, contains(kNotFiscalLine));
      expect(text, contains('Change'));
      expect(text, contains('500'));
      expect(text, contains('INV-1'));
    });

    test('no line is wider than the paper', () {
      for (final width in [32, 48]) {
        for (final l in receiptText(r, width: width).split('\n')) {
          expect(l.length, lessThanOrEqualTo(width), reason: '"$l"');
        }
      }
    });

    test('ESC/POS job is printable ASCII between reset and cut', () {
      final bytes = escPosBytes(receiptText(r));
      expect(bytes.take(2), [0x1B, 0x40]);
      expect(bytes.skip(bytes.length - 4), [0x1D, 0x56, 0x42, 0x00]);
      final body = bytes.sublist(2, bytes.length - 4);
      expect(body.every((b) => b == 0x0A || (b >= 0x20 && b <= 0x7E)), isTrue);
      // The em dash in "Mobile — Asha" prints as a hyphen, not "?".
      expect(String.fromCharCodes(body), contains('Mobile - Asha'));
    });

    test('the shared copy carries the same total and the fiscal note', () {
      final doc = receiptDoc(r);
      expect(doc.footnote, contains(kNotFiscalLine));
      expect(doc.totals.first.value.display, 'TZS 2,500.00');
    });
  });

  group('who opens on Quick sale', () {
    bool Function(String) can(Set<String> codes) => codes.contains;

    test('an attendant who can sell', () {
      expect(
        opensOnQuickSale(can({'POS.SALE.CREATE', 'SALES.INVOICE.VIEW'})),
        isTrue,
      );
    });

    test('not a manager who reconciles tills or sees valuation', () {
      expect(
        opensOnQuickSale(can({'POS.SALE.CREATE', 'POS.SESSION.RECONCILE'})),
        isFalse,
      );
      expect(
        opensOnQuickSale(can({'POS.SALE.CREATE', 'INVENTORY.VALUATION.VIEW'})),
        isFalse,
      );
    });

    test('not someone who cannot sell', () {
      expect(opensOnQuickSale(can({'SALES.INVOICE.VIEW'})), isFalse);
    });
  });

  // The charge bar sits in a Row under the basket. The theme gives every
  // FilledButton an infinite minimum width, which once collapsed this bar to a
  // one-letter-per-line column with no Charge button — caught only on screen.
  for (final width in [320.0, 360.0, 412.0]) {
    testWidgets('charge bar lays out at $width px with its Charge button', (
      tester,
    ) async {
      tester.view.physicalSize = Size(width, 700);
      tester.view.devicePixelRatio = 1.0;
      addTearDown(tester.view.reset);
      var charged = 0;
      await tester.pumpWidget(
        MaterialApp(
          theme: buildHqTheme(),
          home: Scaffold(
            body: const SizedBox.expand(),
            bottomNavigationBar: QuickSaleChargeBar(
              lines: 12,
              total: 'TZS 1,234,567,890',
              enabled: true,
              onCharge: () => charged++,
            ),
          ),
        ),
      );
      expect(tester.takeException(), isNull);
      final charge = tester.getSize(find.text('Charge'));
      expect(charge.width, greaterThan(40));
      expect(find.text('12 items'), findsOneWidget);
      // The count is on one line, not stacked letter by letter.
      expect(tester.getSize(find.text('12 items')).height, lessThan(30));
      await tester.tap(find.text('Charge'));
      expect(charged, 1);
    });
  }
}
