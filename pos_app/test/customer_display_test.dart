import 'dart:async';
import 'dart:typed_data';
import 'dart:ui' show AppExitResponse;

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/config/app_config.dart';
import 'package:pos_app/core/config/till_language.dart';
import 'package:pos_app/features/auth/setup_screen.dart';
import 'package:pos_app/features/payment/payment_sheet.dart';
import 'package:pos_app/features/payment/pending_sale_recovery.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/restaurant.dart';
import 'package:pos_app/models/sale.dart';
import 'package:pos_app/offline/offline_controller.dart';
import 'package:pos_app/services/customer_display/customer_display.dart';
import 'package:pos_app/services/customer_display/display_link.dart';
import 'package:pos_app/services/customer_display/display_settings.dart';
import 'package:pos_app/services/customer_display/display_text.dart';
import 'package:pos_app/services/restaurant_service.dart';
import 'package:pos_app/services/sale_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/pending_sale_store.dart';
import 'package:pos_app/state/providers.dart';
import 'package:pos_app/state/receipt_journal.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'support/offline_fixtures.dart';

enum _Mode { works, fails, throws, hangs }

class _Link implements DisplayLink {
  _Link(this.port, this.platform);
  final String port;
  final _Platform platform;
  bool closed = false;

  @override
  Future<bool> send(Uint8List frame) {
    platform.attempts++;
    switch (platform.mode) {
      case _Mode.works:
        platform.sent.add(frame);
        return Future.value(true);
      case _Mode.fails:
        return Future.value(false);
      case _Mode.throws:
        throw StateError('driver fault');
      case _Mode.hangs:
        return Completer<bool>().future;
    }
  }

  @override
  Future<void> close([Uint8List? last]) {
    closed = true;
    if (last != null && platform.mode == _Mode.works) platform.sent.add(last);
    return platform.mode == _Mode.hangs ? Completer<void>().future : Future.value();
  }
}

class _Platform extends DisplayPlatform {
  _Platform({this.supported = true});
  @override
  final bool supported;
  _Mode mode = _Mode.works;
  int attempts = 0;
  final sent = <Uint8List>[];
  final links = <_Link>[];

  @override
  List<String> ports() => ['COM3', 'COM5'];

  @override
  DisplayLink open(String port, int baud, Uint8List init) {
    final l = _Link(port, this);
    links.add(l);
    return l;
  }

  /// What the text display reads now: both lines, trimmed (CD5220 frames).
  String get reads {
    final s = String.fromCharCodes(sent.last);
    return '${s.substring(3, 23).trim()} | ${s.substring(27, 47).trim()}'.trim();
  }
}

/// Holds a finished sale at the point where its receipt is being stored.
class _SlowJournal extends ReceiptJournal {
  final gate = Completer<void>();
  @override
  Future<void> add(Receipt r) => gate.future;
}

class _Kitchen implements RestaurantService {
  @override
  Future<RestaurantPayment> pay(String uid, Map<String, dynamic> body,
          {required String idempotencyKey}) async =>
      RestaurantPayment.fromJson({'invoice': _invoice(1180).toJson()});
  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}

class _App extends StubApp {
  _App() : super(registerApp());
  void phase(AppPhase p) => state = state.copyWith(phase: p);
}

const _text = {
  'cfg.display.enabled': true,
  'cfg.display.port': 'COM3',
  'cfg.display.kind': 'textCd5220',
  'cfg.display.baud': 9600,
};

SalesInvoice _invoice(double gross) => SalesInvoice.fromJson({
      'id': '1', 'uid': 'INV1', 'invoiceNumber': 'SI-1', 'status': 'FINALISED', 'customerId': '7',
      'currency': 'TZS', 'netTotalAmount': 1000, 'vatTotalAmount': 180, 'grossTotalAmount': gross,
    });

Receipt _receipt(double gross, List<InvoicePayment> payments, {double? tendered}) => Receipt(
    invoice: _invoice(gross),
    lines: [InvoiceLine.fromJson(const {'lineNo': 1, 'productName': 'Sugar 1kg', 'quantity': 1})],
    payments: payments,
    clientTxnId: 'T',
    tenderedAmount: tendered);

InvoicePayment _pay(TenderType t, double amount, [double change = 0]) =>
    InvoicePayment(tenderType: t, amount: amount, changeAmount: change, reference: null);

