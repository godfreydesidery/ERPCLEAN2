// Phones are sold and received by IMEI (ERP ADR-0078). An item that is not
// tracked sends and prints exactly what it always did.
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:orbix_hq/features/serial_numbers.dart';
import 'package:orbix_hq/services/catalog_service.dart';
import 'package:orbix_hq/services/operations_service.dart';
import 'package:orbix_hq/services/quick_sale_service.dart';
import 'package:orbix_hq/services/receipt_printer.dart';

const _a = '350000000000001';
const _b = '350000000000002';

QsLine _line({bool tracked = true, double qty = 1}) => QsLine(
  product: QsProduct.fromJson({
    'id': '7',
    'uid': 'P7',
    'code': 'PHN',
    'name': 'Phone X',
    'baseUnitUid': 'U1',
    'baseUnitCode': 'PCS',
    if (tracked) 'serialTracked': true,
    if (tracked) 'warrantyMonths': 12,
  }),
  unitId: '3',
  unitUid: 'U1',
  unitCode: 'PCS',
  price: const QsPrice(amount: 1000, vatInclusive: true),
  vatFraction: 0.18,
  minorUnits: 0,
  quantity: qty,
);

QsReceipt _receipt(QsLine l) => QsReceipt(
  invoiceUid: 'I',
  invoiceNumber: 'INV-1',
  currency: 'TZS',
  total: 1000,
  vat: 0,
  lines: [QsReceiptLine.of(l)],
  tender: QsTender.cash,
  tendered: 1000,
  customerName: 'Walk-in',
  at: DateTime(2026, 12, 26),
);

void main() {
  test('a tracked line wants one number per unit, and sends them', () {
    final l = _line(qty: 2);
    expect(l.serialsMissing, isTrue);
    l.serials = [_a, _b];
    expect(l.serialsMissing, isFalse);
    expect(l.toJson()['serialNumbers'], [_a, _b]);
  });

  test('an ordinary line is unchanged', () {
    final l = _line(tracked: false, qty: 1.5);
    expect(l.serialsMissing, isFalse);
    expect(l.toJson(), {'productId': '7', 'unitId': '3', 'quantity': 1.5});
    expect(receiptText(_receipt(l)), isNot(contains('IMEI')));
  });

  test('the receipt prints the IMEI and the warranty', () {
    final text = receiptText(_receipt(_line()..serials = [_a]));
    expect(text, contains('IMEI/SN: $_a'));
    expect(text, contains('Warranty: 12 months'));
  });

  test('receiving: one number per base unit, packs included', () {
    ReceiptLine line({required bool tracked}) => ReceiptLine(
      productUid: 'P',
      productName: 'Phone X',
      baseUnit: 'PCS',
      unitUid: 'U',
      unit: 'BOX',
      factorToBase: 2,
      qty: 1,
      unitCost: 5,
      serialTracked: tracked,
    );
    final phones = line(tracked: true);
    expect(phones.serialsMissing, isTrue);
    phones.serialNumbers = [_a, _b];
    expect(phones.serialsMissing, isFalse);
    expect(line(tracked: false).serialsMissing, isFalse);
    expect(ProductItem.fromJson({'uid': 'P'}).serialTracked, isFalse);
  });

  testWidgets('the dialog takes each number once and closes itself', (t) async {
    List<String>? got;
    await t.pumpWidget(
      MaterialApp(
        home: Builder(
          builder: (context) => TextButton(
            onPressed: () async => got = await askSerialNumbers(
              context,
              name: 'Phone X',
              needed: 2,
              elsewhere: {'TAKEN'},
            ),
            child: const Text('open'),
          ),
        ),
      ),
    );
    await t.tap(find.text('open'));
    await t.pumpAndSettle();
    Future<void> type(String s) async {
      await t.enterText(find.byKey(const Key('serial-input')), s);
      await t.testTextInput.receiveAction(TextInputAction.done);
      await t.pumpAndSettle();
    }

    await type('taken');
    expect(find.text('TAKEN is already entered.'), findsOneWidget);
    await type(' $_a ');
    await type(_a);
    expect(find.text('$_a is already entered.'), findsOneWidget);
    await type(_b);
    expect(find.byType(SerialNumbersDialog), findsNothing);
    expect(got, [_a, _b]);
  });
}
