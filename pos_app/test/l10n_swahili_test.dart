// G-64: English + Swahili. Every key exists in both ARB files with the same
// placeholders, and every printed document — receipt, gift receipt, X/Z-read,
// items sold, kitchen slip, bill, debt-payment receipt, refund slip — fits the
// 32- and 48-column papers in both languages. English output is unchanged
// (the existing layout tests pin it); the Swahili receipt is pinned here.
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/config/till_language.dart';
import 'package:pos_app/features/receipt/debt_payment_text.dart';
import 'package:pos_app/features/receipt/receipt_text.dart';
import 'package:pos_app/features/receipt/refund_slip_text.dart';
import 'package:pos_app/features/receipt/report_text.dart';
import 'package:pos_app/features/restaurant/slip_text.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/customer_account.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/pos.dart';
import 'package:pos_app/models/restaurant.dart';
import 'package:pos_app/models/sale.dart';
import 'package:pos_app/models/sale_return.dart';
import 'package:pos_app/models/session_report.dart';

Map<String, dynamic> _arb(String name) =>
    jsonDecode(File('lib/l10n/$name').readAsStringSync()) as Map<String, dynamic>;

Set<String> _keys(Map<String, dynamic> arb) =>
    arb.keys.where((k) => !k.startsWith('@')).toSet();

final _sw = L10n.of('sw');
final _en = L10n.of('en');

Receipt _receipt({bool credit = false}) {
  final inv = SalesInvoice(
    id: '1',
    uid: 'invuid',
    invoiceNumber: 'INV-0001',
    status: InvoiceStatus.finalised,
    customerId: 'C1',
    customerName: 'Mama Neema Duka',
    agentName: null,
    currency: 'TZS',
    netTotalAmount: 3000,
    vatTotalAmount: 540,
    grossTotalAmount: 3540,
    taxSummary: null,
    finalisedAt: DateTime(2026, 12, 23, 14, 30),
    notes: null,
  );
  return Receipt(
    invoice: inv,
    lines: [
      InvoiceLine(
        lineNo: 1,
        productCode: 'P1',
        productName: 'Sukari 1kg',
        unitName: 'pcs',
        quantity: 2,
        unitPriceAmount: 1000,
        lineDiscountAmount: 100,
        netAmount: 2000,
        vatAmount: 360,
        grossAmount: 2360,
        vatRate: 0.18,
      ),
      InvoiceLine(
        lineNo: 2,
        productCode: 'P2',
        productName: 'Mafuta ya kupikia Tembo lita 5 chupa kubwa',
        unitName: 'pcs',
        quantity: 1,
        unitPriceAmount: 1000,
        lineDiscountAmount: 0,
        netAmount: 1000,
        vatAmount: 180,
        grossAmount: 1180,
        vatRate: 0.18,
      ),
    ],
    payments: [
      if (credit)
        InvoicePayment(
            tenderType: TenderType.cash, amount: 2000, changeAmount: 0, reference: null),
      if (!credit) ...[
      InvoicePayment(
          tenderType: TenderType.mobileMoney,
          amount: 2000,
          changeAmount: 0,
          reference: 'MP123'),
      InvoicePayment(
          tenderType: TenderType.cash,
          amount: 2000,
          changeAmount: 460,
          reference: null),
      ],
    ],
    clientTxnId: 'txn',
    tenderedAmount: credit ? 2000 : 4000,
  );
}

String _receiptText(int width, AppLocalizations? t,
        {bool gift = false, bool copy = false, bool reversed = false}) =>
    buildReceiptText(
      receipt: _receipt(),
      companyName: 'Tembo Group',
      branchName: 'Dar HQ',
      cashierName: 'Amina Mwanga',
      width: width,
      gift: gift,
      copy: copy,
      reversed: reversed,
      reversedBy: 'Halima Juma',
      companyDetailLines: const ['Plot 12 Nyerere Road', 'TIN: 123-456-789'],
      served: (waiter: 'Asha', where: _sw.prtBillTable('T4'), order: 'ORD-0007'),
      strings: t,
    );

const _ctx = ReportContext(
  companyName: 'Tembo Cafe',
  branchName: 'Dar es Salaam',
  cashierName: 'Imani',
  sessionNumber: 'POS-0062',
  currency: 'TZS',
);

