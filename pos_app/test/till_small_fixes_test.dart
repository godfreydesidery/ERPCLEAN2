// Small till fixes: payment names follow the screen language, the language can
// be chosen at the sign-in screen, and one waiting sale reads as one sale.
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/features/auth/login_screen.dart';
import 'package:pos_app/features/payment/payment_sheet.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/enums.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  for (final (type, name) in [
    (TenderType.mobileMoney, 'mobile money'),
    (TenderType.card, 'card'),
  ]) {
    testWidgets('a Swahili till names $name in Swahili when it asks for the reference', (t) async {
      L10n.setUiLanguage('sw');
      addTearDown(() => L10n.setUiLanguage('en'));
      final sw = L10n.of('sw');
      expect(type.labelIn(sw), isNot(type.label));
      await t.pumpWidget(MaterialApp(
        home: Scaffold(
          body: Builder(
            builder: (context) => TextButton(
              onPressed: () => askTenderReference(context,
                  type: type, amount: 5000, currency: 'TZS', required: false),
              child: const Text('open'),
            ),
          ),
        ),
      ));
      await t.tap(find.text('open'));
      await t.pumpAndSettle();
      expect(find.textContaining('${type.labelIn(sw)} '), findsWidgets);
      expect(find.textContaining('${type.label} TZS'), findsNothing);
    });
  }

  for (final size in const [Size(1366, 768), Size(1024, 600), Size(360, 640)]) {
    testWidgets('language is offered at sign-in at ${size.width.toInt()}x${size.height.toInt()}', (t) async {
      t.view.physicalSize = size;
      t.view.devicePixelRatio = 1;
      addTearDown(t.view.reset);
      addTearDown(() => L10n.setUiLanguage('en'));
      await t.pumpWidget(const ProviderScope(child: MaterialApp(home: LoginScreen())));
      await t.pumpAndSettle();
      final button = find.byKey(const ValueKey('login-language'));
      await t.ensureVisible(button);
      await t.pumpAndSettle();
      await t.tap(button);
      await t.pumpAndSettle();
      expect(t.takeException(), isNull);
      await t.tap(find.text(L10n.en.languageSwahili).first);
      await t.pumpAndSettle();
      await t.tap(find.text(L10n.en.commonSave));
      await t.pumpAndSettle();
      expect((await SharedPreferences.getInstance()).getString('cfg.uiLanguage'), 'sw');
      expect(t.takeException(), isNull);
    });
  }

  test('one waiting offline sale reads as one', () {
    final en = L10n.of('en');
    expect(en.sessionSignOutWaitingBody(1),
        '1 offline sale is still waiting to sync. It stays safely on the device and is sent after the next sign-in.');
    expect(en.sessionSignOutOfflineBody(1), contains('The 1 offline sale stays safely'));
    expect(en.sessionSignOutWaitingBody(2), contains('They stay safely'));
  });
}
