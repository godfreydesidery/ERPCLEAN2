// G-33: the lock covers every open page, takes the PIN, and the PIN and
// password screens fit a small phone.
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:orbix_hq/app/app_scope.dart';
import 'package:orbix_hq/app/theme.dart';
import 'package:orbix_hq/core/lock/app_lock.dart';
import 'package:orbix_hq/core/lock/biometrics.dart';
import 'package:orbix_hq/core/session.dart';
import 'package:orbix_hq/core/storage/secure_store.dart';
import 'package:orbix_hq/core/storage/vault.dart';
import 'package:orbix_hq/features/lock/lock_gate.dart';
import 'package:orbix_hq/features/lock/lock_screen.dart';
import 'package:orbix_hq/features/lock/pin_setup_screen.dart';

Future<Session> _session() async {
  SharedPreferences.setMockInitialValues(<String, Object>{});
  final store = SecureStore(vault: MemoryVault());
  return Session.create(
    store: store,
    lock: AppLock(store: store, biometrics: const NoBiometrics()),
  );
}

Future<void> _tapPin(WidgetTester tester, String pin) async {
  for (final d in pin.split('')) {
    await tester.tap(find.text(d).last);
    await tester.pump();
  }
  await tester.tap(find.text('OK'));
}

void main() {
  testWidgets('the lock covers a page that was open, and the PIN opens it',
      (tester) async {
    tester.view.physicalSize = const Size(360, 640);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.reset);

    late Session session;
    await tester.runAsync(() async {
      session = await _session();
      await session.lock.attach('U1', restored: false);
      await session.lock.setPin('2580');
    });
    final nav = GlobalKey<NavigatorState>();
    await tester.pumpWidget(AppScope(
      session: session,
      child: MaterialApp(
        theme: buildHqTheme(),
        navigatorKey: nav,
        builder: (context, child) =>
            LockGate(session: session, navigatorKey: nav, child: child!),
        home: const Scaffold(body: Text('Home')),
      ),
    ));
    nav.currentState!.push(MaterialPageRoute<void>(
        builder: (_) => const Scaffold(body: Text('Secret figures'))));
    await tester.pumpAndSettle();
    expect(find.text('Secret figures'), findsOneWidget);

    session.lock.lock();
    await tester.pumpAndSettle();
    expect(find.text('Enter your PIN'), findsOneWidget);
    expect(find.text('Secret figures'), findsNothing,
        reason: 'hidden while locked');

    await tester.runAsync(() async => _tapPin(tester, '1357'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Wrong PIN'), findsOneWidget);

    await tester.runAsync(() async => _tapPin(tester, '2580'));
    await tester.pumpAndSettle();
    expect(find.text('Enter your PIN'), findsNothing);
    expect(find.text('Secret figures'), findsOneWidget);

    session.lock.enableTimers(false);
  });

  for (final size in const [Size(360, 640), Size(412, 915)]) {
    testWidgets('lock and PIN screens render clean at $size', (tester) async {
      tester.view.physicalSize = size;
      tester.view.devicePixelRatio = 1.0;
      addTearDown(tester.view.reset);

      late Session session;
      await tester.runAsync(() async {
        session = await _session();
        await session.lock.attach('U1', restored: true);
      });
      for (final screen in <Widget>[
        LockScreen(session: session),
        PinSetupScreen(session: session, onSignOut: () {}),
        PinSetupScreen(session: session, changing: true),
      ]) {
        await tester.pumpWidget(AppScope(
          session: session,
          child: MaterialApp(theme: buildHqTheme(), home: screen),
        ));
        await tester.pump(const Duration(milliseconds: 50));
        expect(tester.takeException(), isNull);
      }
      // Restored with no PIN: the password comes first.
      await tester.pumpWidget(AppScope(
        session: session,
        child: MaterialApp(
          theme: buildHqTheme(),
          home: PinSetupScreen(
              key: UniqueKey(), session: session, onSignOut: () {}),
        ),
      ));
      await tester.pump();
      expect(find.text('Protect this app with a PIN'), findsOneWidget);
    });
  }
}
