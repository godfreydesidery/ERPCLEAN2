// A tracked item is adjusted unit by unit, which only the web asks for. The app
// must say so at once instead of letting the server refuse at the end.
import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:orbix_hq/app/app_scope.dart';
import 'package:orbix_hq/app/theme.dart';
import 'package:orbix_hq/core/session.dart';
import 'package:orbix_hq/features/stock_adjustment_screen.dart';

Future<HttpServer> _fakeErp() async {
  final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
  server.listen((req) async {
    final Object data = switch (req.uri.path.replaceFirst('/api/v1', '')) {
      '/auth/me' => {
        'uid': 'U1',
        'username': 'owner',
        'isRoot': false,
        'activeCompanyUid': 'C1',
        'permissions': ['STOCK.ADJUST', 'STOCK.VIEW'],
      },
      '/auth/my-branches' => [
        {
          'branchUid': 'B1',
          'branchName': 'Main',
          'companyUid': 'C1',
          'isDefault': true,
        },
      ],
      '/branches/uid/B1' => {'id': '5', 'companyId': '1'},
      '/products' => [
        {
          'uid': 'P1',
          'code': 'PHN',
          'name': 'Phone X',
          'baseUnitCode': 'PCS',
          'baseUnitUid': 'U-PCS',
          'serialTracked': true,
        },
        {
          'uid': 'P2',
          'code': 'SUG',
          'name': 'Sugar',
          'baseUnitCode': 'KG',
          'baseUnitUid': 'U-KG',
        },
      ],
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
    // The binding answers every request with 400; this test runs its own server.
    HttpOverrides.global = null;
  });

  testWidgets('a tracked item is sent to the web; another is adjusted here', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(360, 1400);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.reset);

    // Real socket I/O, so everything runs in the real zone.
    await tester.runAsync(() async {
      final server = await _fakeErp();
      addTearDown(() => server.close(force: true));
      SharedPreferences.setMockInitialValues(<String, Object>{
        'hq.base_host': 'http://127.0.0.1:${server.port}',
        'hq.access_token': 'access-1',
        'hq.access_expires': DateTime.now()
            .toUtc()
            .add(const Duration(minutes: 10))
            .toIso8601String(),
        'hq.refresh_token': 'refresh-1',
        'hq.auth_user': jsonEncode({'uid': 'U1', 'username': 'owner'}),
      });
      final session = await Session.create();
      expect(await session.restore(), isTrue);
      await tester.pumpWidget(
        AppScope(
          session: session,
          child: MaterialApp(
            theme: buildHqTheme(),
            home: const StockAdjustmentScreen(),
          ),
        ),
      );

      Future<void> until(Finder f) async {
        for (var i = 0; i < 60 && f.evaluate().isEmpty; i++) {
          await Future<void>.delayed(const Duration(milliseconds: 50));
          await tester.pump(const Duration(milliseconds: 400));
        }
        expect(f, findsWidgets);
      }

      Future<void> choose(String current, String name) async {
        await tester.tap(find.text(current).first);
        await tester.pump();
        await until(find.widgetWithText(ListTile, name));
        await tester.pump(const Duration(milliseconds: 400));
        await tester.tap(find.widgetWithText(ListTile, name));
        await tester.pump();
      }

      await choose('Tap to choose an item', 'Phone X');
      await until(find.textContaining('Do this one on the web'));
      expect(find.text('Adjust by'), findsNothing);
      expect(
        tester
            .widget<FilledButton>(
              find.widgetWithText(FilledButton, 'Post adjustment'),
            )
            .onPressed,
        isNull,
      );

      await tester.pump(const Duration(seconds: 1));
      await choose('Phone X', 'Sugar');
      await until(find.text('Adjust by'));
      expect(find.textContaining('Do this one on the web'), findsNothing);
    });
    expect(tester.takeException(), isNull);
  });
}
