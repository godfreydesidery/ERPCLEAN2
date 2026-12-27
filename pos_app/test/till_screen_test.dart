import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/features/register/register_screen.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/pos.dart';
import 'package:pos_app/services/catalog_service.dart';
import 'package:pos_app/services/session_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/parked_sale_store.dart';
import 'package:pos_app/state/providers.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'support/offline_fixtures.dart';

/// The whole till screen: its top bar, and what a closed shift leaves of it
/// (issue #563).
void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  Future<OfflineFixture> show(WidgetTester t, Size size,
      {AppData? app, String lang = 'en', _Sessions? sessions}) async {
    final f = OfflineFixture(reachable: true, app: app ?? registerApp(), extra: [
      catalogServiceProvider.overrideWithValue(_NoCatalog()),
      if (sessions != null) sessionServiceProvider.overrideWithValue(sessions),
    ]);
    addTearDown(f.dispose);
    t.view.physicalSize = size;
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    await t.pumpWidget(UncontrolledProviderScope(
        container: f.container,
        child: MaterialApp(
            locale: Locale(lang),
            supportedLocales: AppLocalizations.supportedLocales,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            home: const RegisterScreen())));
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
        await t.tap(find.textContaining('Pharmacy'), warnIfMissed: false);
        await t.pump();
        await t.pump(const Duration(milliseconds: 400));
        expect(f.container.read(appControllerProvider).mode.name, 'pharmacy');
      }
      expect(t.takeException(), isNull);
      await close(t);
    });
  }

  for (final size in const [Size(1024, 529), Size(360, 640)]) {
    testWidgets('a held sale with a large amount keeps a readable name at $size', (t) async {
      final f = await show(t, size);
      final cart = f.container.read(cartProvider.notifier)..addProduct(sugar, piece);
      cart.setLinePrice(f.container.read(cartProvider).selectedId!, 123456789);
      await f.container.read(parkedSaleStoreProvider).park(ParkedSale.fromCart(
          f.container.read(cartProvider),
          id: 'H1',
          sessionUid: 'SESS1',
          now: DateTime.now()));
      cart.clearLines();
      await t.pump();
      final recall = find.textContaining('Recall');
      await t.ensureVisible(recall.first);
      await t.tap(recall.first);
      await t.pumpAndSettle();
      final name = find.descendant(of: find.byType(AlertDialog), matching: find.text(sugar.name));
      expect(name, findsOneWidget);
      expect(t.getSize(name).height, lessThan(60), reason: 'not one letter a line');
      expect(find.descendant(of: find.byType(AlertDialog), matching: find.textContaining('123,456,789')),
          findsOneWidget);
      expect(t.takeException(), isNull);
      await close(t);
    });
  }

  Future<void> settle(WidgetTester t) async {
    for (var i = 0; i < 4; i++) {
      await t.pump(const Duration(milliseconds: 200));
    }
    expect(t.takeException(), isNull);
  }

  AppData over(String status, {BusinessMode mode = BusinessMode.supermarket}) =>
      registerApp(also: {'POS.SESSION.RECONCILE'})
          .copyWith(shift: _session(status), mode: mode);

  group('a closed shift (T9)', () {
    for (final mode in BusinessMode.values) {
      testWidgets('leaves nothing to sell on: ${mode.name}', (t) async {
        final f = await show(t, const Size(1024, 529), app: over('CLOSED', mode: mode));
        expect(find.byType(TextField).hitTestable(), findsNothing);
        expect(find.text('Shift closed'), findsOneWidget);
        expect(f.container.read(cartProvider).isEmpty, isTrue);
        // The manager still gets to the menu, and reconciling is right there.
        await t.tap(find.text('Session menu'));
        await settle(t);
        expect(find.text('Reconcile (Z-read)').hitTestable(), findsOneWidget);
        await close(t);
      });
    }

    testWidgets('names the sales that were not paid', (t) async {
      final f = await show(t, const Size(1024, 529));
      final cart = f.container.read(cartProvider.notifier)..addProduct(sugar, piece, quantity: 3);
      await f.container.read(parkedSaleStoreProvider).park(ParkedSale.fromCart(
          f.container.read(cartProvider),
          id: 'H1',
          sessionUid: 'SESS1',
          now: DateTime.now()));
      cart.addProduct(sugar, piece);
      f.container.read(appControllerProvider.notifier).updateShift(_session('CLOSED'));
      await settle(t);
      expect(find.text('4 × ${sugar.name}'), findsOneWidget);
      expect(find.text('On hold: ${sugar.name}'), findsOneWidget);
      expect(f.container.read(cartProvider).lines, hasLength(1), reason: 'the basket is kept');
      await close(t);
    });

    testWidgets('once reconciled leads to a new shift', (t) async {
      final f = await show(t, const Size(1024, 529), app: over('RECONCILED'));
      await t.tap(find.text('Open a new shift'));
      await t.pump();
      expect(f.container.read(appControllerProvider).phase, AppPhase.openShift);
      await close(t);
    });

    testWidgets('an open shift is not covered', (t) async {
      await show(t, const Size(1024, 529));
      expect(find.text('Shift closed'), findsNothing);
      expect(find.byType(TextField).hitTestable(), findsWidgets);
      await close(t);
    });

    testWidgets('a waiter works without a shift', (t) async {
      await show(t, const Size(1024, 529),
          app: registerApp().copyWith(clearShift: true, mode: BusinessMode.restaurant));
      expect(find.text('Shift closed'), findsNothing);
      await close(t);
    });

    testWidgets('closing with a basket on the screen is asked first', (t) async {
      final f = await show(t, const Size(1024, 529), sessions: _Sessions('OPEN'));
      f.container.read(cartProvider.notifier).addProduct(sugar, piece);
      await settle(t);
      await t.tap(find.byIcon(Icons.menu));
      await settle(t);
      await t.tap(find.text('Close session'));
      await settle(t);
      expect(find.text('Sales not finished'), findsOneWidget);
      expect(find.textContaining('has 1 line and is not paid'), findsOneWidget);
      await t.tap(find.text('Back'));
      await settle(t);
      expect(find.byType(AlertDialog), findsNothing);
      expect(f.container.read(cartProvider).lines, hasLength(1));
      await close(t);
    });
  });

  group('the session menu', () {
    for (final (lang, end, status) in [
      ('en', 'Close session', 'Open'),
      ('sw', 'Funga zamu', 'Wazi'),
    ]) {
      testWidgets('keeps the end of the shift in sight, $lang (T13)', (t) async {
        await show(t, const Size(1024, 529),
            lang: lang,
            app: registerApp(also: {'POS.SESSION.VIEW', 'SALES.INVOICE.VIEW', 'EXPENSE.RECORD'}));
        await t.tap(find.byIcon(Icons.menu));
        await settle(t);
        expect(find.text(end).hitTestable(), findsOneWidget);
        expect(find.byIcon(Icons.logout).hitTestable(), findsOneWidget);
        expect(t.widget<Scrollbar>(find.byType(Scrollbar).last).thumbVisibility, isTrue);
        // T23: the status in the till's language.
        expect(find.text(status), findsOneWidget);
        expect(find.text('OPEN'), findsNothing);
        await close(t);
      });
    }

    testWidgets('shows how the shift stands now (T23)', (t) async {
      final f = await show(t, const Size(1024, 529), sessions: _Sessions('CLOSED'));
      await t.tap(find.byIcon(Icons.menu));
      await settle(t);
      expect(find.text('Closed'), findsOneWidget);
      expect(f.container.read(appControllerProvider).shift!.status, PosSessionStatus.closed);
      await close(t);
    });
  });
}

PosSession _session(String status) => PosSession.fromJson({
      'id': '55', 'uid': 'SESS1', 'posTillId': '9', 'cashierId': '7',
      'sessionNumber': 'PS-1', 'status': status, 'openingFloatAmount': '20000.00',
    });

class _Sessions implements SessionService {
  _Sessions(this.status);
  final String status;
  @override
  Future<PosSession> getByUid(String uid) async => _session(status);
  @override
  dynamic noSuchMethod(Invocation i) => throw UnimplementedError(i.memberName.toString());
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
