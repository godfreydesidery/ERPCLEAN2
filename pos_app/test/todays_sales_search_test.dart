import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/features/session/session_menu.dart';
import 'package:pos_app/models/context.dart';
import 'package:pos_app/models/sale.dart';
import 'package:pos_app/services/sale_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/providers.dart';

/// POS-G20: "Today's sales" stopped at the first 100 and had no search, so on a
/// busy day the morning's receipts could not be found to reprint or return.
void main() {
  SalesInvoice inv(int n) => SalesInvoice.fromJson({
        'id': '$n',
        'uid': 'INV-UID-$n',
        'invoiceNumber': 'SI-${n.toString().padLeft(5, '0')}',
        'status': 'FINALISED',
        'customerId': '1',
        'customerName': 'Walk-in',
        'currency': 'TZS',
        'netTotalAmount': 1000,
        'vatTotalAmount': 0,
        'grossTotalAmount': 1000,
      });

  // 130 sales today, newest first: page 0 holds 130..31, page 1 holds 30..1.
  final all = [for (var n = 130; n >= 1; n--) inv(n)];

  late _PagedSales sales;

  Future<void> open(WidgetTester t) async {
    t.view.physicalSize = const Size(1366, 900);
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    sales = _PagedSales(all);
    await t.pumpWidget(ProviderScope(
      overrides: [
        appControllerProvider.overrideWith(_StubApp.new),
        saleServiceProvider.overrideWithValue(sales),
      ],
      child: MaterialApp(
        home: Scaffold(
          body: Consumer(
            builder: (context, ref, _) => TextButton(
                onPressed: () => showTodaysSales(context, ref),
                child: const Text('open')),
          ),
        ),
      ),
    ));
    await t.tap(find.text('open'));
    await t.pumpAndSettle();
  }

  testWidgets('pages past the first 100 with Load earlier sales', (t) async {
    await open(t);
    expect(sales.pages, [0]);

    await t.scrollUntilVisible(find.byKey(const Key('todays-sales-more')), 400,
        scrollable: find.byType(Scrollable).last);
    await t.tap(find.byKey(const Key('todays-sales-more')));
    await t.pumpAndSettle();

    expect(sales.pages, [0, 1]);
    expect(find.byKey(const Key('todays-sales-more')), findsNothing,
        reason: 'a short page is the last one');
  });

  testWidgets('a receipt number not on the first page is found and opened',
      (t) async {
    await open(t);

    await t.enterText(find.byKey(const Key('todays-sales-search')), 'SI-00007');
    await t.testTextInput.receiveAction(TextInputAction.search);
    await t.pumpAndSettle();

    expect(sales.pages, [0, 1], reason: 'reads on until the receipt turns up');
    expect(sales.opened, ['INV-UID-7']);
    await t.pump(const Duration(seconds: 4)); // let the toast expire
  });

  testWidgets('typing narrows the list to matching receipts', (t) async {
    await open(t);
    expect(find.text('SI-00130'), findsOneWidget);

    await t.enterText(find.byKey(const Key('todays-sales-search')), 'SI-0012');
    await t.pump();

    // SI-00120 .. SI-00129 are on the first page; the newest, SI-00130, is not one.
    expect(find.text('SI-00129'), findsOneWidget);
    expect(find.text('SI-00130'), findsNothing);
  });
}

class _StubApp extends AppController {
  @override
  AppData build() => AppData(
        context: PosContext(
          organisationUid: 'ORG',
          company: Company(id: '1', uid: 'C-1', name: 'Test Co'),
          branch: Branch(
              id: '1', uid: 'B-1', companyId: '1', companyUid: 'C-1',
              code: 'HQ', name: 'HQ', isDefault: true, status: 'ACTIVE'),
        ),
      );
}

class _PagedSales implements SaleService {
  _PagedSales(this.all);
  final List<SalesInvoice> all;
  final pages = <int>[];
  final opened = <String>[];

  @override
  Future<List<SalesInvoice>> listTodaysSales(String companyId,
      {required String branchId, DateTime? now, int page = 0, int size = 100}) async {
    pages.add(page);
    return all.skip(page * size).take(size).toList();
  }

  /// Records the open and refuses, so the test stays on the list.
  @override
  Future<Receipt> loadReceipt(String invoiceUid,
      {required String clientTxnId, double? tenderedAmount}) async {
    opened.add(invoiceUid);
    throw ApiException(statusCode: 404, message: 'Not here.');
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}
