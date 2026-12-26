import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/features/offline/offline_payment_sheet.dart';
import 'package:pos_app/features/payment/payment_sheet.dart';
import 'package:pos_app/features/payment/pending_sale_recovery.dart';
import 'package:pos_app/features/receipt/receipt_text.dart';
import 'package:pos_app/features/receipt/refund_slip_text.dart';
import 'package:pos_app/features/receipt/return_items_dialog.dart';
import 'package:pos_app/features/restaurant/money_entry.dart';
import 'package:pos_app/features/rewards/rewards.dart';
import 'package:pos_app/features/session/session_menu.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/offers.dart';
import 'package:pos_app/models/parties.dart';
import 'package:pos_app/models/rewards.dart';
import 'package:pos_app/models/sale.dart';
import 'package:pos_app/models/sale_return.dart';
import 'package:pos_app/offline/blob_store.dart';
import 'package:pos_app/offline/offline_catalog.dart';
import 'package:pos_app/offline/offline_controller.dart';
import 'package:pos_app/services/offer_service.dart';
import 'package:pos_app/services/restaurant_service.dart';
import 'package:pos_app/services/rewards_service.dart';
import 'package:pos_app/services/sale_service.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/pending_money_store.dart';
import 'package:pos_app/state/pending_sale_store.dart';
import 'package:pos_app/state/providers.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'support/offline_fixtures.dart';

/// Points and vouchers as ways to pay, selling a voucher, refunds to a voucher
/// and balances on the receipt (ERP ADR-0086, second part).

final _named = Customer(
    id: '70', uid: 'C70', code: 'C70', displayName: 'Asha Mfano', customerKind: 'CASH_WALK_IN',
    defaultCurrency: 'TZS', status: 'ACTIVE');

const _on = Rewards(
    pointsEnabled: true, vouchersEnabled: true, refundToVoucher: true, spendPerPoint: 1000,
    pointValue: 10, minPointsToUse: 50, points: 120, pointsValue: 1200);