class _Sales implements SaleService {
  String verdict = 'POSTED';
  @override
  Future<PosSaleLookup> lookupByIdempotencyKey(String key) async => PosSaleLookup.fromJson(
      {'idempotencyKey': key, 'verdict': verdict, 'message': '', 'invoiceUid': 'INV1', 'invoiceNumber': 'SI-1'});
  @override
  Future<SalesInvoice> ring(Map<String, dynamic> body,
          {required String idempotencyKey, required String xRequestId}) async =>
      _invoice(1180);
  @override
  Future<Receipt> loadReceipt(String invoiceUid,
          {required String clientTxnId, double? tenderedAmount}) async =>
      _receipt(1180, [_pay(TenderType.cash, tenderedAmount!, tenderedAmount - 1180)],
          tendered: tenderedAmount);
  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  Future<(OfflineFixture, _Platform, CustomerDisplay)> start(
      {Map<String, Object> prefs = _text,
      _Platform? platform,
      _Mode mode = _Mode.works,
      _Sales? sales,
      ReceiptJournal? journal}) async {
    SharedPreferences.setMockInitialValues(prefs);
    final p = (platform ?? _Platform())..mode = mode;
    final f = OfflineFixture(reachable: true, extra: [
      displayPlatformProvider.overrideWithValue(p),
      saleServiceProvider.overrideWithValue(sales ?? _Sales()),
      restaurantServiceProvider.overrideWithValue(_Kitchen()),
      if (journal != null) receiptJournalProvider.overrideWithValue(journal),
    ]);
    addTearDown(f.dispose);
    final d = f.container.read(customerDisplayProvider);
    await d.reload();
    return (f, p, d);
  }

  Future<void> open(WidgetTester t, OfflineFixture f, Future<void> Function(BuildContext, WidgetRef) pay) async {
    t.view.physicalSize = const Size(1400, 2200);
    t.view.devicePixelRatio = 1;
    addTearDown(t.view.reset);
    await t.pumpWidget(UncontrolledProviderScope(
      container: f.container,
      child: MaterialApp(
        home: Scaffold(
          body: Consumer(
            builder: (context, ref, _) =>
                ElevatedButton(onPressed: () => pay(context, ref), child: const Text('Pay')),
          ),
        ),
      ),
    ));
    await t.tap(find.text('Pay'));
    await t.pumpAndSettle();
  }

  Future<void> turn() => Future<void>.delayed(Duration.zero);