List<TenderSubtotal> _tenders() => [
      TenderSubtotal(tenderType: TenderType.cash, amount: 1288000),
      TenderSubtotal(tenderType: TenderType.mobileMoney, amount: 12020),
      TenderSubtotal(tenderType: TenderType.complimentary, amount: 6000),
    ];

List<PayoutSubtotal> _payouts() => [
      PayoutSubtotal(payoutType: PosPayoutType.refund, amount: 1500, count: 2),
      PayoutSubtotal(payoutType: PosPayoutType.paidOut, amount: 500, count: 1),
      PayoutSubtotal(payoutType: PosPayoutType.expense, amount: 0, count: 0),
    ];

ZRead _z() => ZRead(
      sessionUid: 'S1',
      openedAt: DateTime(2026, 12, 23, 7, 30),
      closedAt: DateTime(2026, 12, 23, 22, 5),
      reconciledAt: DateTime(2026, 12, 23, 22, 20),
      openingFloatAmount: 20000,
      totalSalesAmount: 1306020,
      cashTenderAmount: 1288000,
      totalPayoutsNetAmount: 2000,
      expectedCashAmount: 1306000,
      countedCashAmount: 1305500,
      varianceAmount: -500,
      invoiceCount: 40,
      tenderSubtotals: _tenders(),
      payoutSubtotals: _payouts(),
      breakdown: ZReadBreakdown.fromJson({
        'grossSalesAmount': 1318020,
        'discountAmount': 12000,
        'netSalesAmount': 1306020,
        'vatAmount': 199223.39,
        'transactionCount': '40',
        'voidCount': 2,
        'voidAmount': 12000,
        'returnCount': 1,
        'returnAmount': 1180,
        'categories': [
          {'name': 'VINYWAJI', 'amount': 238000, 'count': '12'},
        ],
        'departments': [
          {'name': 'JIKONI', 'amount': 500000, 'count': '30'},
        ],
        'teamMembers': [
          {'name': 'Imani Samantar', 'amount': 1306020, 'count': '40'},
        ],
      }),
    );

XRead _x() => XRead(
      sessionUid: 'S1',
      openedAt: DateTime(2026, 12, 23, 7, 30),
      openingFloatAmount: 20000,
      totalSalesAmount: 1306020,
      cashTenderAmount: 1288000,
      totalPayoutsNetAmount: 2000,
      expectedCashAmount: 1306000,
      invoiceCount: 40,
      tenderSubtotals: _tenders(),
      payoutSubtotals: _payouts(),
    );

SessionReport _report() => SessionReport.fromJson({
      'sessionUid': 'S1',
      'sessionNumber': 'POS-0062',
      'status': 'CLOSED',
      'tillName': 'Kaunta 1',
      'cashierName': 'Imani',
      'openedAt': '2026-12-23T07:30:00',
      'closedAt': '2026-12-23T22:05:00',
      'provisional': true,
      'zRead': <String, dynamic>{},
      'items': [
        {'productName': 'Chai ya maziwa', 'unitName': 'Kikombe', 'quantity': 12, 'amount': 18000},
        {'productName': 'Chipsi mayai', 'unitName': '', 'quantity': 3, 'amount': 1290000},
      ],
    });

PrepSlip _slip({bool isVoid = false, bool takeaway = false}) => PrepSlip(
      isVoid: isVoid,
      stationUid: 'S2',
      stationName: 'Jikoni',
      printerHost: null,
      printerPort: 9100,
      orderNumber: 'ORD-0007',
      takeaway: takeaway,
      tableName: 'T4',
      guestCount: 3,
      round: 2,
      reprint: true,
      byName: 'Asha',
      at: DateTime(2026, 12, 23, 12, 40),
      lines: [
        PrepSlipLine(productName: 'Wali nyama', quantity: 2, note: 'bila pilipili'),
        PrepSlipLine(productName: 'Ndizi', quantity: 1, course: 2,
            voidReason: isVoid ? 'Mteja amebadili' : null),
      ],
    );

RestaurantBill _bill() => RestaurantBill(
      orderUid: 'O1',
      orderNumber: 'ORD-0007',
      takeaway: false,
      tableName: 'T4',
      guestCount: 3,
      customerName: 'Bw. Juma',
      serverName: 'Asha',
      billedAt: DateTime(2026, 12, 23, 13, 5),
      printCount: 2,
      currency: 'TZS',
      lines: [
        BillLine(productName: 'Wali nyama', quantity: 2, unitPrice: 6000, amount: 12000),
      ],
      netTotal: 10169,
      vatTotal: 1831,
      grossTotal: 12000,
      unsentLineCount: 0,
    );

