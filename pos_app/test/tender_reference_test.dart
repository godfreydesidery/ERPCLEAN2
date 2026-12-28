import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/features/payment/payment_sheet.dart';
import 'package:pos_app/features/restaurant/tips.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/sale.dart';
import 'package:pos_app/models/restaurant_extras.dart';
import 'package:pos_app/widgets/ui.dart';

/// POS-G02: online mobile-money and card tenders were posted with no
/// transaction reference, so a fake "I've paid" SMS could not be traced and the
/// wallet statement could not be matched to sales. The offline path already
/// required one.
void main() {
  group('which tenders take a reference', () {
    test('mobile money requires one, card asks for one, the rest take none', () {
      expect(tenderReferenceRequired(TenderType.mobileMoney), isTrue);
      expect(tenderReferenceRequired(TenderType.card), isFalse);
      expect(tenderReferenceRequired(TenderType.cash), isNull);
      expect(tenderReferenceRequired(TenderType.cheque), isNull);
      expect(tenderReferenceRequired(TenderType.complimentary), isNull);
    });
  });

  group('withTenderReference', () {
    test('mobile money goes in mobileMoneyRef', () {
      final t = withTenderReference(
          PosTender(tenderType: TenderType.mobileMoney, amount: 5000), '  QK12AB34 ');
      expect(t.toJson(), {'tenderType': 'MOBILE_MONEY', 'amount': 5000.0, 'mobileMoneyRef': 'QK12AB34'});
      expect(tenderReferenceOf(t), 'QK12AB34');
    });

    test('card goes in cardRef', () {
      final t = withTenderReference(
          PosTender(tenderType: TenderType.card, amount: 2000), '004512');
      expect(t.cardRef, '004512');
      expect(t.mobileMoneyRef, isNull);
    });

    test('is cut to the ERP column width', () {
      final t = withTenderReference(
          PosTender(tenderType: TenderType.mobileMoney, amount: 1), 'X' * 120);
      expect(t.mobileMoneyRef!.length, kTenderReferenceMax);
    });

    test('a tender with no reference has none', () {
      expect(tenderReferenceOf(PosTender(tenderType: TenderType.card, amount: 1)), isNull);
    });
  });

  group('askTenderReference', () {
    Future<String?> ask(WidgetTester t, {required bool required}) async {
      String? answer = 'not answered';
      await t.pumpWidget(MaterialApp(
        home: Scaffold(
          body: Builder(
            builder: (context) => TextButton(
              onPressed: () async => answer = await askTenderReference(context,
                  type: required ? TenderType.mobileMoney : TenderType.card,
                  amount: 5000,
                  currency: 'TZS',
                  required: required),
              child: const Text('open'),
            ),
          ),
        ),
      ));
      await t.tap(find.text('open'));
      await t.pumpAndSettle();
      return answer;
    }

    testWidgets('a mobile-money reference cannot be left blank', (t) async {
      await ask(t, required: true);
      expect(find.text('Skip'), findsNothing);
      final cont = t.widget<OrbixButton>(find.widgetWithText(OrbixButton, 'Continue'));
      expect(cont.onPressed, isNull);
    });

    for (final lang in ['en', 'sw']) {
      testWidgets('Not available saves NA in one tap at 360x640 with the keyboard, $lang',
          (t) async {
        L10n.setUiLanguage(lang);
        addTearDown(() => L10n.setUiLanguage('en'));
        t.view.physicalSize = const Size(360, 640);
        t.view.devicePixelRatio = 1;
        t.view.viewInsets = const FakeViewPadding(bottom: 300);
        addTearDown(t.view.reset);
        String? got;
        await t.pumpWidget(MaterialApp(
          home: Scaffold(
            body: Builder(
              builder: (context) => TextButton(
                onPressed: () async => got = await askTenderReference(context,
                    type: TenderType.mobileMoney,
                    amount: 14000,
                    currency: 'TZS',
                    required: true),
                child: const Text('open'),
              ),
            ),
          ),
        ));
        await t.tap(find.text('open'));
        await t.pumpAndSettle();
        await t.tap(find.text(L10n.of(lang).payRefNotAvailable));
        await t.pumpAndSettle();
        expect(t.takeException(), isNull);
        expect(got, kNoReference);
        final paid = withTenderReference(
            PosTender(tenderType: TenderType.mobileMoney, amount: 14000), got!);
        expect(paid.toJson()['mobileMoneyRef'], 'NA');
      });
    }

    testWidgets('returns the reference keyed', (t) async {
      String? got;
      await t.pumpWidget(MaterialApp(
        home: Scaffold(
          body: Builder(
            builder: (context) => TextButton(
              onPressed: () async => got = await askTenderReference(context,
                  type: TenderType.mobileMoney, amount: 5000, currency: 'TZS', required: true),
              child: const Text('open'),
            ),
          ),
        ),
      ));
      await t.tap(find.text('open'));
      await t.pumpAndSettle();
      await t.enterText(find.byKey(const Key('tender-reference')), 'QK12AB34');
      await t.testTextInput.receiveAction(TextInputAction.done);
      await t.pumpAndSettle();
      expect(got, 'QK12AB34');
    });

    testWidgets('a card approval number may be skipped', (t) async {
      String? got = 'not answered';
      await t.pumpWidget(MaterialApp(
        home: Scaffold(
          body: Builder(
            builder: (context) => TextButton(
              onPressed: () async => got = await askTenderReference(context,
                  type: TenderType.card, amount: 2000, currency: 'TZS', required: false),
              child: const Text('open'),
            ),
          ),
        ),
      ));
      await t.tap(find.text('open'));
      await t.pumpAndSettle();
      expect(find.text('Not available'), findsNothing);
      await t.tap(find.text('Skip'));
      await t.pumpAndSettle();
      expect(got, '');
    });
  });

  testWidgets('a mobile money tip with no number: Not available fills in NA', (t) async {
    List<TipEntry>? got;
    await t.pumpWidget(MaterialApp(
      home: Scaffold(
        body: Builder(
          builder: (context) => TextButton(
            onPressed: () async => got = await askTips(context, total: 100000, currency: 'TZS'),
            child: const Text('open'),
          ),
        ),
      ),
    ));
    await t.tap(find.text('open'));
    await t.pumpAndSettle();
    expect(find.text('Not available'), findsNothing);
    await t.enterText(find.byKey(const ValueKey('tip-MOBILE_MONEY')), '1000');
    await t.pumpAndSettle();
    await t.tap(find.text('Not available'));
    await t.pumpAndSettle();
    await t.tap(find.widgetWithText(OrbixButton, 'Save'));
    await t.pumpAndSettle();
    expect(got!.single.reference, 'NA');
  });
}
