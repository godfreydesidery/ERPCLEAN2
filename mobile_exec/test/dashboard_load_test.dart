// The dashboard no longer pages through every stock-on-hand line (HQ-G16):
// it reads a capped number of pages and says when it stopped at the cap, and
// low stock comes from the one-call reorder report, which also answers for
// every branch at once.
import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:orbix_hq/app/app_scope.dart';
import 'package:orbix_hq/app/theme.dart';
import 'package:orbix_hq/core/session.dart';
import 'package:orbix_hq/features/dashboard_screen.dart';
import 'package:orbix_hq/services/stock_service.dart';

/// A tiny stand-in for the ERP: enough to restore a session and serve stock.
Future<(HttpServer, List<Uri>)> _fakeErp({
  required int onHandLines,
  List<String> permissions = const ['STOCK.VIEW'],
}) async {
  final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
  final seen = <Uri>[];
  server.listen((req) async {
    seen.add(req.uri);
    final path = req.uri.path.replaceFirst('/api/v1', '');
    Object? data;
    Object? meta;
    var status = 200;
    switch (path) {
      case '/auth/me':
        data = {
          'uid': 'U1',
          'username': 'owner',
          'isRoot': false,
          'activeCompanyUid': 'C1',
          'permissions': permissions,
        };
      case '/auth/my-branches':
        data = [
          {'branchUid': 'B1', 'branchName': 'Mbezi', 'companyUid': 'C1', 'isDefault': true},
          {'branchUid': 'B2', 'branchName': 'Kariakoo', 'companyUid': 'C1', 'isDefault': false},
        ];
      case '/branches/uid/B1':
        data = {'id': '5', 'companyId': '1'};
      case '/stock/on-hand':
        final page = int.parse(req.uri.queryParameters['page'] ?? '0');
        final size = int.parse(req.uri.queryParameters['size'] ?? '200');
        final from = page * size;
        final n = (onHandLines - from).clamp(0, size);
        data = [
          for (var i = 0; i < n; i++)
            {'uid': 'S${from + i}', 'productCode': 'P${from + i}', 'quantity': 1},
        ];
      case '/reports/reorder':
        data = {
          'costVisible': false,
          'currency': 'TZS',
          'rows': [
            {'productCode': 'MILK', 'productName': 'Milk', 'branchName': 'Kariakoo', 'onHand': 2, 'reorderLevel': 10, 'shortfall': 8, 'suggestedOrderQty': 8},
          ],
        };
      case '/reports/sales':
        data = {
          'currency': 'TZS',
          'costVisible': true,
          'rows': [
            {'productCode': 'A', 'productName': 'A', 'qtySold': 3, 'amount': 30000, 'margin': 9000, 'vat': 4576},
            {'productCode': 'B', 'productName': 'B', 'qtySold': 1, 'amount': 5000, 'margin': null, 'vat': 763},
          ],
        };
      case '/stock/reports/stock-value':
        data = {
          'rows': [
            {'productCode': 'A', 'productName': 'A', 'quantityOnHand': 5, 'costValue': 5000, 'saleValue': 7000},
            {'productCode': 'NEG', 'productName': 'Sugar 1kg', 'quantityOnHand': -3, 'costValue': 0, 'saleValue': null},
          ],
        };
      case '/approvals/requests/inbox':
        data = [];
        meta = {'page': 0, 'size': 1, 'totalElements': 4, 'totalPages': 4, 'hasNext': true};
      case '/notifications/unread-count':
        data = {'count': 7};
      default:
        status = 404;
        data = null;
    }
    req.response.statusCode = status;
    req.response.headers.contentType = ContentType.json;
    req.response.write(jsonEncode({
      'data': data,
      'errors': status == 200 ? [] : ['Not found'],
      'meta': ?meta,
    }));
    await req.response.close();
  });
  return (server, seen);
}