DebtPayment _payment() => DebtPayment.fromJson({
      'receiptUid': 'r1',
      'receiptNumber': 'RCT-0007',
      'receiptDate': '2026-12-23',
      'customerUid': 'c1',
      'customerName': 'Mama Neema Duka',
      'currency': 'TZS',
      'amount': 1250000,
      'tenderType': 'MOBILE_MONEY',
      'reference': 'MP-99881',
      'allocations': [
        {'documentNumber': 'INV-0101', 'amount': 1200000},
        {'documentNumber': null, 'amount': 45000},
      ],
      'onAccount': 5000,
      'balanceAfter': 0,
      'cashierName': 'John Komba',
    });

PosSaleReturn _return() => PosSaleReturn.fromJson({
      'uid': 'RET-UID',
      'returnNo': 'PRT-0001',
      'invoiceNumber': 'INV-0042',
      'reason': 'chupa imevunjika',
      'netAmount': 1000,
      'vatAmount': 180,
      'grossAmount': 1180,
      'currency': 'TZS',
      'refundTender': 'CASH',
      'authorisedBy': 'Jane Manager',
      'createdByName': 'Asha Cashier',
      'createdAt': '2026-12-23T09:14:03.512Z',
      'lines': [
        {'lineNo': 1, 'productName': 'Soda 500ml', 'qtyReturned': 1, 'grossAmount': 1180},
      ],
    });

/// Every printed document in [t] at [width].
Map<String, String> _documents(AppLocalizations t, int width) => {
      'receipt': _receiptText(width, t),
      'gift': _receiptText(width, t, gift: true),
      'reversed copy': _receiptText(width, t, copy: true, reversed: true),
      'credit sale': buildReceiptText(
          receipt: _receipt(credit: true),
          companyName: 'Tembo Group',
          branchName: '',
          cashierName: 'Amina',
          width: width,
          gift: false,
          strings: t),
      'test print': sampleReceiptText(width: width, strings: t),
      'x-read': buildXReadText(x: _x(), ctx: _ctx, width: width, strings: t),
      'z-read': buildZReadText(z: _z(), ctx: _ctx, width: width, reprint: true, strings: t),
      'items sold': buildItemsSoldText(report: _report(), ctx: _ctx, width: width, strings: t),
      'kitchen slip': buildSlipText(_slip(), width: width, strings: t),
      'void slip': buildSlipText(_slip(isVoid: true, takeaway: true), width: width, strings: t),
      'bill': buildBillText(_bill(),
          companyName: 'Tembo Cafe', branchName: 'Dar', width: width, strings: t),
      'debt payment': buildDebtPaymentText(
          payment: _payment(),
          companyName: 'Tembo Group',
          branchName: 'Dar HQ',
          width: width,
          copy: true,
          strings: t),
      'refund slip': buildRefundSlipText(
          ret: _return(),
          companyName: 'Tembo Group',
          branchName: 'Dar HQ',
          width: width,
          copy: true,
          strings: t),
    };

