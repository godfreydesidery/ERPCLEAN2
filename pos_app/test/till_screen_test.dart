import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/features/register/register_screen.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/context.dart';
import 'package:pos_app/services/catalog_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/providers.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'support/offline_fixtures.dart';

/// The whole till screen: its top bar, and what a closed shift leaves of it
/// (issue #563).
void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  Future<OfflineFixture> show(WidgetTester t, Size size, {AppData? app}) async {
    final f = OfflineFixture(reachable: true, app: app ?? registerApp(), extra: [
      catalogServiceProvider.overrideWithValue(_NoCatalog()),
    ]);
    addTearDown(f.dispose);
    t.view.physicalSize = size;
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    await t.pumpWidget(UncontrolledProviderScope(
        container: f.container,
        child: const MaterialApp(
            supportedLocales: AppLocalizations.supportedLocales,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            home: RegisterScreen())));
    await t.pump(const Duration(milliseconds: 100));
    await t.pump(const Duration(milliseconds: 100));
    return f;
  }

  Future<void> close(WidgetTester t) async {
    await t.pumpWidget(const SizedBox());
    await t.pump(const Duration(seconds: 5));
  }

  for (final width in [1024.0, 1093.0, 1366.0]) {
    testWidgets('the kind of till is readable at ${width.round()}', (t) async {
      final f = await show(t, Size(width, 529));
      final label = find.textContaining('Supermarket');
      expect(label, findsOneWidget);
      final drawn = t.getSize(label).height;
      final onScreen = t.getRect(label).height;
      expect(onScreen, greaterThan(drawn * .8), reason: 'drawn at $drawn, shown at $onScreen');
      // The menu button keeps the right edge.
      expect(t.getRect(find.byIcon(Icons.menu)).right, greaterThan(width - 80));
      if (width < 1200) {
        await t.tap(label);
        await t.pump();
        await t.pump(const Duration(milliseconds: 400));
        await t.tap(find.textContaining('Pharmacy'));
        await t.pump();
        await t.pump(const Duration(milliseconds: 400));
        expect(f.container.read(appControllerProvider).mode.name, 'pharmacy');
      }
      expect(t.takeException(), isNull);
      await close(t);
    });
  }
}

class _NoCatalog implements CatalogService {
  @override
  Future<List<String>> listCategories(String companyId) async => const [];
  @override
  Future<Map<String, StockLevel>> stockByProduct({String? q, int page = 0, int size = 200}) async =>
      const {};
  @override
  dynamic noSuchMethod(Invocation i) => throw UnimplementedError(i.memberName.toString());
}