Future<Session> _signedIn(HttpServer server) async {
  SharedPreferences.setMockInitialValues(<String, Object>{
    'hq.base_host': 'http://127.0.0.1:${server.port}',
    'hq.access_token': 'access-1',
    'hq.access_expires':
        DateTime.now().toUtc().add(const Duration(minutes: 10)).toIso8601String(),
    'hq.refresh_token': 'refresh-1',
    'hq.auth_user': jsonEncode({'uid': 'U1', 'username': 'owner'}),
  });
  final session = await Session.create();
  expect(await session.restore(), isTrue);
  return session;
}

void main() {
  // The widget binding answers every HTTP call with 400 once it is up; these
  // tests talk to the local stand-in above for real.
  setUp(() => HttpOverrides.global = null);

  test('a capped read says it stopped at the cap', () async {
    final (server, _) = await _fakeErp(onHandLines: 1000);
    addTearDown(() => server.close(force: true));
    final session = await _signedIn(server);

    final read = await StockService(session).onHandCapped(maxPages: 2);
    expect(read.rows, hasLength(400));
    expect(read.truncated, isTrue);
  });

  test('a short shelf is read whole, not marked partial', () async {
    final (server, _) = await _fakeErp(onHandLines: 250);
    addTearDown(() => server.close(force: true));
    final session = await _signedIn(server);

    final read = await StockService(session).onHandCapped(maxPages: 5);
    expect(read.rows, hasLength(250));
    expect(read.truncated, isFalse);
  });

  test('the reorder report answers for all branches in one call', () async {
    final (server, seen) = await _fakeErp(onHandLines: 0);
    addTearDown(() => server.close(force: true));
    final session = await _signedIn(server);
    await session.showAllBranches('C1');

    final report = await StockService(session).reorder();
    expect(report.rows.single.branchName, 'Kariakoo');
    final call = seen.lastWhere((u) => u.path.endsWith('/reports/reorder'));
    expect(call.queryParameters.containsKey('branchUid'), isFalse,
        reason: 'no branch = every branch the user may read');
  });

  testWidgets('the dashboard loads everything in one pass, all branches',
      (tester) async {
    tester.view.physicalSize = const Size(360, 1600);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.reset);

    late List<Uri> seen;
    late Session session;
    await tester.runAsync(() async {
      final (server, s) = await _fakeErp(onHandLines: 0, permissions: [
        'STOCK.VIEW',
        'SALES.INVOICE.VIEW',
        'INVENTORY.VALUATION.VIEW',
        'BI.FINANCE.VIEW',
        'APPROVALS.DECIDE',
        'NOTIFICATION.VIEW',
      ]);
      addTearDown(() => server.close(force: true));
      seen = s;
      session = await _signedIn(server);
      await session.showAllBranches('C1');
    });

    // The load runs real socket I/O, so the page is mounted and pumped in
    // the real zone rather than flutter_test's fake one.
    await tester.runAsync(() async {
      await tester.pumpWidget(AppScope(
        session: session,
        child: MaterialApp(
          theme: buildHqTheme(),
          home: DashboardScreen(onNavigate: (_) {}),
        ),
      ));
      for (var i = 0;
          i < 60 && find.text('Gross margin today').evaluate().isEmpty;
          i++) {
        await Future<void>.delayed(const Duration(milliseconds: 50));
        await tester.pump();
      }
    });
    await tester.pump();

    expect(tester.takeException(), isNull);
    expect(find.text('Gross margin today'), findsOneWidget);
    expect(find.textContaining('Partial'), findsOneWidget);
    expect(find.text('4 waiting for your decision'), findsOneWidget);
    expect(find.text('Sales by branch'), findsOneWidget);
    // Low stock in the all-branches view: the reorder line names its branch,
    // and the negative product comes from the valuation.
    expect(find.text('Milk'), findsOneWidget);
    expect(find.text('Sugar 1kg'), findsOneWidget);
    expect(find.textContaining('Kariakoo'), findsWidgets);
    expect(find.textContaining('Loaded'), findsOneWidget);
    // No stock-on-hand paging when valuation can count the items.
    expect(seen.where((u) => u.path.endsWith('/stock/on-hand')), isEmpty);
  });
}