void main() {
  group('ARB files', () {
    final en = _arb('app_en.arb');
    final sw = _arb('app_sw.arb');

    test('every key exists in both languages', () {
      expect(_keys(sw).difference(_keys(en)), isEmpty, reason: 'Swahili only');
      expect(_keys(en).difference(_keys(sw)), isEmpty, reason: 'no Swahili');
      expect(_keys(en).length, greaterThan(1000));
    });

    test('no Swahili text is empty, and each keeps its placeholders', () {
      for (final key in _keys(en)) {
        expect((sw[key] as String).trim(), isNotEmpty, reason: key);
        final meta = en['@$key'] as Map<String, dynamic>?;
        final placeholders =
            (meta?['placeholders'] as Map<String, dynamic>?)?.keys ?? const <String>[];
        for (final p in placeholders) {
          expect(RegExp('\\{$p[},]').hasMatch(sw[key] as String), isTrue,
              reason: '$key lost {$p}');
        }
      }
    });
  });

  group('till language setting', () {
    test('receipt follows the screen unless set on its own', () {
      expect(const TillLanguage().receiptLanguage, 'en');
      expect(const TillLanguage(screen: 'sw').receiptLanguage, 'sw');
      expect(const TillLanguage(screen: 'sw', receipt: 'en').receiptLanguage, 'en');
      expect(const TillLanguage(screen: 'en', receipt: 'sw').receiptStrings.prtThankYou,
          'Asante!');
    });

    test('an unknown stored code means English', () {
      expect(normaliseLanguage('fr'), 'en');
      expect(normaliseLanguage(null), 'en');
      expect(const TillLanguage().copyWith(screen: 'xx').screen, 'en');
    });
  });

  group('printed documents fit the paper', () {
    for (final lang in ['en', 'sw']) {
      for (final width in [kCols58mm, kCols80mm]) {
        test('$lang at $width columns', () {
          _documents(L10n.of(lang), width).forEach((name, text) {
            for (final line in text.split('\n')) {
              expect(line.length, lessThanOrEqualTo(width),
                  reason: '$lang $name overflows: "$line"');
            }
          });
        });
      }
    }

    test('kitchen slip large lines fit half the paper', () {
      for (final t in [_en, _sw]) {
        for (final width in [kCols58mm, kCols80mm]) {
          for (final slip in [_slip(), _slip(isVoid: true, takeaway: true)]) {
            for (final l in buildSlipLines(slip, width: width, strings: t)) {
              expect(l.text.length, lessThanOrEqualTo(l.big ? width ~/ 2 : width),
                  reason: '"${l.text}"');
            }
          }
        }
      }
    });
  });

  group('Swahili receipt', () {
    test('omitting the strings prints English, as before', () {
      expect(_receiptText(kCols58mm, null), _receiptText(kCols58mm, _en));
      expect(_receiptText(kCols58mm, null), contains('TOTAL INCL OF TAX:'));
      expect(_receiptText(kCols58mm, null), contains('MOBILE MONEY'));
    });

    // Pinned layouts (reviewer copy in docs/i18n/pos-sw-review.md).
    test('58 mm, 32 columns', () {
      expect(_receiptText(kCols58mm, _sw), _sw32);
    });

    test('80 mm, 48 columns', () {
      expect(_receiptText(kCols80mm, _sw), _sw48);
    });

    test('carries the Swahili labels at both widths', () {
      for (final width in [kCols58mm, kCols80mm]) {
        final text = _receiptText(width, _sw, copy: true, reversed: true);
        for (final label in [
          'JINA LA MTEJA:',
          'NAMBA YA RISITI:',
          'KESHIA:',
          'MHUDUMU:',
          'Bidhaa',
          'Idadi',
          'Kiasi',
          'punguzo',
          'JUMLA BILA KODI:',
          'KODI A-18%',
          'JUMLA PAMOJA NA KODI:',
          'PESA KWA SIMU',
          'TASLIMU',
          'CHENJI',
          'Asante!',
          '*** NAKALA ***',
          '*** IMEBATILISHWA ***',
          'Imeidhinishwa na Halima Juma',
        ]) {
          expect(text, contains(label), reason: '$width: $label');
        }
        // No English label leaks onto a Swahili receipt.
        for (final english in ['CUSTOMER', 'RECEIPT NO', 'TOTAL', 'CHANGE', 'CASH', 'Thank']) {
          expect(text, isNot(contains(english)), reason: '$width: $english');
        }
      }
    });
  });

  group('Swahili reports and slips', () {
    test('Z-read', () {
      final z = buildZReadText(z: _z(), ctx: _ctx, width: kCols58mm, strings: _sw);
      for (final s in [
        'MWISHO WA ZAMU',
        'Mauzo (malipo yote)',
        'Taslimu',
        'Pesa ya kuanzia',
        'Pesa inayotarajiwa',
        'Pesa iliyohesabiwa',
        'TOFAUTI TZS',
        'Droo ina PUNGUFU ya 500.00.',
        'MUHTASARI',
        'Mauzo yaliyofutwa (2)',
        'Marejesho (1)',
        'Keshia ____',
        '*** SI RISITI YA KODI (EFD) ***',
      ]) {
        expect(z, contains(s), reason: s);
      }
      expect(z, contains('Z-READ'));
    });

    test('kitchen slip and bill', () {
      final slip = buildSlipText(_slip(isVoid: true), width: kCols80mm, strings: _sw);
      expect(slip, contains('IMEFUTWA - USIANDAE'));
      expect(slip, contains('MEZA T4'));
      expect(slip, contains('Sababu: Mteja amebadili'));
      expect(slip, contains('-- MLO 2 --'));
      final bill = buildBillText(_bill(),
          companyName: 'Tembo Cafe', branchName: '', width: kCols58mm, strings: _sw);
      expect(bill, contains('BILI - SI RISITI'));
      expect(bill, contains('NAKALA 1'));
      expect(bill, contains('JUMLA TZS'));
      expect(bill, contains('Tafadhali lipia kwa keshia.'));
    });

    test('debt payment and refund slip', () {
      final pay = buildDebtPaymentText(
          payment: _payment(), companyName: 'T', branchName: '', width: kCols58mm,
          strings: _sw);
      expect(pay, contains('RISITI YA MALIPO'));
      expect(pay, contains('PESA KWA SIMU'));
      expect(pay, contains('DENI LILILOBAKI:'));
      expect(pay, contains('Ankara'));
      final ret = buildRefundSlipText(
          ret: _return(), companyName: 'T', branchName: '', width: kCols58mm, strings: _sw);
      expect(ret, contains('*** MAREJESHO ***'));
      expect(ret, contains('TASLIMU'));
      expect(ret, contains('SABABU:'));
    });
  });
}

