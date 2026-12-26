// The reasons on offer follow what the server lets this user do, and which way
// the stock moves; an older server without the list keeps every reason.
import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:orbix_hq/app/app_scope.dart';
import 'package:orbix_hq/app/theme.dart';
import 'package:orbix_hq/core/session.dart';
import 'package:orbix_hq/features/stock_adjustment_screen.dart';
import 'package:orbix_hq/widgets/kit.dart';

Future<HttpServer> _fakeErp({required bool hasReasons}) async {
  final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
  server.listen((req) async {
    if (!hasReasons && req.uri.path.endsWith('/stock/adjustments/reasons')) {
      req.response.statusCode = 404;
      await req.response.close();
      return;
    }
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
      '/stock/adjustments/reasons' => [
        {
          'code': 'COUNT_CORRECTION',
          'allowIncrease': true,
          'allowDecrease': true,
        },
        {'code': 'DAMAGE', 'allowIncrease': true, 'allowDecrease': false},
        {
          'code': 'OPENING_STOCK',
          'allowIncrease': true,
          'allowDecrease': false,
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

  for (final hasReasons in [true, false]) {
    testWidgets('reasons follow the direction; list from server: $hasReasons', (
      tester,
    ) async {
      tester.view.physicalSize = const Size(360, 1400);
      tester.view.devicePixelRatio = 1.0;
      addTearDown(tester.view.reset);

      // Real socket I/O, so everything runs in the real zone.
      await tester.runAsync(() async {
        final server = await _fakeErp(hasReasons: hasReasons);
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

        List<String> offered() =>
            tester.widget<HqDropdown>(find.byType(HqDropdown)).items;

        await choose('Tap to choose an item', 'Sugar');
        await until(find.text('Adjust by'));
        expect(offered(), hasLength(hasReasons ? 3 : 7));

        tester.widget<HqDropdown>(find.byType(HqDropdown)).onChanged('Damaged');
        await tester.pump();
        expect(
          tester.widget<HqDropdown>(find.byType(HqDropdown)).value,
          'Damaged',
        );

        await tester.tap(find.text('-1'));
        await tester.pump();
        if (hasReasons) {
          expect(offered(), ['Stock count correction']);
          expect(
            tester.widget<HqDropdown>(find.byType(HqDropdown)).value,
            isNull,
            reason: 'a reason that no longer fits is dropped',
          );
          expect(find.textContaining('then Stock Write-offs'), findsOneWidget);
        } else {
          expect(offered(), hasLength(7));
          expect(find.textContaining('then Stock Write-offs'), findsNothing);
        }
      });
      expect(tester.takeException(), isNull);
    });
  }
}