const _code = 'GV-7K2M-9QXA';

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));

  OfflineFixture fixture(
      {_Rewards? rewards, _Sales? sales, _Money? money, Customer? customer, OfflineCatalog? cache}) {
    final f = OfflineFixture(
        reachable: true,
        cache: cache,
        app: registerApp(also: {'POS.VOUCHER.SELL', 'SALES.INVOICE.VOID'}),
        extra: [
          offerServiceProvider.overrideWithValue(_NoOffers()),
          rewardsServiceProvider.overrideWithValue(rewards ?? _Rewards()),
          if (sales != null) saleServiceProvider.overrideWithValue(sales),
          if (money != null) restaurantServiceProvider.overrideWithValue(money),
        ]);
    addTearDown(f.dispose);
    f.container.read(cartProvider.notifier)
      ..start(customer: customer ?? walkIn, currency: 'TZS')
      ..addProduct(sugar, piece);
    final id = f.container.read(cartProvider).selectedId!;
    f.container.read(cartProvider.notifier).setLinePrice(id, 1000);
    return f;
  }

  Future<void> show(WidgetTester t, OfflineFixture f, Widget child,
      {Size size = const Size(1024, 768), String lang = 'en'}) async {
    t.view.physicalSize = size;
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    await t.pumpWidget(UncontrolledProviderScope(
        container: f.container,
        child: MaterialApp(
            locale: Locale(lang),
            supportedLocales: AppLocalizations.supportedLocales,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            home: Scaffold(body: child))));
    await t.pumpAndSettle();
    expect(t.takeException(), isNull);
  }

  Future<void> tapOn(WidgetTester t, Finder f) async {
    await t.ensureVisible(f);
    await t.pumpAndSettle();
    await t.tap(f);
    await t.pumpAndSettle();
    expect(t.takeException(), isNull);
  }

  Future<void> go(WidgetTester t, OfflineFixture f,
      Future<void> Function(BuildContext, WidgetRef) run,
      {Size size = const Size(1024, 768), String lang = 'en'}) async {
    await show(
        t,
        f,
        Consumer(
            builder: (c, ref, _) =>
                ElevatedButton(onPressed: () => run(c, ref), child: const Text('Go'))),
        size: size,
        lang: lang);
    await tapOn(t, find.text('Go'));
  }

  Future<void> payWithVoucher(WidgetTester t, [String code = _code]) async {
    await tapOn(t, find.byKey(const Key('pay-voucher')));
    await t.enterText(find.byKey(const Key('voucher-code')), code);
    await t.testTextInput.receiveAction(TextInputAction.done);
    await t.pumpAndSettle();
    expect(t.takeException(), isNull);
  }

  String t10n(String lang, String Function(AppLocalizations t) f) => f(L10n.of(lang));

  group('paying', () {
    for (final size in const [Size(360, 700), Size(800, 1200), Size(1024, 768)]) {
      for (final lang in ['en', 'sw']) {
        testWidgets('voucher, points and cash together, ${size.width.toInt()} $lang', (t) async {
          final sales = _Sales();
          final f = fixture(
              sales: sales, customer: _named, rewards: _Rewards()..balance = 600);
          await go(t, f, openPaymentSheet, size: size, lang: lang);
          await payWithVoucher(t, ' gv-7k2m-9qxa ');
          await tapOn(t, find.byKey(const Key('pay-points')));
          // 400 is left: 40 points would do, but 50 is the least.
          expect(find.byKey(const Key('points-to-use')), findsNothing);
          await tapOn(t, find.text(t10n(lang, (x) => x.payCompleteSale)));
          expect(sales.rung, isEmpty, reason: '400 is still to pay');
          await t.enterText(find.byType(TextField).first, '500');
          await tapOn(t, find.text(t10n(lang, (x) => x.payCompleteSale)));
          expect(sales.rung.single['tenders'], [
            {'tenderType': 'VOUCHER', 'amount': 600.0, 'voucherCode': _code},
            {'tenderType': 'CASH', 'amount': 500.0},
          ]);
          expect(sales.rung.single['tenderedAmount'], 500);
          await t.pump(const Duration(seconds: 6));
        });
      }
    }

    testWidgets('points: whole points only, at most what is due', (t) async {
      final sales = _Sales();
      final f = fixture(sales: sales, customer: _named);
      f.container.read(cartProvider.notifier).setLinePrice(
          f.container.read(cartProvider).lines.single.localId, 1005);
      await go(t, f, openPaymentSheet, size: const Size(360, 700));
      await tapOn(t, find.byKey(const Key('pay-points')));
      final box = find.byKey(const Key('points-to-use'));
      expect(t.widget<TextField>(box).controller!.text, '100');
      for (final (typed, why) in [
        ('101', 'No more than 100 points can be used here.'),
        ('49', 'Use at least 50 points.'),
        ('0', 'Enter how many points.'),
      ]) {
        await t.enterText(box, typed);
        await t.pump();
        expect(find.text(why), findsOneWidget);
        await t.testTextInput.receiveAction(TextInputAction.done);
        await t.pumpAndSettle();
        expect(box, findsOneWidget);
      }
      await t.enterText(box, '60');
      await t.pump();
      expect(find.textContaining('600.00'), findsWidgets);
      await tapOn(t, find.text('Use points'));
      // Changed his mind: the earlier points are replaced, not added to.
      await tapOn(t, find.byKey(const Key('pay-points')));
      expect(t.widget<TextField>(box).controller!.text, '100');
      await tapOn(t, find.text('Use points'));
      await t.enterText(find.byType(TextField).first, '5');
      await tapOn(t, find.text('Complete sale'));
      expect(sales.rung.single['tenders'], [
        {'tenderType': 'POINTS', 'amount': 1000.0},
        {'tenderType': 'CASH', 'amount': 5.0},
      ]);
      await t.pump(const Duration(seconds: 6));
    });

    testWidgets('Exact is what is left after the points, not the whole bill', (t) async {
      final sales = _Sales();
      final f = fixture(sales: sales, customer: _named);
      f.container.read(cartProvider.notifier).setLinePrice(
          f.container.read(cartProvider).lines.single.localId, 5000);
      await go(t, f, openPaymentSheet);
      await tapOn(t, find.byKey(const Key('pay-points')));
      await t.enterText(find.byKey(const Key('points-to-use')), '100');
      await t.pump();
      await tapOn(t, find.text('Use points'));
      await tapOn(t, find.text('Exact'));
      await tapOn(t, find.text('Complete sale'));
      expect(sales.rung.single['tenders'], [
        {'tenderType': 'POINTS', 'amount': 1000.0},
        {'tenderType': 'CASH', 'amount': 4000.0},
      ]);
      await t.pump(const Duration(seconds: 6));
    });

    testWidgets('points need a named customer', (t) async {
      final f = fixture(sales: _Sales());
      await go(t, f, openPaymentSheet);
      expect(find.text('Choose the customer to use points.'), findsOneWidget);
      await tapOn(t, find.byKey(const Key('pay-points')));
      expect(find.byKey(const Key('points-to-use')), findsNothing);
    });

    testWidgets('a voucher that cannot be used is explained', (t) async {
      final rewards = _Rewards();
      final f = fixture(sales: _Sales(), rewards: rewards);
      await go(t, f, openPaymentSheet, size: const Size(360, 700));
      await tapOn(t, find.byKey(const Key('pay-voucher')));
      Future<void> tryIt(String says) async {
        await t.enterText(find.byKey(const Key('voucher-code')), _code);
        await t.testTextInput.receiveAction(TextInputAction.done);
        await t.pumpAndSettle();
        expect(t.takeException(), isNull);
        expect(find.text(says), findsOneWidget);
      }

      rewards.status = 'EXPIRED';
      await tryIt('This voucher ended on 26/12/2027.');
      rewards.status = 'CANCELLED';
      await tryIt('This voucher was cancelled.');
      rewards
        ..status = 'ACTIVE'
        ..balance = 0;
      await tryIt('Nothing is left on this voucher.');
      rewards
        ..balance = 5
        ..currency = 'USD';
      await tryIt('This voucher is in USD.');
      rewards.fail = ApiException(statusCode: 404, message: 'No such voucher.');
      await tryIt('No such voucher.');
      rewards.fail = ApiException(statusCode: null, isNetwork: true, message: 'down');
      await tryIt('The voucher could not be checked. Try again.');
      rewards
        ..fail = null
        ..currency = 'TZS'
        ..balance = 300;
      await t.testTextInput.receiveAction(TextInputAction.done);
      await t.pumpAndSettle();
      expect(find.byKey(const Key('voucher-code')), findsNothing);
      // The same voucher cannot be put on twice.
      await tapOn(t, find.byKey(const Key('pay-voucher')));
      await tryIt('This voucher is already on this payment.');
      await t.pump(const Duration(seconds: 6));
    });

    testWidgets('refused at the last moment: taken off, the rest stays', (t) async {
      final sales = _Sales(refuse: ['VOUCHER_BALANCE_TOO_LOW']);
      final f = fixture(sales: sales, rewards: _Rewards()..balance = 400);
      await go(t, f, openPaymentSheet, size: const Size(360, 700));
      await payWithVoucher(t);
      await t.enterText(find.byType(TextField).first, '600');
      await tapOn(t, find.text('Complete sale'));
      expect(find.text('Refused VOUCHER_BALANCE_TOO_LOW'), findsWidgets);
      expect(find.text('Voucher ··9QXA'), findsNothing);
      await t.enterText(find.byType(TextField).first, '400');
      await tapOn(t, find.text('Complete sale'));
      expect(sales.rung.last['tenders'], [
        {'tenderType': 'CASH', 'amount': 600.0},
        {'tenderType': 'CASH', 'amount': 400.0},
      ]);
      expect(sales.keys.toSet(), hasLength(1));
      await t.pump(const Duration(seconds: 6));
    });

    testWidgets('an older server, or neither switched on: nothing new', (t) async {
      for (final r in [null, const Rewards()]) {
        final f = fixture(sales: _Sales(), rewards: _Rewards()..answer = r);
        await go(t, f, openPaymentSheet);
        expect(find.byKey(const Key('pay-voucher')), findsNothing);
        expect(find.byKey(const Key('pay-points')), findsNothing);
        await t.pumpWidget(const SizedBox());
      }
    });

    testWidgets('offline: neither is offered, and the till says so', (t) async {
      final cache = OfflineCatalog(MemoryBlobStore());
      await cache.save(CatalogSnapshot(
          companyId: '10', branchUid: 'BR1', products: {sugar.uid: sugar}, walkIn: walkIn,
          units: {piece.uid: piece}));
      final f = fixture(cache: cache);
      f.container.read(rewardsSeenProvider).any = true;
      f.reachable = false;
      final ctrl = f.container.read(offlineControllerProvider.notifier)..markSignedInForTest();
      await ctrl.switchOffline();
      await go(t, f, openOfflinePaymentSheet, size: const Size(360, 700));
      expect(find.byKey(const Key('pay-voucher')), findsNothing);
      expect(find.text('Points and vouchers need internet.'), findsOneWidget);
      await t.pumpWidget(const SizedBox());
      await ctrl.signedOut();
      await t.pump(const Duration(seconds: 1));
    });
  });

  group('the code never stays on the till', () {
    testWidgets('no answer: the disk has no code; after a restart it is asked again', (t) async {
      final sales = _Sales(lose: true);
      final f = fixture(sales: sales, rewards: _Rewards()..balance = 5000);
      await go(t, f, openPaymentSheet, size: const Size(360, 700));
      await payWithVoucher(t);
      await tapOn(t, find.text('Complete sale'));
      final prefs = await SharedPreferences.getInstance();
      expect(jsonEncode({for (final k in prefs.getKeys()) k: prefs.get(k)}),
          isNot(contains(_code)));
      sales.lose = false;
      await tapOn(t, find.text('Retry this sale'));
      expect(sales.keys.toSet(), hasLength(1));
      expect(jsonEncode(sales.rung.last), jsonEncode(sales.rung.first));
      await t.pump(const Duration(seconds: 6));
      await t.pumpWidget(const SizedBox());

      // The same sale, found on the disk by a till that was restarted.
      final kept = PendingSale(
          txnId: 'K1', sessionUid: 'S', body: sales.rung.first, startedAt: DateTime.now(),
          amount: 1000, currency: 'TZS');
      await prefs.setString('pos.pending_sale', jsonEncode(kept.toJson()));
      expect(prefs.getString('pos.pending_sale'), isNot(contains(_code)));
      final after = _Sales();
      final g = fixture(sales: after);
      await go(t, g, (c, ref) async => resolvePendingSale(c, ref), size: const Size(360, 700));
      await tapOn(t, find.text('Check sale'));
      await tapOn(t, find.text('Complete the sale').last);
      await t.enterText(find.byKey(const Key('voucher-code')), _code);
      await tapOn(t, find.text('Use voucher'));
      expect(after.keys, ['K1']);
      expect(jsonEncode(after.rung.single), jsonEncode(sales.rung.first));
      await t.pump(const Duration(seconds: 6));
    });

    test('an ordinary sale is kept as it always was', () {
      const body = {
        'tenders': [
          {'tenderType': 'CASH', 'amount': 5.0}
        ],
        'x': 1
      };
      expect(withoutVoucherCodes(body), body);
      expect(vouchersLeftOut(body), 0);
      expect(withoutVoucherCodes(const {'x': 1}), {'x': 1});
    });
  });

  group('selling a voucher', () {
    for (final size in const [Size(360, 700), Size(800, 1200), Size(1024, 768)]) {
      for (final lang in ['en', 'sw']) {
        testWidgets('sold once, the code shown once, ${size.width.toInt()} $lang', (t) async {
          final money = _Money(lose: 1);
          final f = fixture(money: money, customer: _named);
          await go(t, f, sellVoucher, size: size, lang: lang);
          await t.enterText(find.byType(TextField).first, '20000');
          final sell = find.text(t10n(lang, (x) => x.vchSellAction));
          await tapOn(t, sell);
          expect(find.byKey(const Key('voucher-new-code')), findsNothing);
          await tapOn(t, find.text(t10n(lang, (x) => x.commonTryAgain)));
          expect(find.text(_code), findsOneWidget);
          expect(money.sent.map((e) => e.key).toSet(), hasLength(1));
          expect(money.sent.last.path, '/pos/vouchers');
          expect(money.sent.last.body, {
            'sessionUid': 'SESS1', 'amount': 20000.0, 'tenderType': 'CASH', 'customerId': '70',
          });
          // Kept until the customer has it, and never with the code.
          final store = f.container.read(pendingMoneyStoreProvider);
          expect(await store.read(), hasLength(1));
          final prefs = await SharedPreferences.getInstance();
          expect(prefs.getStringList('pos.pending_money')!.join(), isNot(contains(_code)));
          await tapOn(t, find.text(t10n(lang, (x) => x.vchGiven)));
          expect(await store.read(), isEmpty);
          expect(find.byType(AlertDialog), findsNothing);
          await t.pump(const Duration(seconds: 6));
        });
      }
    }

    testWidgets('a till that died before the code was given shows it again', (t) async {
      final money = _Money();
      final f = fixture(money: money);
      final store = f.container.read(pendingMoneyStoreProvider);
      await store.save(PendingMoney(
          kind: MoneyKind.voucher, key: 'K9', path: '/pos/vouchers',
          body: const {'sessionUid': 'SESS1', 'amount': 500.0, 'tenderType': 'CARD'},
          what: 'x', amount: 500, currency: 'TZS', startedAt: DateTime.now()));
      await go(t, f, (c, ref) async => resolvePendingMoney(c, ref), size: const Size(360, 700));
      await tapOn(t, find.text(L10n.en.moneySendAgain));
      expect(money.sent.single.key, 'K9');
      expect(find.text(_code), findsOneWidget);
      expect(await store.read(), hasLength(1));
      await tapOn(t, find.text('Customer has it'));
      expect(await store.read(), isEmpty);
      await t.pump(const Duration(seconds: 6));
    });

    testWidgets('refused: said, nothing kept', (t) async {
      final money = _Money(refuse: true);
      final f = fixture(money: money);
      await go(t, f, sellVoucher, size: const Size(360, 700));
      await tapOn(t, find.text('Sell voucher'));
      expect(money.sent, isEmpty, reason: 'no amount');
      await t.enterText(find.byType(TextField).first, '500');
      await tapOn(t, find.text('Sell voucher'));
      expect(find.text('Vouchers are switched off.'), findsOneWidget);
      expect(await f.container.read(pendingMoneyStoreProvider).read(), isEmpty);
      await t.pump(const Duration(seconds: 6));
    });

    testWidgets('in the menu only where vouchers are sold', (t) async {
      for (final (r, there) in [
        (_on, true),
        (const Rewards(pointsEnabled: true), false),
        (null, false),
      ]) {
        final f = fixture(rewards: _Rewards()..answer = r, money: _Money());
        await go(t, f, openSessionMenu, size: const Size(800, 1600));
        expect(find.text('Sell a gift voucher'), there ? findsOneWidget : findsNothing);
        await t.pumpWidget(const SizedBox());
      }
    });
  });

  group('returns', () {
    final split = PosSaleReturn.fromJson(const {
      'uid': 'R', 'returnNo': 'PRT-1', 'invoiceNumber': 'SI-1', 'reason': 'Wrong size',
      'grossAmount': 1000, 'currency': 'TZS', 'cashRefundAmount': 300,
      'voucherRefundAmount': 600, 'pointsRefundAmount': 100, 'pointsTakenBack': 3,
      'voucherCode': _code, 'voucherExpiresOn': '2027-12-26',
    });

    for (final size in const [Size(360, 700), Size(1024, 768)]) {
      testWidgets('refund as a voucher, ${size.width.toInt()}', (t) async {
        final sales = _Sales()..returned = split;
        final f = fixture(sales: sales);
        await go(
            t,
            f,
            (c, ref) async =>
                showReturnItemsDialog(c, ref, invoice: SalesInvoice.fromJson(_invoiceJson)),
            size: size);
        await tapOn(t, find.byType(Checkbox).first);
        await t.enterText(
            find.descendant(
                    of: find.byType(ReturnItemsDialog), matching: find.byType(EditableText))
                .last,
            'Wrong size');
        await tapOn(t, find.byKey(const Key('return-as-voucher')));
        await tapOn(t, find.text(L10n.en.returnAndRefund).last);
        expect(find.textContaining('give a voucher for'), findsOneWidget);
        await tapOn(t, find.text(L10n.en.returnAndRefund).last);
        expect(sales.returns.single['refundAsVoucher'], isTrue);
        expect(find.descendant(
                of: find.byKey(const Key('return-cash-due')), matching: find.textContaining('300')),
            findsOneWidget);
        expect(find.text(_code), findsOneWidget);
        expect(find.text('Points taken back'), findsOneWidget);
        await t.pump(const Duration(seconds: 6));
      });
    }

    testWidgets('all of it was paid by voucher: no cash is asked for', (t) async {
      final sales = _Sales()
        ..returned = PosSaleReturn.fromJson(const {
          'uid': 'R', 'returnNo': 'PRT-1', 'invoiceNumber': 'SI-1', 'reason': 'Wrong size',
          'grossAmount': 1000, 'currency': 'TZS', 'cashRefundAmount': 0,
          'voucherRefundAmount': 1000,
        });
      final f = fixture(sales: sales);
      await go(
          t,
          f,
          (c, ref) async =>
              showReturnItemsDialog(c, ref, invoice: SalesInvoice.fromJson(_invoiceJson)));
      expect(find.text('Estimated refund'), findsOneWidget);
      expect(find.textContaining('goes back there first'), findsOneWidget);
      await tapOn(t, find.byType(Checkbox).first);
      await t.enterText(
          find.descendant(
                  of: find.byType(ReturnItemsDialog), matching: find.byType(EditableText))
              .last,
          'Wrong size');
      await tapOn(t, find.text(L10n.en.returnAndRefund).last);
      await tapOn(t, find.text(L10n.en.returnAndRefund).last);
      expect(find.text('No cash to give back'), findsOneWidget);
      expect(find.byKey(const Key('return-cash-due')), findsNothing);
      await t.pump(const Duration(seconds: 6));
    });

    testWidgets('not offered unless the company allows it', (t) async {
      final f = fixture(
          sales: _Sales(), rewards: _Rewards()..answer = const Rewards(vouchersEnabled: true));
      await go(
          t,
          f,
          (c, ref) async =>
              showReturnItemsDialog(c, ref, invoice: SalesInvoice.fromJson(_invoiceJson)));
      expect(find.byKey(const Key('return-as-voucher')), findsNothing);
    });

    test('the slip names the cash that left the drawer, and the rest', () {
      for (final width in [32, 48]) {
        final text = buildRefundSlipText(
            ret: split, companyName: 'Duka', branchName: '', width: width);
        expect(text, matches(RegExp(r'CASH GIVEN: +300\.00')));
        expect(text, matches(RegExp(r'TO VOUCHER: +600\.00')));
        expect(text, contains('100.00'));
        expect(text, contains(_code));
        expect(text, contains('26/12/2027'));
        expect(text, isNot(contains('REFUNDED IN')));
        expect(text.split('\n').every((l) => l.length <= width), isTrue);
      }
    });

    test('an older server: all of it is cash', () {
      final ret = PosSaleReturn.fromJson(const {'grossAmount': 1000, 'currency': 'TZS'});
      expect(ret.cashRefund, 1000);
      expect(ret.splitRefund, isFalse);
      final text =
          buildRefundSlipText(ret: ret, companyName: 'Duka', branchName: '', width: 32);
      expect(text, contains('REFUNDED IN'));
      expect(text, isNot(contains('VOUCHER')));
      expect(
          buildReturnRequest(
              reason: 'x', authorisedByUid: null, lines: const [], selected: const {}),
          isNot(contains('refundAsVoucher')));
    });
  });

  test('the receipt shows what is left on the voucher and the points', () {
    final receipt = Receipt(
        invoice: SalesInvoice.fromJson(
            {..._invoiceJson, 'pointsEarned': 4, 'pointsBalance': 124}),
        lines: const [],
        payments: [
          InvoicePayment.fromJson(const {'tenderType': 'VOUCHER', 'amount': 600}),
          InvoicePayment.fromJson(const {'tenderType': 'POINTS', 'amount': 400}),
        ],
        clientTxnId: 'x',
        tenderedAmount: null);
    final paid = receipt.withVouchers([
      PosTender(
          tenderType: receipt.payments.first.tenderType,
          amount: 600,
          voucherCode: _code,
          voucherLast4: '9QXA',
          voucherLeft: 4400),
    ]);
    final stored = jsonEncode(paid.toJson());
    expect(stored, isNot(contains(_code)));
    final back = Receipt.fromJson((jsonDecode(stored) as Map).cast<String, dynamic>());
    for (final lang in ['en', 'sw']) {
      final text = buildReceiptText(
          receipt: back, companyName: 'Duka', branchName: '', cashierName: '', width: 32,
          gift: false, strings: L10n.of(lang));
      for (final part in ['600.00', '400.00', '9QXA', '4,400.00', '124']) {
        expect(text, contains(part));
      }
      expect(text.split('\n').every((l) => l.length <= 32), isTrue);
    }
    final plain = Receipt(
        invoice: SalesInvoice.fromJson(_invoiceJson), lines: const [], payments: const [],
        clientTxnId: 'x', tenderedAmount: null);
    expect(plain.toJson().containsKey('vouchers'), isFalse);
    expect(
        buildReceiptText(
            receipt: plain, companyName: 'Duka', branchName: '', cashierName: '', width: 32,
            gift: false),
        isNot(contains('POINTS')));
  });

  test('points for a bill', () {
    expect(_on.pointsFor(405), 40);
    expect(_on.pointsFor(99999), 120);
    expect(_on.pointsFor(0), 0);
    expect(const Rewards(pointsEnabled: true, pointValue: 0.1, points: 100).pointsFor(0.3), 3);
    expect(const Rewards(pointsEnabled: true, points: 9).pointsFor(100), 0);
    expect(const Rewards(pointValue: 10, points: 9).pointsFor(100), 0);
  });
}