  group('following the till', () {
    test('idle, item, quantity, second item, line taken away, empty', () async {
      final (f, p, _) = await start();
      final cart = f.container.read(cartProvider.notifier);
      await turn();
      expect(p.reads, 'Tulia | WELCOME');
      f.pricedCart();
      await turn();
      expect(p.reads, 'Sugar 1kg | 1 x 1,180      1,180');
      final id = f.container.read(cartProvider).lines.single.localId;
      cart.setQuantity(id, 3);
      await turn();
      expect(p.reads, 'Sugar 1kg | 3 x 1,180      3,540');
      cart.addProduct(sugar, piece, overridePrice: 500);
      await turn();
      expect(p.reads, 'Sugar 1kg | 1 x 500          500');
      cart.removeLine(f.container.read(cartProvider).selectedId!);
      await turn();
      expect(p.reads, 'TOTAL          3,540 |');
      cart.toggleVoid(id);
      await turn();
      expect(p.reads, 'Tulia | WELCOME');
    });

    test('picking a customer or a line, or a note, sends nothing', () async {
      final (f, p, _) = await start();
      f.pricedCart();
      await turn();
      final before = p.attempts;
      final cart = f.container.read(cartProvider.notifier);
      cart.setNotes('for Mr X');
      cart.setCustomer(walkIn);
      cart.select(f.container.read(cartProvider).lines.single.localId);
      await turn();
      expect(p.attempts, before);
    });

    test('a parked sale, sign-out and shift close clear to idle', () async {
      SharedPreferences.setMockInitialValues(_text);
      final p = _Platform();
      final app = _App();
      final c = ProviderContainer(overrides: [
        displayPlatformProvider.overrideWithValue(p),
        appControllerProvider.overrideWith(() => app),
      ]);
      addTearDown(c.dispose);
      await c.read(customerDisplayProvider).reload();
      final cart = c.read(cartProvider.notifier);
      Future<void> ring() async {
        cart.addProduct(sugar, piece, overridePrice: 500);
        await turn();
        expect(p.reads, startsWith('Sugar'));
      }

      await ring();
      cart.clearLines(); // what Hold does
      await turn();
      expect(p.reads, 'Tulia | WELCOME');
      for (final phase in [AppPhase.openShift, AppPhase.login]) {
        app.phase(AppPhase.register);
        cart.clearLines();
        await turn();
        await ring();
        app.phase(phase);
        await turn();
        expect(p.reads, 'Tulia | WELCOME');
      }
    });

    test('payment: total, discount, cancelled back to the basket', () async {
      final (f, p, d) = await start();
      f.pricedCart();
      await turn();
      final screen = Object();
      d.readyToPay(screen, 1180, 'TZS');
      await turn();
      expect(p.reads, 'TOTAL          1,180 |');
      d.readyToPay(screen, 1000, 'TZS');
      await turn();
      expect(p.reads, 'TOTAL          1,000 |');
      d.paymentClosed(screen);
      await turn();
      expect(p.reads, 'TOTAL          1,180 |');
    });

    test('paid: change; on account and complimentary say nothing of it', () async {
      final (_, p, d) = await start();
      Future<String> after(Receipt r) async {
        d.paid(r);
        await turn();
        return p.reads;
      }

      expect(await after(_receipt(1180, [_pay(TenderType.cash, 2000, 820)])),
          'PAID           2,000 | CHANGE           820');
      expect(await after(_receipt(1180, [_pay(TenderType.card, 1180)])),
          'PAID           1,180 | CHANGE             0');
      expect(await after(_receipt(1180, [_pay(TenderType.cash, 200)])), 'TOTAL          1,180 |');
      expect(await after(_receipt(1180, const [])), 'TOTAL          1,180 |');
      expect(await after(_receipt(1180, [_pay(TenderType.complimentary, 1180)])), 'THANK YOU |');
    });

    testWidgets('CHANGE stays 8 seconds, or until the next item', (t) async {
      final (f, p, d) = await start();
      d.paid(_receipt(1180, [_pay(TenderType.cash, 2000, 820)]));
      d.saleEnded();
      await t.pump(const Duration(seconds: 5));
      expect(p.reads, contains('CHANGE'));
      await t.pump(const Duration(seconds: 4));
      expect(p.reads, 'Tulia | WELCOME');
      d.paid(_receipt(1180, [_pay(TenderType.cash, 2000, 820)]));
      d.saleEnded();
      f.pricedCart();
      await t.pump(const Duration(seconds: 9));
      expect(p.reads, startsWith('Sugar'), reason: 'the old timer is gone');
      f.dispose();
    });

    test('numbers only: running total, blank while a line has no price', () async {
      final (f, p, _) = await start(prefs: {
        'cfg.display.enabled': true, 'cfg.display.port': 'COM3', 'cfg.display.kind': 'numbers',
      });
      String digits() => String.fromCharCodes(p.sent.last);
      await turn();
      expect(digits(), '\x1Bs0\x1BQA0\r');
      f.pricedCart();
      await turn();
      expect(digits(), '\x1Bs2\x1BQA1180\r');
      final cart = f.container.read(cartProvider.notifier)..addProduct(sugar, piece, fixedQuantity: 1);
      await turn();
      expect(digits(), '\x1Bs0\x0C');
      cart.setLinePricing(f.container.read(cartProvider).selectedId!,
          amount: 500, vatInclusive: true, vatFraction: 0, minorUnits: 0);
      await turn();
      expect(digits(), '\x1Bs2\x1BQA1680\r');
    });

    test('a Swahili till speaks Swahili, and its own text replaces the shop name', () async {
      addTearDown(() {
        TillLanguage.initial = const TillLanguage();
        L10n.setUiLanguage('en');
      });
      final (f, p, d) = await start(prefs: {..._text, 'cfg.display.idleText': 'Duka Letu'});
      expect(p.reads, 'Duka Letu | WELCOME');
      await f.container.read(tillLanguageProvider.notifier).set(const TillLanguage(screen: 'sw'));
      await turn();
      expect(p.reads, 'Duka Letu | KARIBU');
      d.readyToPay(d, 1180, 'TZS');
      await turn();
      expect(p.reads, 'JUMLA          1,180 |');
      d.paid(_receipt(1180, [_pay(TenderType.cash, 2000, 820)]));
      await turn();
      expect(p.reads, 'UMELIPA        2,000 | CHENJI           820');
    });
  });

