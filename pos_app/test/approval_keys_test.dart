import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/config/step_up_policy.dart';
import 'package:pos_app/features/auth/approval_dialog.dart';
import 'package:pos_app/features/register/quantity_dialog.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/step_up.dart';
import 'package:pos_app/services/step_up_service.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/providers.dart';
import 'package:pos_app/widgets/on_screen_keyboard.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'support/offline_fixtures.dart';

/// Pop-ups a touch till must fill in without a keyboard (issue #563, T17).
void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));
  final windows = TargetPlatformVariant.only(TargetPlatform.windows);

  Future<OfflineFixture> show(WidgetTester t, Size size, String lang, _StepUp stepUp,
      void Function(BuildContext, WidgetRef) go) async {
    final f = OfflineFixture(
        reachable: true, extra: [stepUpServiceProvider.overrideWithValue(stepUp)]);
    addTearDown(f.dispose);
    f.container.read(cartProvider.notifier)
      ..start(customer: walkIn, currency: 'TZS')
      ..addProduct(sugar, piece);
    t.view.physicalSize = size;
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    await t.pumpWidget(UncontrolledProviderScope(
        container: f.container,
        child: MaterialApp(
            locale: Locale(lang),
            supportedLocales: AppLocalizations.supportedLocales,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            home: Scaffold(
                body: Consumer(
                    builder: (c, ref, _) =>
                        ElevatedButton(onPressed: () => go(c, ref), child: const Text('Go')))))));
    await t.tap(find.text('Go'));
    await t.pumpAndSettle();
    expect(t.takeException(), isNull);
    return f;
  }

  Finder key(String k) =>
      find.descendant(of: find.byType(OnScreenKeyboard), matching: find.text(k));

  for (final size in const [Size(1024, 529), Size(1024, 600), Size(1366, 697)]) {
    for (final lang in const ['en', 'sw']) {
      testWidgets('a manager approves with the on-screen keys at $size in $lang', (t) async {
        final stepUp = _StepUp();
        await show(t, size, lang, stepUp,
            (c, ref) => showManagerApproval(c, ref, action: GatedAction.zReadPrint, detail: 'PS-1'));
        final toggle = find.byIcon(Icons.keyboard_outlined);
        if (toggle.evaluate().isNotEmpty) {
          await t.tap(toggle);
          await t.pumpAndSettle();
        }
        expect(t.takeException(), isNull);
        for (final field in find.byType(TextField).evaluate()) {
          expect(find.byWidget(field.widget).hitTestable(), findsOneWidget);
        }
        Future<void> type(String s) async {
          for (final k in s.split('')) {
            await t.tap(key(k));
            await t.pump();
          }
        }

        await type('boss');
        await t.tap(key('Enter').evaluate().isEmpty ? key('Ingiza') : key('Enter'));
        await t.pumpAndSettle();
        await type('pass1');
        await t.tap(find.byIcon(Icons.check));
        await t.pumpAndSettle();
        expect(stepUp.asked, ('boss', 'pass1'));
        expect(t.takeException(), isNull);
      }, variant: windows);
    }
  }

  testWidgets('Android keeps its own keyboard', (t) async {
    await show(t, const Size(360, 640), 'en', _StepUp(),
        (c, ref) => showManagerApproval(c, ref, action: GatedAction.zReadPrint));
    expect(find.byType(OnScreenKeyboard), findsNothing);
    expect(find.byIcon(Icons.keyboard_outlined), findsNothing);
  });

  testWidgets('a quantity is set with the number keys', (t) async {
    final f = await show(t, const Size(1024, 529), 'en', _StepUp(),
        (c, ref) => editLineQuantity(c, ref.read(cartProvider).lines.single));
    Finder pad(String k) =>
        find.descendant(of: find.byType(OnScreenNumberPad), matching: find.text(k));
    await t.tap(pad('2')); // over the selected old quantity
    await t.tap(pad('5'));
    await t.tap(pad('.')); // whole pieces only
    await t.tap(pad('0'));
    await t.tap(find.byIcon(Icons.backspace_outlined));
    await t.pump();
    expect(t.widget<TextField>(find.byKey(const Key('qty-box'))).controller!.text, '25');
    await t.tap(find.text('Apply'));
    await t.pumpAndSettle();
    expect(f.container.read(cartProvider).lines.single.quantity, 25);
    expect(t.takeException(), isNull);
  }, variant: windows);
}

class _StepUp implements StepUpService {
  (String, String)? asked;
  @override
  Future<AuthorityVerification> verify(
      {required String username,
      required String password,
      required String permissionCode,
      String? correlationId}) async {
    asked = (username, password);
    return const AuthorityVerification(
        authorised: false, permissionCode: 'X', message: 'Not allowed.');
  }

  @override
  dynamic noSuchMethod(Invocation i) => throw UnimplementedError(i.memberName.toString());
}