const _invoiceJson = {
  'id': '1', 'uid': 'INV1', 'invoiceNumber': 'SI-1', 'status': 'FINALISED', 'customerId': '7',
  'currency': 'TZS', 'netTotalAmount': 1000, 'vatTotalAmount': 0, 'grossTotalAmount': 1000,
  'finalisedAt': '2026-12-26T10:00:00Z',
};

class _NoOffers implements OfferService {
  @override
  Future<TillOffers?> offers(String companyId) async => null;
  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}

class _Rewards implements RewardsService {
  Rewards? answer = _on;
  double balance = 5000;
  String status = 'ACTIVE';
  String currency = 'TZS';
  ApiException? fail;

  @override
  Future<Rewards?> rewards(String companyId, {String? customerId}) async => answer;

  @override
  Future<VoucherCheck> checkVoucher(String code) async {
    if (fail != null) throw fail!;
    return VoucherCheck(
        last4: code.substring(code.length - 4), balance: balance, currency: currency,
        status: status, expiresOn: '2027-12-26');
  }
}

class _Money implements RestaurantService {
  _Money({this.lose = 0, this.refuse = false});
  int lose;
  final bool refuse;
  final sent = <PendingMoney>[];

  @override
  Future<dynamic> sendMoney(PendingMoney m) async {
    sent.add(m);
    if (lose-- > 0) throw ApiException(statusCode: null, isNetwork: true, message: 'down');
    if (refuse) throw ApiException(statusCode: 409, message: 'Vouchers are switched off.');
    return {
      'uid': 'V1', 'code': _code, 'last4': '9QXA', 'amount': m.amount, 'balance': m.amount,
      'currency': 'TZS', 'expiresOn': '2027-12-26', 'status': 'ACTIVE',
    };
  }

  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}