  group('the other payment screens', () {
    testWidgets('offline: total, then change', (t) async {
      final (f, p, _) = await start();
      f.reachable = false;
      final offline = f.container.read(offlineControllerProvider.notifier);
      await offline.switchOffline();
      f.pricedCart();
      await open(t, f, openPaymentSheet);
      expect(p.reads, 'TOTAL          1,180 |');
      await t.tap(find.text('Complete offline sale'));
      await t.pumpAndSettle();
      expect(p.reads, 'PAID           1,180 | CHANGE             0');
      await offline.signedOut();
      await t.pumpWidget(const SizedBox());
      f.dispose();
    });

    testWidgets('restaurant: the bill total, idle when the cashier backs out', (t) async {
      final (f, p, _) = await start();
      f.container.read(cartProvider.notifier).start(customer: walkIn, currency: 'TZS');
      final order = RestaurantOrder.fromJson(const {'id': '1', 'uid': 'O1', 'orderNumber': 'R-1', 'lines': []});
      await open(t, f,
          (c, r) => openRestaurantPaymentSheet(c, r, RestaurantCheckout(order: order, total: 42500)));
      expect(p.reads, 'TOTAL         42,500 |');
      await t.tap(find.byIcon(Icons.close).first);
      await t.pumpAndSettle();
      expect(p.reads, 'Tulia | WELCOME');
      f.dispose();
    });
  });

  group('the register goes away while the receipt is being stored', () {
    for (final restaurant in [false, true]) {
      for (final prefs in [_text, <String, Object>{}]) {
        testWidgets('${restaurant ? 'restaurant' : 'shop'}, display ${prefs.isEmpty ? 'off' : 'on'}: no error',
            (t) async {
          final journal = _SlowJournal();
          final (f, _, _) = await start(prefs: prefs, journal: journal);
          f.pricedCart();
          final order =
              RestaurantOrder.fromJson(const {'id': '1', 'uid': 'O1', 'orderNumber': 'R-1', 'lines': []});
          await open(
              t,
              f,
              (c, r) => restaurant
                  ? openRestaurantPaymentSheet(c, r, RestaurantCheckout(order: order, total: 1180))
                  : openPaymentSheet(c, r));
          await t.enterText(find.byType(EditableText).first, '2000');
          await t.pump();
          await t.tap(find.text('Complete sale'));
          await t.pumpAndSettle();
          expect(find.text('Complete sale'), findsNothing, reason: 'paid, waiting for the store');
          await t.pumpWidget(const SizedBox()); // signed out from elsewhere
          journal.gate.complete();
          await t.pump();
          expect(t.takeException(), isNull);
          await t.pump(const Duration(seconds: 9));
          f.dispose();
        });
      }
    }
  });

  group('an unfinished sale settled later', () {
    for (final verdict in ['POSTED', 'NEVER_POSTED']) {
      testWidgets('$verdict: shows paid and change, then the basket', (t) async {
        final (f, p, _) = await start(sales: _Sales()..verdict = verdict);
        await f.container.read(pendingSaleStoreProvider).save(PendingSale(
            txnId: 'T', sessionUid: 'SESS1', body: const {}, startedAt: DateTime.now(),
            amount: 1180, currency: 'TZS', tenderedAmount: 2000));
        await open(t, f, resolvePendingSale);
        await t.tap(find.text(L10n.en.pendingCheckSale));
        await t.pumpAndSettle();
        if (verdict == 'NEVER_POSTED') {
          await t.tap(find.text(L10n.en.pendingComplete));
          await t.pumpAndSettle();
        }
        expect(p.reads, 'PAID           2,000 | CHANGE           820');
        Navigator.of(t.element(find.textContaining('SI-1').first)).pop();
        await t.pumpAndSettle();
        await t.pump(const Duration(seconds: 9));
        expect(p.reads, 'Tulia | WELCOME');
        f.dispose();
      });
    }

    testWidgets('a basket already rung up comes back after the change', (t) async {
      final (f, p, d) = await start();
      f.pricedCart();
      await t.pump();
      d.paid(_receipt(500, [_pay(TenderType.cash, 500)]));
      d.saleEnded();
      await t.pump(const Duration(seconds: 9));
      expect(p.reads, 'TOTAL          1,180 |');
      f.dispose();
    });
  });

