// Session reports at the till (client request 2026-12-02): past sessions of this
// till or the branch, the full report, a Z-read copy stamped REPRINT that names
// THAT session, and the items sold as their own print.
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/features/receipt/report_text.dart';
import 'package:pos_app/features/session/session_menu.dart';
import 'package:pos_app/models/auth.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/pos.dart';
import 'package:pos_app/models/session_report.dart';
import 'package:pos_app/services/session_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/providers.dart';

Map<String, dynamic> _reportJson({String status = 'RECONCILED', bool provisional = false}) => {
      'sessionUid': 'S9',
      'sessionNumber': 'POS-0042',
      'status': status,
      'branchName': 'Arusha',
      'tillName': 'Counter 1',
      'cashierName': 'Farida',
      'openedAt': '2026-11-30T05:00:00Z',
      'closedAt': status == 'OPEN' ? null : '2026-11-30T19:00:00Z',
      'reconciledAt': status == 'RECONCILED' ? '2026-11-30T19:10:00Z' : null,
      'provisional': provisional,
      'zRead': {
        'sessionUid': 'S9',
        'openingFloatAmount': 50000,
        'totalSalesAmount': 118000,
        'cashTenderAmount': 100000,
        'totalPayoutsNetAmount': 0,
        'expectedCashAmount': 150000,
        'countedCashAmount': 150000,
        'varianceAmount': 0,
        'invoiceCount': '2',
        'tenderSubtotals': [
          {'tenderType': 'CASH', 'amount': 100000},
          {'tenderType': 'MOBILE_MONEY', 'amount': 18000},
        ],
        'breakdown': {
          'grossSalesAmount': 120000,
          'discountAmount': 2000,
          'netSalesAmount': 118000,
          'vatAmount': 18000,
          'transactionCount': '2',
          'categories': [],
          'departments': [
            {'name': 'BARISTA', 'amount': 118000, 'count': '2'},
          ],
          'teamMembers': [
            {'name': 'Jenifer', 'amount': 118000, 'count': '2'},
          ],
        },
      },
      'items': [
        {'productCode': 'CAP', 'productName': 'Cappuccino', 'unitName': 'Cup',
          'quantity': 2, 'amount': 16000},
        {'productCode': 'RICE', 'productName': 'A VERY LONG ITEM NAME THAT WILL NOT FIT ON 58MM PAPER',
          'unitName': 'Kg', 'quantity': 1.5, 'amount': 102000},
      ],
      'waiters': [
        {'name': 'Jenifer', 'amount': 118000, 'bills': '2', 'averageBill': 59000,
          'guests': '3', 'complimentary': 0, 'voidedItems': 1},
      ],
      'openBills': {
        'asAt': '2026-11-30T19:00:00Z',
        'count': '1',
        'billedAmount': 51000,
        'bills': [
          {'orderNumber': 'ORD-0009', 'table': 'T4', 'waiter': 'Jenifer',
            'openedAt': '2026-11-30T15:00:00Z', 'state': 'BILLED', 'billedAmount': 51000},
        ],
      },
    };

const _ctx = ReportContext(
  companyName: 'Cafe Tulia',
  branchName: 'Arusha',
  cashierName: 'Farida',
  sessionNumber: 'POS-0042',
  currency: 'TZS',
);

class _StubSessions implements SessionService {
  final List<String> calls = [];
  String? lastTillUid;
  Object? searchError;
  String reportStatus = 'RECONCILED';
  bool hideTakings = false;

  @override
  Future<List<SessionSearchRow>> search({
    required DateTime from,
    required DateTime to,
    String? tillUid,
    String? branchUid,
    int size = 50,
  }) async {
    calls.add('search');
    lastTillUid = tillUid;
    if (searchError != null) throw searchError!;
    return [
      SessionSearchRow.fromJson({
        'uid': 'S9', 'sessionNumber': 'POS-0042', 'status': reportStatus,
        'branchName': 'Arusha', 'tillName': 'Counter 1', 'cashierName': 'Farida',
        'openedAt': '2026-11-30T05:00:00Z', 'closedAt': '2026-11-30T19:00:00Z',
        'salesAmount': hideTakings ? null : 118000, 'salesCount': '2',
      }),
    ];
  }