/// For sample dumps (G-64 review sheet).
Map<String, String> documentsFor(String lang, int width) => _documents(L10n.of(lang), width);

// One string per printed line, so the check does not depend on the line
// endings this file is checked out with.
final _sw32 = [
  '          TEMBO GROUP',
  '      Plot 12 Nyerere Road',
  '        TIN: 123-456-789',
  '             Dar HQ',
  '================================',
  'JINA LA MTEJA:   Mama Neema Duka',
  '================================',
  'NAMBA YA RISITI:        INV-0001',
  'TAREHE YA RISITI:     23-12-2026',
  'MUDA WA RISITI:         14:30:00',
  'KESHIA:             Amina Mwanga',
  'MHUDUMU:                    Asha',
  'MEZA / ODA:   Meza T4 / ORD-0007',
  '================================',
  'Bidhaa          Idadi    Kiasi  ',
  'Sukari 1kg          2 2,360.00 A',
  '  @ 1,000.00',
  '  punguzo 100.00',
  'Mafuta ya           1 1,180.00 A',
  'kupikia Tembo',
  'lita 5 chupa',
  'kubwa',
  '================================',
  'JUMLA BILA KODI:        3,000.00',
  'KODI A-18%                540.00',
  'JUMLA YA KODI:            540.00',
  'JUMLA PAMOJA NA KODI:',
  '                    TZS 3,540.00',
  '================================',
  'PESA KWA SIMU           2,000.00',
  'TASLIMU                 2,000.00',
  'CHENJI                    460.00',
  '',
  '            Asante!',
].join('\n');

final _sw48 = [
  '                  TEMBO GROUP',
  '              Plot 12 Nyerere Road',
  '                TIN: 123-456-789',
  '                     Dar HQ',
  '================================================',
  'JINA LA MTEJA:                   Mama Neema Duka',
  '================================================',
  'NAMBA YA RISITI:                        INV-0001',
  'TAREHE YA RISITI:                     23-12-2026',
  'MUDA WA RISITI:                         14:30:00',
  'KESHIA:                             Amina Mwanga',
  'MHUDUMU:                                    Asha',
  'MEZA / ODA:                   Meza T4 / ORD-0007',
  '================================================',
  'Bidhaa                          Idadi    Kiasi  ',
  'Sukari 1kg                          2 2,360.00 A',
  '  @ 1,000.00',
  '  punguzo 100.00',
  'Mafuta ya kupikia Tembo lita 5      1 1,180.00 A',
  'chupa kubwa',
  '================================================',
  'JUMLA BILA KODI:                        3,000.00',
  'KODI A-18%                                540.00',
  'JUMLA YA KODI:                            540.00',
  'JUMLA PAMOJA NA KODI:               TZS 3,540.00',
  '================================================',
  'PESA KWA SIMU                           2,000.00',
  'TASLIMU                                 2,000.00',
  'CHENJI                                    460.00',
  '',
  '                    Asante!',
].join('\n');