  group('Setup saved while the test is still running', () {
    Future<_Platform> saveDuringTest(WidgetTester t, DisplaySettings saved, {bool twice = false}) async {
      final (f, p, d) = await start();
      await t.pump();
      p.mode = _Mode.hangs;
      final testing = d.test(const DisplaySettings(enabled: true, port: 'COM5'));
      await t.pump(const Duration(milliseconds: 100));
      final cfg = await AppConfig.load();
      cfg.customerDisplay = saved;
      await cfg.save();
      final saving = [d.reload(), if (twice) d.reload()];
      await t.pump(const Duration(seconds: 1));
      p.mode = _Mode.works;
      for (var i = 0; i < 15; i++) {
        await t.pump(const Duration(seconds: 1));
      }
      await testing;
      await Future.wait(saving);
      addTearDown(f.dispose);
      return p;
    }

    for (final twice in [false, true]) {
      testWidgets('another port${twice ? ', saved twice' : ''}: one port is held, the saved one', (t) async {
        final p = await saveDuringTest(
            t,
            const DisplaySettings(enabled: true, port: 'COM7', kind: DisplayKind.textCd5220, baud: 9600),
            twice: twice);
        expect(p.links.where((l) => !l.closed).map((l) => l.port), ['COM7']);
      });
    }

    testWidgets('switched off: it stays off', (t) async {
      final p = await saveDuringTest(t, const DisplaySettings());
      expect(p.links.where((l) => !l.closed), isEmpty);
    });
  });

  group('the last total is not left lit', () {
    const off = {
      DisplayKind.numbers: [0x1B, 0x73, 0x30, 0x0C],
      DisplayKind.textCd5220: [0x0C],
    };
    for (final kind in off.keys) {
      Map<String, Object> prefs() => {..._text, 'cfg.display.kind': kind.name};

      testWidgets('${kind.name}: switched off in Setup', (t) async {
        final (f, p, d) = await start(prefs: prefs());
        d.readyToPay(d, 1180, 'TZS');
        await t.pump();
        final cfg = await AppConfig.load();
        cfg.customerDisplay = const DisplaySettings();
        await cfg.save();
        await d.reload();
        expect(p.sent.last, off[kind]);
        f.dispose();
      });

      testWidgets('${kind.name}: the app is closed', (t) async {
        final (f, p, d) = await start(prefs: prefs());
        d.readyToPay(d, 1180, 'TZS');
        await t.pump();
        expect(await t.binding.handleRequestAppExit(), AppExitResponse.exit);
        expect(p.sent.last, off[kind]);
        expect(p.links.last.closed, isTrue);
        f.dispose();
      });
    }

    testWidgets('a stuck display does not hold up closing the app', (t) async {
      final (f, _, d) = await start(mode: _Mode.hangs);
      d.readyToPay(d, 1180, 'TZS');
      AppExitResponse? answer;
      unawaited(t.binding.handleRequestAppExit().then((r) => answer = r));
      await t.pump(const Duration(milliseconds: 300));
      await t.pump();
      expect(answer, AppExitResponse.exit);
      f.dispose();
    });
  });

  group('off, or not Windows', () {
    for (final (name, prefs, supported) in [
      ('off', <String, Object>{..._text, 'cfg.display.enabled': false}, true),
      ('no port chosen', <String, Object>{..._text, 'cfg.display.port': ''}, true),
      ('never set up', <String, Object>{}, true),
      ('not Windows', _text, false),
    ]) {
      test('$name: no port is opened', () async {
        final (f, p, d) = await start(prefs: prefs, platform: _Platform(supported: supported));
        f.pricedCart();
        d.readyToPay(d, 1180, 'TZS');
        d.paid(_receipt(1180, [_pay(TenderType.cash, 1180)]));
        d.saleEnded();
        await turn();
        expect(p.links, isEmpty);
      });
    }

    test('turning it off, or changing the port, releases the port', () async {
      final (f, p, d) = await start();
      final cfg = await AppConfig.load();
      cfg.customerDisplay = cfg.customerDisplay.copyWith(port: 'COM5');
      await cfg.save();
      await d.reload();
      expect(p.links.map((l) => (l.port, l.closed)), [('COM3', true), ('COM5', false)]);
      cfg.customerDisplay = cfg.customerDisplay.copyWith(enabled: false);
      await cfg.save();
      await d.reload();
      expect(p.links.last.closed, isTrue);
      final before = p.attempts;
      f.pricedCart();
      await turn();
      expect(p.attempts, before);
    });
  });

