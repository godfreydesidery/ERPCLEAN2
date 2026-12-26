// Find IMEI (ERP ADR-0078, #488): who bought this phone, and is it under
// warranty? Runs against a small fake ERP.
import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:orbix_hq/app/app_scope.dart';
import 'package:orbix_hq/app/theme.dart';
import 'package:orbix_hq/core/session.dart';
import 'package:orbix_hq/features/find_serial_screen.dart';

const _sold = {
  'serialNumber': 'ABC1', 'productUid': 'P1', 'productId': '1', 'productCode': 'PHN',
  'productName': 'Phone X', 'status': 'SOLD', 'branchName': 'Main', 'locationName': null,
  'receiptNumber': 'GRN-7', 'receivedOn': '2026-01-05', 'supplierName': 'A supplier',
  'unitCost': 500000, 'costCurrency': 'TZS',
  'sales': [
    {
      'documentType': 'INVOICE', 'documentUid': 'I2', 'documentNumber': 'INV-2',
      'soldOn': '2026-06-01', 'branchName': 'Main', 'customerName': 'A customer',
      'warrantyMonths': 12, 'warrantyUntil': '2099-06-01',
      'releasedReason': null, 'releasedOn': null,
    },
    {
      'documentType': 'INVOICE', 'documentUid': 'I1', 'documentNumber': 'INV-1',
      'soldOn': '2026-02-01', 'branchName': 'Main', 'customerName': null,
      'warrantyMonths': 12, 'warrantyUntil': '2099-02-01',
      'releasedReason': 'RETURN', 'releasedOn': '2026-02-09',
    },
  ],
  'draft': null,
};

Future<HttpServer> _erp(List<String> permissions) async {
  final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
  server.listen((req) async {
    final Object data = switch (req.uri.path.replaceFirst('/api/v1', '')) {
      '/auth/me' => {
        'uid': 'U1', 'username': 'owner', 'isRoot': false,
        'activeCompanyUid': 'C1', 'permissions': permissions,
      },
      '/auth/my-branches' => [
        {'branchUid': 'B1', 'branchName': 'Main', 'companyUid': 'C1', 'isDefault': true},
      ],
      '/branches/uid/B1' => {'id': '5', 'companyId': '1'},
      '/stock-serials/search' =>
        req.uri.queryParameters['serialNumber'] == 'ABC1' ? [_sold] : <Object>[],
      _ => <Object>[],
    };
    req.response.headers.contentType = ContentType.json;
    req.response.write(jsonEncode({'data': data, 'errors': []}));
    await req.response.close();
  });
  return server;
}

void main() {
  setUp(() {
    TestWidgetsFlutterBinding.ensureInitialized();
    HttpOverrides.global = null;
  });

  Future<void> open(WidgetTester tester, List<String> permissions,
      Future<void> Function(Future<void> Function(Finder) until) body) async {
    tester.view.physicalSize = const Size(360, 1200);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.reset);
    await tester.runAsync(() async {
      final server = await _erp(permissions);
      addTearDown(() => server.close(force: true));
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
      await tester.pumpWidget(AppScope(
        session: session,
        child: MaterialApp(theme: buildHqTheme(), home: const FindSerialScreen()),
      ));
      await body((f) async {
        for (var i = 0; i < 60 && f.evaluate().isEmpty; i++) {
          await Future<void>.delayed(const Duration(milliseconds: 50));
          await tester.pump(const Duration(milliseconds: 100));
        }
        expect(f, findsWidgets);
      });
    });
    expect(tester.takeException(), isNull);
  }

  testWidgets('shows the buyer, the warranty and an earlier return', (tester) async {
    await open(tester, ['STOCK.VIEW'], (until) async {
      await tester.enterText(find.byType(TextField), ' abc1 ');
      await tester.tap(find.text('Find'));
      await until(find.text('Phone X'));
      expect(find.text('Sold to A customer'), findsOneWidget);
      expect(find.text('Under warranty until 01/06/2099'), findsOneWidget);
      expect(find.text('Sold to a walk-in customer'), findsOneWidget);
      expect(find.text('Returned 09/02/2026'), findsOneWidget);
      expect(find.textContaining('GRN-7'), findsOneWidget);
    });
  });

  testWidgets('says so when the number is not on file', (tester) async {
    await open(tester, ['STOCK.VIEW'], (until) async {
      await tester.enterText(find.byType(TextField), 'NOPE');
      await tester.tap(find.text('Find'));
      await until(find.textContaining('No unit with this number'));
    });
  });

  testWidgets('needs permission to see stock', (tester) async {
    await open(tester, ['SALES.VIEW'], (until) async {
      expect(find.byType(TextField), findsNothing);
      expect(find.byType(FindSerialScreen), findsOneWidget);
    });
  });

  test('the warranty covers its last day', () {
    expect(warrantyText('2026-12-26', DateTime(2026, 12, 26, 18)).text,
        'Under warranty until 26/12/2026');
    expect(warrantyText('2026-12-25', DateTime(2026, 12, 26)).text,
        'Warranty ended 25/12/2026');
    expect(warrantyText(null, DateTime(2026, 12, 26)).text, 'No warranty');
  });
}