  @override
  Future<SessionReport> report(String uid) async {
    calls.add('report $uid');
    final json = _reportJson(status: reportStatus, provisional: reportStatus != 'RECONCILED');
    if (hideTakings) {
      json['zRead'] = <String, dynamic>{
        'sessionUid': 'S9', 'openingFloatAmount': 50000, 'totalSalesAmount': null,
        'cashTenderAmount': null, 'expectedCashAmount': null, 'invoiceCount': '2',
        'tenderSubtotals': <Object>[], 'breakdown': null,
      };
      json['items'] = <Object>[];
      json['waiters'] = <Object>[];
    }
    return SessionReport.fromJson(json);
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

class _StubApp extends AppController {
  _StubApp(this._data);
  final AppData _data;
  @override
  AppData build() => _data;
  @override
  Future<void> refreshShift() async {}
}

AppData _app(Set<String> permissions) => AppData(
      phase: AppPhase.register,
      me: Me(
        uid: 'USER1',
        username: 'farida',
        displayName: 'Farida',
        isRoot: false,
        activeCompanyUid: 'CO1',
        activeBranchUid: 'BR1',
        permissions: permissions,
      ),
      shift: PosSession.fromJson({
        'id': '55', 'uid': 'SESS-NOW', 'posTillId': '9', 'cashierId': '7',
        'sessionNumber': 'POS-0099', 'status': 'OPEN',
        'openedAt': '2026-12-02T05:00:00Z', 'openingFloatAmount': '0',
      }),
    );

Future<void> _openDrawer(WidgetTester tester, AppData app, _StubSessions sessions) async {
  tester.view.physicalSize = const Size(1200, 1000);
  tester.view.devicePixelRatio = 1.0;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(ProviderScope(
    overrides: [
      appControllerProvider.overrideWith(() => _StubApp(app)),
      sessionServiceProvider.overrideWithValue(sessions),
    ],
    child: MaterialApp(
      home: Consumer(
        builder: (context, ref, _) => Scaffold(
          body: Builder(
            builder: (inner) => TextButton(
              onPressed: () => openSessionMenu(inner, ref),
              child: const Text('open the drawer'),
            ),
          ),
        ),
      ),
    ),
  ));
  await tester.tap(find.text('open the drawer'));
  await tester.pumpAndSettle();
}

void main() {
  group('SessionReport model', () {
    test('parses the report, with long counts sent as text', () {
      final r = SessionReport.fromJson(_reportJson());
      expect(r.sessionNumber, 'POS-0042');
      expect(r.status, PosSessionStatus.reconciled);
      expect(r.provisional, isFalse);
      expect(r.zRead.invoiceCount, 2);
      expect(r.zRead.breakdown!.transactions, 2);
      expect(r.waiters.single.bills, 2);
      expect(r.waiters.single.guests, 3);
      expect(r.items, hasLength(2));
      expect(r.itemsTotal, 118000);
      expect(r.openBills.single.billed, isTrue);
      expect(r.openBills.single.billedAmount, 51000);
    });
  });

  group('Items sold print', () {
    for (final width in [32, 48]) {
      test('fits $width columns, one line per item, total = net sales', () {
        final r = SessionReport.fromJson(_reportJson());
        final text = buildItemsSoldText(
            report: r, ctx: _ctx, width: width, now: DateTime(2026, 12, 2, 9));
        final lines = text.split('\n');
        expect(lines.every((l) => l.length <= width), isTrue);
        expect(text, contains('ITEMS SOLD'));
        expect(text, contains('SESSION REPORT'));
        expect(text, contains('POS-0042'));
        expect(text, contains('Counter 1'));
        expect(lines.any((l) => l.startsWith('2 Cup x Cappuccino') && l.endsWith('16,000.00')),
            isTrue);
        // A long name is cut; the amount never is.
        expect(lines.any((l) => l.startsWith('1.5 Kg x A VERY') && l.endsWith('102,000.00')),
            isTrue);
        expect(lines.any((l) => l.startsWith('TOTAL TZS') && l.endsWith('118,000.00')), isTrue);
        expect(text, contains('NOT A FISCAL RECEIPT'));
      });
    }

    test('a session not yet reconciled prints PROVISIONAL', () {
      final r = SessionReport.fromJson(_reportJson(status: 'CLOSED', provisional: true));
      final text = buildItemsSoldText(report: r, ctx: _ctx, width: 32);
      expect(text, contains('PROVISIONAL'));
    });

    test('quantities print as counted', () {
      expect(formatQty(2), '2');
      expect(formatQty(1.5), '1.5');
      expect(formatQty(0.125), '0.125');
    });
  });

  test("a past session's Z-read copy names THAT session and is stamped REPRINT", () {
    final r = SessionReport.fromJson(_reportJson());
    final text = buildZReadText(z: r.zRead, ctx: _ctx, width: 32, reprint: true);
    expect(text, contains('POS-0042'));
    expect(text, contains('Farida'));
    expect(text, contains('REPRINT'));
  });

  group('Session reports in the drawer', () {
    testWidgets('offered only with POS.SESSION.VIEW', (tester) async {
      await _openDrawer(tester, _app({Perms.saleCreate}), _StubSessions());
      expect(find.text('Session reports'), findsNothing);
    });

    testWidgets('lists the sessions and opens a report with its prints', (tester) async {
      final sessions = _StubSessions();
      await _openDrawer(tester, _app({Perms.sessionView, Perms.saleCreate}), sessions);
      await tester.tap(find.text('Session reports'));
      await tester.pumpAndSettle();

      // No till known on this device: the branch's sessions.
      expect(sessions.calls, contains('search'));
      expect(sessions.lastTillUid, isNull);
      expect(find.textContaining('POS-0042'), findsOneWidget);

      await tester.tap(find.textContaining('POS-0042'));
      await tester.pumpAndSettle();
      expect(sessions.calls, contains('report S9'));
      expect(find.text('Session POS-0042'), findsOneWidget);
      expect(find.text('Waiters'), findsOneWidget);
      expect(find.textContaining('Jenifer  (2 bills, 3 guests, 1 voided)'), findsOneWidget);
      expect(find.textContaining('2 items'), findsOneWidget);
      expect(find.text('Bills still open at close'), findsOneWidget);
      expect(find.text('Z-read copy'), findsOneWidget);
    });

    testWidgets('a session not yet reconciled is provisional, with no Z-read copy', (tester) async {
      final sessions = _StubSessions()..reportStatus = 'CLOSED';
      await _openDrawer(tester, _app({Perms.sessionView}), sessions);
      await tester.tap(find.text('Session reports'));
      await tester.pumpAndSettle();
      await tester.tap(find.textContaining('POS-0042'));
      await tester.pumpAndSettle();
      expect(find.textContaining('Provisional'), findsOneWidget);
      expect(find.text('Z-read copy'), findsNothing);
    });

    testWidgets('withheld takings are said to be hidden, never shown as zero (P7)', (tester) async {
      final sessions = _StubSessions()
        ..reportStatus = 'CLOSED'
        ..hideTakings = true;
      await _openDrawer(tester, _app({Perms.sessionView}), sessions);
      await tester.tap(find.text('Session reports'));
      await tester.pumpAndSettle();
      expect(find.text('-'), findsOneWidget);
      await tester.tap(find.textContaining('POS-0042'));
      await tester.pumpAndSettle();
      expect(find.textContaining('totals are hidden'), findsOneWidget);
      expect(find.textContaining('2 paid sales'), findsOneWidget);
      expect(find.text('Items sold'), findsNothing);
      expect(find.text('Net sales'), findsNothing);
    });

    testWidgets('an older server says it has no session reports yet', (tester) async {
      final sessions = _StubSessions()
        ..searchError = ApiException(statusCode: 404, message: 'Not found');
      await _openDrawer(tester, _app({Perms.sessionView}), sessions);
      await tester.tap(find.text('Session reports'));
      await tester.pumpAndSettle();
      expect(find.textContaining('does not have session reports yet'), findsOneWidget);
    });
  });
}