  group('a display that misbehaves', () {
    testWidgets('hangs: one frame is out, only the newest waits', (t) async {
      final (f, p, d) = await start(mode: _Mode.hangs);
      final watch = Stopwatch()..start();
      final cart = f.container.read(cartProvider.notifier);
      f.pricedCart();
      for (var i = 0; i < 500; i++) {
        cart.addProduct(sugar, piece);
        await t.pump();
      }
      expect(p.attempts, 1);
      expect(f.container.read(cartProvider).lines.single.quantity, 501);
      expect(watch.elapsed, lessThan(const Duration(seconds: 5)));
      final closing = d.reload; // a stuck close may not hold up a settings change
      final cfg = await AppConfig.load();
      cfg.customerDisplay = const DisplaySettings();
      await cfg.save();
      var done = false;
      unawaited(closing().then((_) => done = true));
      await t.pump(const Duration(seconds: 3));
      await t.pump();
      expect(done, isTrue);
    });

    for (final mode in [_Mode.fails, _Mode.throws]) {
      testWidgets('${mode.name}: retried quietly, then shows what is current', (t) async {
        final (f, p, d) = await start();
        await t.pump();
        p.mode = mode; // unplugged mid-sale
        f.pricedCart();
        await t.pump();
        d.readyToPay(d, 1180, 'TZS');
        await t.pump();
        final tried = p.attempts;
        await t.pump(const Duration(milliseconds: 1900));
        expect(p.attempts, tried, reason: 'no hammering between tries');
        for (var i = 0; i < 60; i++) {
          await t.pump(const Duration(seconds: 1));
        }
        expect(p.attempts - tried, inInclusiveRange(3, 6));
        p.mode = _Mode.works; // plugged back in
        await t.pump(const Duration(seconds: 15));
        expect(p.reads, 'TOTAL          1,180 |');
        f.dispose();
      });
    }

    for (final mode in _Mode.values) {
      testWidgets('a whole cash sale goes through while the display ${mode.name}', (t) async {
        t.view.physicalSize = const Size(1400, 900);
        t.view.devicePixelRatio = 1;
        addTearDown(t.view.reset);
        final (f, p, _) = await start(mode: mode);
        f.pricedCart();
        await t.pumpWidget(UncontrolledProviderScope(
          container: f.container,
          child: MaterialApp(
            home: Scaffold(
              body: Consumer(
                builder: (context, ref, _) => ElevatedButton(
                    onPressed: () => openPaymentSheet(context, ref), child: const Text('Pay')),
              ),
            ),
          ),
        ));
        await t.tap(find.text('Pay'));
        await t.pumpAndSettle();
        if (mode == _Mode.works) expect(p.reads, 'TOTAL          1,180 |');
        await t.enterText(find.byType(EditableText).first, '2000');
        await t.pump();
        final before = p.sent.length;
        await t.tap(find.text('Complete sale'));
        await t.pumpAndSettle();
        // Straight from the total to the change, with no zero in between.
        if (mode == _Mode.works) expect(p.sent.length, before + 1);
        expect(find.textContaining('SI-1'), findsWidgets, reason: 'the receipt is up');
        expect(f.container.read(cartProvider).isEmpty, isTrue);
        if (mode == _Mode.works) {
          expect(p.reads, 'PAID           2,000 | CHANGE           820');
        }
        Navigator.of(t.element(find.textContaining('SI-1').first)).pop();
        await t.pumpAndSettle();
        await t.pump(const Duration(seconds: 9));
        if (mode == _Mode.works) expect(p.reads, 'Tulia | WELCOME');
        await t.pumpWidget(const SizedBox());
        f.dispose();
        await t.pump(const Duration(seconds: 3));
      });
    }
  });

