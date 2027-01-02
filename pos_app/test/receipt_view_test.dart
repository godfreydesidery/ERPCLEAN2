import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/features/receipt/receipt_text.dart';
import 'package:pos_app/features/receipt/receipt_view.dart';
import 'package:pos_app/models/auth.dart';
import 'package:pos_app/models/context.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/pos.dart';
import 'package:pos_app/models/sale.dart';
import 'package:pos_app/services/receipt_printer.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// The "Sale complete" dialog renders the same text the printer gets, so the
/// screen and the paper cannot drift apart. This drives the real dialog and
/// fails on any layout overflow (Flutter reports those as test exceptions).
void main() {
  Receipt receiptOf(
          {String? posSessionId,
          String? createdByName,
          TenderType tender = TenderType.cash}) =>
      Receipt(
        invoice: SalesInvoice(
          id: '1',
          uid: 'INV-UID',
          invoiceNumber: 'INV-0042',
          status: InvoiceStatus.finalised,
          customerId: '424242',
          customerName: null,
          agentName: null,
          currency: 'TZS',
          netTotalAmount: 2161.02,
          vatTotalAmount: 388.98,
          grossTotalAmount: 2550,
          taxSummary: null,
          finalisedAt: DateTime(2026, 10, 2, 8, 36, 15),
          notes: null,
          posSessionId: posSessionId,
          createdByName: createdByName,
        ),
        lines: [
          for (final (i, name, gross) in [
            (1, 'SCHWEPPES SODA', 1000.0),
            (2, 'DABAGA PREMIUM', 1200.0),
            (3, 'SHOPPERS WHITE BREAD LARGE LOAF 600G', 350.0),
          ])
            InvoiceLine(
              lineNo: i,
              productCode: 'P$i',
              productName: name,
              unitName: 'pcs',
              quantity: 1,
              unitPriceAmount: gross,
              lineDiscountAmount: 0,
              netAmount: gross / 1.18,
              vatAmount: gross - gross / 1.18,
              grossAmount: gross,
              vatRate: 18,
              vatStatus: VatStatus.standard,
            ),
        ],
        payments: [
          InvoicePayment(
              tenderType: tender,
              amount: 3000,
              changeAmount: 450,
              reference: null),
        ],
        clientTxnId: 'txn',
        tenderedAmount: 3000,
      );

  final receipt = receiptOf();

  String receiptText(WidgetTester tester) => tester
      .widgetList<Text>(find.byType(Text))
      .map((t) => t.data ?? '')
      .firstWhere((s) => s.contains('RECEIPT NO:'));

  Future<void> open(WidgetTester tester, Size size,
      {Receipt? r,
      AppData? app,
      bool reprint = false,
      bool justCompleted = true,
      _Printer? printer}) async {
    tester.view.physicalSize = size;
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(ProviderScope(
      overrides: [
        appControllerProvider.overrideWith(() => _TestApp(app ?? _app())),
        if (printer != null) receiptPrinterProvider.overrideWithValue(printer),
      ],
      child: MaterialApp(
        home: Consumer(
          builder: (context, ref, _) => Scaffold(
            body: Center(
              child: ElevatedButton(
                onPressed: () => showReceiptSheet(context, ref, r ?? receipt,
                    reprint: reprint, justCompleted: justCompleted),
                child: const Text('open'),
              ),
            ),
          ),
        ),
      ),
    ));
    await tester.tap(find.text('open'));
    await tester.pumpAndSettle();
  }

  for (final size in [const Size(1366, 768), const Size(800, 600)]) {
    testWidgets('shows the new layout without overflow at $size',
        (tester) async {
      await open(tester, size);
      expect(find.text('Sale complete'), findsOneWidget);
      final t = receiptText(tester);
      expect(t, contains('TEST CO'));
      expect(t, contains('CUSTOMER NAME:'));
      expect(t, contains('INV-0042'));
      expect(t, contains('Description'));
      expect(t, contains('TAX A-18%'));
      expect(t, contains('TOTAL INCL OF TAX:'));
      expect(t, contains('TZS 2,550.00'));
      expect(t, contains('CHANGE'));
      expect(t, isNot(contains('424242')));
      expect(tester.takeException(), isNull);
    });
  }

  testWidgets('gift toggle hides prices on screen and brings them back',
      (tester) async {
    await open(tester, const Size(1366, 768));

    await tester.tap(find.text('Gift receipt'));
    await tester.pumpAndSettle();
    var t = receiptText(tester);
    expect(t, contains('gift receipt - prices hidden'));
    expect(t, isNot(contains('TOTAL INCL OF TAX')));

    await tester.tap(find.text('Show prices'));
    await tester.pumpAndSettle();
    t = receiptText(tester);
    expect(t, contains('TOTAL INCL OF TAX:'));
    expect(tester.takeException(), isNull);
  });

  group('COPY mark (POS-G19)', () {
    testWidgets('a receipt reopened to reprint shows COPY', (tester) async {
      await open(tester, const Size(1366, 768), reprint: true);
      expect(receiptText(tester), contains('*** COPY ***'));
    });

    testWidgets('the receipt straight after the sale does not', (tester) async {
      await open(tester, const Size(1366, 768));
      expect(receiptText(tester), isNot(contains('COPY')));
    });
  });

  group('CASHIER line', () {
    testWidgets('names the person who rang the sale, not the one reprinting it',
        (tester) async {
      await open(tester, const Size(1366, 768),
          r: receiptOf(createdByName: 'Amina Mwanga'),
          app: _app(meName: 'Bakari Mbaga'),
          reprint: true);
      final t = receiptText(tester);
      expect(t, contains('Amina Mwanga'));
      expect(t, isNot(contains('Bakari Mbaga')));
    });

    testWidgets('an old reprint with no recorded name leaves the line off',
        (tester) async {
      await open(tester, const Size(1366, 768),
          app: _app(meName: 'Bakari Mbaga'), reprint: true);
      final t = receiptText(tester);
      expect(t, isNot(contains('CASHIER:')));
      expect(t, isNot(contains('Bakari Mbaga')));
    });

    testWidgets('straight after the sale it is the signed-in cashier',
        (tester) async {
      await open(tester, const Size(1366, 768),
          app: _app(meName: 'Bakari Mbaga'));
      expect(receiptText(tester), contains('Bakari Mbaga'));
    });
  });

  group('Refund / reverse button', () {
    const cashier = {Perms.saleVoid};
    const supervisor = {'SALES.INVOICE.VOID'};

    testWidgets('shows for a sale on the cashier\'s own open shift',
        (tester) async {
      await open(tester, const Size(1366, 768),
          r: receiptOf(posSessionId: '7'),
          app: _app(perms: cashier, shiftId: '7'));
      expect(find.text('Refund / reverse'), findsOneWidget);
    });

    testWidgets('is hidden from a cashier on a colleague\'s sale',
        (tester) async {
      await open(tester, const Size(1366, 768),
          r: receiptOf(posSessionId: '9'),
          app: _app(perms: cashier, shiftId: '7'));
      expect(find.text('Refund / reverse'), findsNothing);
    });

    testWidgets('shows to a supervisor on any sale', (tester) async {
      await open(tester, const Size(1366, 768),
          r: receiptOf(posSessionId: '9'),
          app: _app(perms: supervisor, shiftId: '7'));
      expect(find.text('Refund / reverse'), findsOneWidget);
    });

    testWidgets('an older server that sends no session leaves it to the server',
        (tester) async {
      await open(tester, const Size(1366, 768),
          app: _app(perms: cashier, shiftId: '7'));
      expect(find.text('Refund / reverse'), findsOneWidget);
    });
  });

  group('when the sale completes (issue #600)', () {
    const wide = Size(1366, 768);
    final kick = [...escInit, ...escDrawerKick];
    void till({bool every = false, bool auto = false, String mode = 'escpos', bool drawer = true}) =>
        SharedPreferences.setMockInitialValues({
          'cfg.receiptPrinterName': 'EPSON',
          'cfg.printMode': mode,
          'cfg.kickDrawer': drawer,
          'cfg.drawerEverySale': every,
          'cfg.autoPrintReceipt': auto,
        });
    bool opens(List<int> job) =>
        String.fromCharCodes(job).contains(String.fromCharCodes(escDrawerKick));

    testWidgets('the drawer opens without printing, and printing later does not open it again',
        (tester) async {
      till();
      final p = _Printer();
      await open(tester, wide, printer: p);
      expect(p.jobs, [kick]);
      await tester.tap(find.text('Print'));
      await tester.pumpAndSettle();
      expect(p.jobs.length, 2);
      expect(opens(p.jobs[1]), isFalse);
    });

    testWidgets('a card sale opens it only when the till opens it for every sale',
        (tester) async {
      till();
      final p = _Printer();
      await open(tester, wide, printer: p, r: receiptOf(tender: TenderType.card));
      expect(p.jobs, isEmpty);
    });

    testWidgets('every sale', (tester) async {
      till(every: true);
      final p = _Printer();
      await open(tester, wide, printer: p, r: receiptOf(tender: TenderType.card));
      expect(p.jobs, [kick]);
    });

    testWidgets('nothing for a reprint',
        (tester) async {
      final p = _Printer();
      till(auto: true);
      await open(tester, wide, printer: p, reprint: true);
      expect(p.jobs, isEmpty);
    });
    testWidgets('nothing for a sale found to have gone through earlier', (tester) async {
      final p = _Printer();
      till(auto: true);
      await open(tester, wide, printer: p, justCompleted: false);
      expect(p.jobs, isEmpty);
    });
    testWidgets('nothing in plain text mode', (tester) async {
      final p = _Printer();
      till(mode: 'plain');
      await open(tester, wide, printer: p);
      expect(p.jobs, isEmpty);
    });
    testWidgets('nothing when the drawer is off', (tester) async {
      final p = _Printer();
      till(drawer: false);
      await open(tester, wide, printer: p);
      expect(p.jobs, isEmpty);
    });

    testWidgets('prints by itself once, opening the drawer in the same job; the next is a copy',
        (tester) async {
      till(auto: true);
      final p = _Printer();
      await open(tester, wide, printer: p);
      expect(p.jobs.length, 1);
      expect(opens(p.jobs.single), isTrue);
      expect(String.fromCharCodes(p.jobs.single), isNot(contains('COPY')));
      await tester.tap(find.text('Print'));
      await tester.pumpAndSettle();
      expect(opens(p.jobs[1]), isFalse);
      expect(String.fromCharCodes(p.jobs[1]), contains('COPY'));
    });

    testWidgets('a printer fault leaves the sale complete, and the next print opens the drawer',
        (tester) async {
      till();
      final p = _Printer()..fail = true;
      await open(tester, wide, printer: p);
      expect(find.text('Sale complete'), findsOneWidget);
      expect(find.textContaining('did not open'), findsOneWidget);
      expect(tester.takeException(), isNull);
      p.fail = false;
      await tester.tap(find.text('Print'));
      await tester.pumpAndSettle();
      expect(opens(p.jobs.single), isTrue);
    });
  });

  group('shouldKickDrawer', () {
    bool kick({
      bool configured = true,
      bool cash = true,
      bool everySale = false,
      bool reprint = false,
      bool gift = false,
      bool reversed = false,
      bool alreadyOpened = false,
    }) =>
        shouldKickDrawer(
            configured: configured,
            cash: cash,
            everySale: everySale,
            reprint: reprint,
            gift: gift,
            reversed: reversed,
            alreadyOpened: alreadyOpened);

    test('opens on the first print of the sale itself', () {
      expect(kick(), isTrue);
    });
    test('only for cash, unless the till opens it for every sale', () {
      expect(kick(cash: false), isFalse);
      expect(kick(cash: false, everySale: true), isTrue);
    });
    test('never when the till is not set to open it', () {
      expect(kick(configured: false), isFalse);
    });
    test('never on a reprint, a gift receipt, a reversed sale or a second copy',
        () {
      expect(kick(reprint: true), isFalse);
      expect(kick(gift: true), isFalse);
      expect(kick(reversed: true), isFalse);
      expect(kick(alreadyOpened: true), isFalse);
    });
  });

  test('an EXPENSE payout is named as such, not folded into Paid out', () {
    expect(PosPayoutType.fromWire('EXPENSE'), PosPayoutType.expense);
    expect(PosPayoutType.expense.label, 'Expense');
  });
}