class _Sales implements SaleService {
  _Sales({List<String> refuse = const [], this.lose = false}) : _refuse = [...refuse];
  final List<String> _refuse;
  bool lose;
  PosSaleReturn? returned;
  final rung = <Map<String, dynamic>>[];
  final keys = <String>[];
  final returns = <Map<String, dynamic>>[];

  @override
  Future<SalesInvoice> ring(Map<String, dynamic> body,
      {required String idempotencyKey, required String xRequestId}) async {
    rung.add(body);
    keys.add(idempotencyKey);
    if (lose) throw ApiException(statusCode: null, isNetwork: true, message: 'down');
    if (_refuse.isNotEmpty) {
      final code = _refuse.removeAt(0);
      throw ApiException(
          statusCode: 422, code: 'REJECTED', errorCode: code, message: 'Refused $code');
    }
    return SalesInvoice.fromJson(_invoiceJson);
  }

  @override
  Future<PosSaleLookup> lookupByIdempotencyKey(String key) async => PosSaleLookup.fromJson(
      {'idempotencyKey': key, 'verdict': 'NEVER_POSTED', 'message': 'Nothing was recorded.'});

  @override
  Future<Receipt> loadReceipt(String invoiceUid,
          {required String clientTxnId, double? tenderedAmount}) async =>
      Receipt(
          invoice: SalesInvoice.fromJson(_invoiceJson), lines: const [], payments: const [],
          clientTxnId: clientTxnId, tenderedAmount: tenderedAmount);

  @override
  Future<PosSaleReturns> getReturns(String invoiceUid) async => PosSaleReturns.fromJson(const {
        'invoiceUid': 'INV1', 'invoiceNumber': 'SI-1', 'returnable': true,
        'lines': [
          {'invoiceLineUid': 'L1', 'lineNo': 1, 'productName': 'Shirt', 'qtySold': 1,
            'qtyRemaining': 1, 'grossAmount': 1000}
        ],
      });

  @override
  Future<PosSaleReturn> returnItems(String invoiceUid, Map<String, dynamic> body,
      {required String idempotencyKey}) async {
    returns.add(body);
    return returned!;
  }

  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}