  group('settings', () {
    test('a till set up before displays existed reads as off and keeps its settings', () async {
      SharedPreferences.setMockInitialValues(
          {'cfg.baseHost': 'http://erp:8081', 'cfg.receiptPrinterName': 'EPSON', 'cfg.kickDrawer': true});
      final cfg = await AppConfig.load();
      expect(cfg.customerDisplay, const DisplaySettings());
      expect((cfg.customerDisplay.kind, cfg.customerDisplay.baud), (DisplayKind.numbers, 2400));
      const chosen = DisplaySettings(
          enabled: true, port: 'COM7', kind: DisplayKind.textEscPos, baud: 19200, lights: false, idleText: 'Duka');
      cfg.customerDisplay = chosen;
      await cfg.save();
      final back = await AppConfig.load();
      expect(back.customerDisplay, chosen);
      expect((back.baseHost, back.receiptPrinterName, back.kickDrawer), ('http://erp:8081', 'EPSON', true));
    });

    test('unknown stored values fall back', () async {
      SharedPreferences.setMockInitialValues({'cfg.display.kind': 'hologram', 'cfg.display.baud': 7});
      final d = (await AppConfig.load()).customerDisplay;
      expect((d.kind, d.baud), (DisplayKind.numbers, 2400));
    });

    Future<_Platform> openSetup(WidgetTester t, {_Platform? platform}) async {
      SharedPreferences.setMockInitialValues({});
      t.view.physicalSize = const Size(1200, 2400);
      t.view.devicePixelRatio = 1;
      addTearDown(t.view.reset);
      final p = platform ?? _Platform();
      await t.pumpWidget(ProviderScope(
        overrides: [displayPlatformProvider.overrideWithValue(p)],
        child: MaterialApp(
          home: Scaffold(
            body: Consumer(
              builder: (context, ref, _) => TextButton(
                  onPressed: () => showSetupDialog(context, ref), child: const Text('setup')),
            ),
          ),
        ),
      ));
      await t.tap(find.text('setup'));
      await t.pumpAndSettle();
      return p;
    }

    Future<void> tap(WidgetTester t, Finder f) async {
      await t.ensureVisible(f);
      await t.pumpAndSettle();
      await t.tap(f);
      await t.pumpAndSettle();
    }

    testWidgets('Setup: choose, test, save', (t) async {
      final p = await openSetup(t);
      final en = L10n.en;
      expect(find.text(en.displayTest), findsNothing, reason: 'off by default');
      await tap(t, find.text(en.displayEnable));
      expect(find.text(en.displayKindNumbers), findsOneWidget);
      expect(find.text('2400'), findsOneWidget);

      await tap(t, find.text(en.commonSave));
      expect(find.text(en.displayChoosePort), findsOneWidget, reason: 'no port yet: not saved');

      await tap(t, find.text(en.displayPortNone));
      await tap(t, find.text('COM5').last);
      await tap(t, find.text(en.displayTest));
      expect(p.sent.single, displayBytes(DisplayKind.numbers, const DisplayTest()));
      expect(p.links.single.closed, isTrue, reason: 'the test gives the port back');
      expect(find.text(en.displayTestSentNumbers('COM5')), findsOneWidget);

      p.mode = _Mode.hangs;
      await t.ensureVisible(find.text(en.displayTest));
      await t.tap(find.text(en.displayTest));
      await t.pump(const Duration(seconds: 5));
      await t.pump(const Duration(seconds: 2));
      await t.pumpAndSettle();
      expect(find.text(en.displayTestFailed('COM5')), findsOneWidget);
      p.mode = _Mode.works;

      await tap(t, find.text(en.displayKindNumbers));
      await tap(t, find.text(en.displayKindText).last);
      expect(find.text('9600'), findsOneWidget, reason: 'the usual speed follows the type');
      expect(find.text('CD5220'), findsOneWidget);
      await tap(t, find.text(en.commonSave));
      expect(find.text(en.setupTitle), findsNothing);
      expect((await AppConfig.load()).customerDisplay,
          const DisplaySettings(enabled: true, port: 'COM5', kind: DisplayKind.textCd5220, baud: 9600));
      expect(p.links.last.closed, isFalse, reason: 'running from now on, no restart');
      await t.pumpWidget(const SizedBox());
      await t.pump(const Duration(seconds: 10));
    });

    testWidgets('Setup hides it where it cannot work', (t) async {
      await openSetup(t, platform: _Platform(supported: false));
      expect(find.text(L10n.en.displayEnable), findsNothing);
      expect(find.text(L10n.en.setupPrinter), findsOneWidget);
    });
  });
}