AppData _app({
  String meName = 'Test Cashier',
  Set<String> perms = const {},
  String? shiftId,
}) =>
    AppData(
      context: PosContext(
        organisationUid: 'ORG',
        company: Company(id: '1', uid: 'C-1', name: 'Test Co'),
        branch: Branch(
            id: '1', uid: 'B-1', companyId: '1', companyUid: 'C-1',
            code: 'HQ', name: 'HQ', isDefault: true, status: 'ACTIVE'),
      ),
      me: Me(
        uid: 'U-1',
        username: 'tester',
        displayName: meName,
        isRoot: false,
        activeCompanyUid: 'C-1',
        activeBranchUid: 'B-1',
        permissions: perms,
      ),
      shift: shiftId == null
          ? null
          : PosSession(
              id: shiftId,
              uid: 'S-$shiftId',
              posTillId: '1',
              cashierId: '1',
              sessionNumber: 'S-0001',
              status: PosSessionStatus.open,
              openedAt: DateTime(2026, 10, 2, 7),
              closedAt: null,
              reconciledAt: null,
              openingFloatAmount: 0,
              countedCashAmount: null,
              expectedCashAmount: null,
              varianceAmount: null,
              notes: null,
            ),
    );

class _Printer implements ReceiptPrinter {
  final List<List<int>> jobs = [];
  bool fail = false;

  @override
  Future<void> printRaw(String printerName, List<int> bytes) async {
    if (fail) throw ReceiptPrinterException('Printer is off.');
    jobs.add(bytes);
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

class _TestApp extends AppController {
  _TestApp(this._data);
  final AppData _data;
  @override
  AppData build() => _data;
}
