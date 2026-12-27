// ERP ADR-0085 D on screen: the restaurant register on the main till while the
// server is unreachable, when it comes back, and on every other device.
import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/features/payment/payment_sheet.dart';
import 'package:pos_app/features/register/register_screen.dart';
import 'package:pos_app/features/register/restaurant_register.dart';
import 'package:pos_app/features/offline/sync_sheet.dart';
import 'package:pos_app/features/offline/offline_widgets.dart';
import 'package:pos_app/features/restaurant/restaurant_dialogs.dart';
import 'package:pos_app/features/restaurant/restaurant_printing.dart';
import 'package:pos_app/l10n/app_localizations_sw.dart';
import 'package:pos_app/models/restaurant.dart';
import 'package:pos_app/features/session/session_menu.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/auth.dart';
import 'package:pos_app/models/context.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/pos.dart';
import 'package:pos_app/offline/blob_store.dart';
import 'package:pos_app/offline/offline_catalog.dart';
import 'package:pos_app/offline/offline_controller.dart';
import 'package:pos_app/offline/offline_providers.dart';
import 'package:pos_app/offline/offline_queue.dart';
import 'package:pos_app/offline/offline_restaurant.dart';
import 'package:pos_app/offline/restaurant_floor.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/providers.dart';
import 'package:pos_app/state/receipt_journal.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'support/offline_fixtures.dart';
import 'support/restaurant_offline_fixtures.dart';

PosTill _till(bool? main) => PosTill.fromJson({
      ...till().toJson(),
      'restaurantOfflineMain': ?main,
    });

AppData _app(PosTill t, {bool waiter = false}) => AppData(
      phase: AppPhase.register,
      mode: BusinessMode.restaurant,
      me: Me(
        uid: 'U1',
        username: 'asha',
        displayName: 'Asha',
        isRoot: false,
        activeCompanyUid: 'CO1',
        activeBranchUid: 'BR1',
        permissions: waiter
            ? const {Perms.restaurantOrderManage}
            : const {
                Perms.saleCreate,
                Perms.sessionOpen,
                Perms.sessionClose,
                Perms.restaurantOrderManage,
                Perms.restaurantOrderVoid,
              },
      ),
      context: PosContext(
        organisationUid: 'ORG1',
        company: Company(id: '10', uid: 'CO1', name: 'Test Co'),
        branch: Branch(
            id: '20',
            uid: 'BR1',
            companyId: '10',
            companyUid: 'CO1',
            code: 'MAIN',
            name: 'Main',
            isDefault: true,
            status: 'ACTIVE'),
      ),
      shift: waiter ? null : shift('SESS1'),
      cashierId: 'U1',
      defaultCustomer: walkInGuest,
      unitsByUid: {'U-PLT': plate},
      currency: 'TZS',
      vatRates: const {'STANDARD': 0.18},
      till: waiter ? null : t,
    );

/// The till with its stores, its server, and whether the line works.
class _Bench {
  _Bench({bool? main = true, this.waiter = false}) : till = _till(main);
  final PosTill till;
  final bool waiter;
  final server = FloorServer();
  final queue = OfflineQueue(MemoryBlobStore(), TestCipher());
  final floorStore = MemoryBlobStore();
  late final floor = RestaurantFloorCache(floorStore, TestCipher());
  final catalog = OfflineCatalog(MemoryBlobStore());
  bool reachable = true;
  late final ProviderContainer box;

  OfflineController get ctrl => box.read(offlineControllerProvider.notifier);
  OfflineState get state => box.read(offlineControllerProvider);
  OfflineRestaurantDesk get desk => box.read(offlineRestaurantProvider);

  Future<void> start() async {
    await catalog.save(menuSnapshot(till: waiter ? null : till));
    box = ProviderContainer(overrides: [
      appControllerProvider.overrideWith(() => StubApp(_app(till, waiter: waiter))),
      apiClientProvider.overrideWithValue(server),
      offlineQueueProvider.overrideWithValue(queue),
      offlineCatalogProvider.overrideWithValue(catalog),
      restaurantFloorProvider.overrideWithValue(floor),
      reachabilityProbeProvider
          .overrideWithValue(() async => reachable ? const Duration(milliseconds: 40) : null),
    ]);
    box.read(cartProvider.notifier).start(customer: walkInGuest, currency: 'TZS');
    await ctrl.signedIn();
  }

  /// The internet goes, and the cashier switches the till offline.
  Future<void> cutOff() async {
    server.down = true;
    reachable = false;
    await ctrl.switchOffline();
  }

  void lineBack() {
    server.down = false;
    reachable = true;
  }
}

late _Bench _b;

Future<void> _settle(WidgetTester t, [int frames = 14]) async {
  for (var i = 0; i < frames; i++) {
    await t.pump(const Duration(milliseconds: 60));
  }
}

Future<void> _pump(WidgetTester t, _Bench b,
    {Size size = const Size(1280, 900), String lang = 'en', Widget? child}) async {
  _b = b;
  t.view.physicalSize = size;
  t.view.devicePixelRatio = 1;
  addTearDown(t.view.reset);
  L10n.setUiLanguage(lang);
  await b.start();
  await t.pumpWidget(UncontrolledProviderScope(
    container: b.box,
    child: MaterialApp(
      locale: Locale(lang),
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: Scaffold(body: child ?? const RestaurantRegister()),
    ),
  ));
  await _settle(t);
}

Future<void> _end(WidgetTester t) async {
  await t.pumpWidget(const SizedBox());
  await _b.ctrl.signedOut();
  await t.pump(const Duration(seconds: 20));
  _b.box.dispose();
}

Future<void> _tap(WidgetTester t, Finder f) async {
  await t.ensureVisible(f);
  await t.pump();
  await t.tap(f);
  await _settle(t);
}

Future<void> _menuItem(WidgetTester t, String item) async {
  await _tap(t, find.byType(PopupMenuButton<String>).last);
  await _tap(t, find.text(item).last);
}

/// The stations without a printer are told by staff: [stations] is read out, and
/// it stays until OK is pressed.
Future<void> _told(WidgetTester t, List<String> stations, String why) async {
  final dialog = find.byType(AlertDialog);
  expect(find.descendant(of: dialog, matching: find.text(why)), findsOneWidget);
  for (final s in stations) {
    expect(find.descendant(of: dialog, matching: find.text(s)), findsOneWidget);
  }
  await t.pump(const Duration(minutes: 2));
  await t.tapAt(const Offset(5, 5));
  await _settle(t);
  await t.binding.handlePopRoute();
  await _settle(t);
  expect(find.text(why), findsOneWidget, reason: 'only OK closes it');
  await _tap(t, find.descendant(of: dialog, matching: find.text(L10n.ui.commonOk)));
  expect(dialog, findsNothing);
}

/// Lets the toasts go, so the next one is not mistaken for the last.
Future<void> _toastsGone(WidgetTester t) async {
  await t.pump(const Duration(seconds: 8));
  await _settle(t);
}

void main() {
  setUp(() {
    SharedPreferences.setMockInitialValues({});
    PrintedSlips.instance.clear();
  });
  tearDown(() => L10n.setUiLanguage('en'));

  testWidgets('the floor is saved every 20 seconds, also with an order open', (t) async {
    final b = _Bench();
    await _pump(t, b);
    int reads() => b.server.calls.where((c) => c.path == '/restaurant/category-routes').length;
    expect(reads(), 1);
    await _tap(t, find.text('Table 2').first);
    expect(find.text('Pilau'), findsWidgets);
    b.server.answers['/restaurant/orders'] = [
      serverOrder(),
      serverOrder(more: {'uid': 'O7', 'orderNumber': 'ORD-0007', 'tableUid': 'T1'}),
    ];
    await t.pump(const Duration(seconds: 21));
    await _settle(t);
    expect(reads(), 2);
    expect([for (final o in b.floor.snapshot.orders) o['uid']], ['O1', 'O7']);
    await _end(t);
  });

  testWidgets('a till that is not the main one saves nothing', (t) async {
    final b = _Bench(main: false);
    await _pump(t, b);
    await t.pump(const Duration(seconds: 21));
    await _settle(t);
    expect(b.floor.snapshot.savedAt, isNull);
    await _end(t);
  });

  testWidgets('order, send, bill and pay with a tip, without internet', (t) async {
    final b = _Bench();
    await _pump(t, b);
    await b.cutOff();
    await _settle(t);
    b.server.calls.clear();

    await _tap(t, find.text('Table 2').first);
    await _tap(t, find.text('Juice').first);
    expect(b.queue.snapshot.orders.single.lines.single.productName, 'Juice');
    await _tap(t, find.text('Send (1)'));
    await _told(t, ['Bar: 1 x Juice'],
        'Bar has no printer on this till. Tell them this order yourself.');

    await _tap(t, find.text('PAY'));
    // 14,160 + 7,080 of food, 10% charge.
    expect(find.text('Payment — OFFLINE'), findsOneWidget);
    expect(find.text('23,364.00'), findsWidgets);
    expect(find.text('Service charge 10%'), findsOneWidget);
    await _tap(t, find.byKey(const ValueKey('offline-discount')));
    expect(find.text('This needs a manager and the internet.'), findsOneWidget);
    await _toastsGone(t);
    await _tap(t, find.byKey(const Key('pay-tip')));
    final tip = find.descendant(of: find.byType(AlertDialog), matching: find.byType(TextField));
    await t.enterText(tip.first, '2000');
    await _settle(t);
    await _tap(t, find.text('Save'));
    await _tap(t, find.text('Complete offline sale'));

    final sale = b.queue.snapshot.sales.single;
    expect(sale.grossTotal, 23364);
    expect(sale.restaurant!.tips.single.amount, 2000);
    expect(sale.restaurant!.serviceChargeAmount, 2124);
    expect(b.queue.snapshot.orders.single.paid, isTrue);
    expect(find.textContaining('*** OFFLINE SALE ***'), findsOneWidget);
    final receipt = (await ReceiptJournal().recent()).first;
    expect(receipt.invoice.offlineNumber, sale.offlineNumber);
    expect(receipt.invoice.vatTotalAmount, 3564);
    // Not one request about the restaurant left the till.
    expect(b.server.calls.where((c) => c.path.contains('/restaurant/orders')), isEmpty);
    await _end(t);
  });

  for (final lang in ['en', 'sw']) {
    testWidgets('keyed in online, the line drops, Send: sent once, also after the sync ($lang)',
        (t) async {
      final b = _Bench();
      b.server.onPost = (path, body) => path == '/restaurant/orders/uid/O1/lines'
          ? orderWithUnsent([unsentLine('L13', '102', 'Juice')])
          : null;
      await _pump(t, b, lang: lang);
      final s = L10n.ui;
      await _tap(t, find.text('Table 2').first);
      // The online menu is not part of this bench; the call is the menu's own.
      await b.box
          .read(restaurantServiceProvider)
          .addItem('O1', productId: '102', unitId: '11');
      await b.cutOff();
      await _settle(t);

      expect(find.text(s.restRegSendCount(1)), findsOneWidget);
      await _tap(t, find.text(s.restRegSendCount(1)));
      final line = b.queue.snapshot.orders.single.lines.single;
      expect(line.uid, 'L13');
      expect(line.sent, isTrue);
      expect(find.text(s.restRegSendCount(1)), findsNothing);
      await _told(t, ['Bar: 1 x Juice'], s.restOffStationNoPrinter(1, 'Bar'));

      b.lineBack();
      await b.ctrl.probe();
      await _tap(t, find.text(s.restRegFloor).first);
      await _settle(t, 30);
      expect(b.queue.snapshot.orders, isEmpty);
      final wire = b.server.syncs.last['restaurantOrders'][0];
      expect(wire['orderUid'], 'O1');
      expect(wire['lines'].single['uid'], 'L13');
      expect(wire['lines'].single['sentAt'], isNotNull);
      expect(b.server.calls.where((c) => c.path.endsWith('/send')), isEmpty);
      await _end(t);
    });
  }

  testWidgets('no answer to an add, the till goes offline: the item is there, sent and synced once',
      (t) async {
    final b = _Bench();
    final server = LineServer(b.server);
    await _pump(t, b);
    await _tap(t, find.text('Table 2').first);
    final svc = b.box.read(restaurantServiceProvider);
    await svc.addItem('O1', productId: '101', unitId: '11');
    server.loseAnswer = true;
    await expectLater(svc.addItem('O1', productId: '102', unitId: '11'), throwsA(anything));
    await b.cutOff();
    await _settle(t);
    final s = L10n.ui;
    await _tap(t, find.text(s.restRegSendCount(2)));
    await _told(t, ['Kitchen: 1 x Pilau', 'Bar: 1 x Juice'],
        'Kitchen and Bar have no printer on this till. Tell them this order yourself.');
    b.lineBack();
    await b.ctrl.probe();
    await _tap(t, find.text(s.restRegFloor).first);
    await _settle(t, 30);
    expect(b.queue.snapshot.orders, isEmpty);
    expect(server.of('102').single.$2, 'SENT');
    expect(server.of('101').map((l) => l.$2), ['SENT', 'SENT']);
    await _end(t);
  });

  testWidgets('equal unsent items are one row; minus lowers the last line', (t) async {
    final b = _Bench();
    b.server.answers['/restaurant/orders'] = [
      orderWithUnsent([
        unsentLine('L11', '102', 'Juice'),
        unsentLine('L12', '102', 'Juice', quantity: 2),
        unsentLine('L13', '102', 'Juice', more: {'note': 'Cold'}),
      ])
    ];
    await _pump(t, b);
    await b.cutOff();
    await _settle(t);
    await _tap(t, find.text('Table 2').first);
    expect(find.text(L10n.ui.restRegSendCount(2)), findsOneWidget);
    expect(find.text('3'), findsOneWidget);
    // Added here: on the same row, and the one that can go again.
    await _tap(t, find.text('Juice').first);
    expect(find.text('4'), findsOneWidget);
    await _tap(t, find.byIcon(Icons.remove).first);
    expect(find.text('3'), findsOneWidget);
    expect(b.desk.get('O1').lines.map((l) => l.uid), ['L10', 'L11', 'L12', 'L13']);
    await _end(t);
  });

  testWidgets('refused before any question is asked', (t) async {
    final b = _Bench();
    await _pump(t, b);
    await b.cutOff();
    await _settle(t);
    await _tap(t, find.text('Table 2').first);
    const manager = 'This needs a manager and the internet.';
    const no = 'Not possible without internet.';
    for (final (item, text) in [
      ('Cancel order', manager),
      ('Remove service charge', manager),
      ('Split the bill…', no),
      ('Merge another order into this…', no),
      ('Move to another table', no),
      ('Transfer to another waiter…', no),
    ]) {
      await _menuItem(t, item);
      expect(find.text(text), findsOneWidget, reason: item);
      expect(find.byType(AlertDialog), findsNothing, reason: item);
      await _toastsGone(t);
    }
    await _tap(t, find.text('Void'));
    expect(find.text(manager), findsOneWidget);
    expect(find.byType(AlertDialog), findsNothing);
    expect(b.queue.snapshot.orders, isEmpty);
    await _toastsGone(t);
    await _end(t);
  });

  testWidgets('the waiter is picked by name, without a PIN, and the order says so', (t) async {
    SharedPreferences.setMockInitialValues({
      'cfg.waiterPrompt': 'newOrder',
      'cfg.askWaiter': true,
      'cfg.waiters': jsonEncode([
        {'uid': 'U9', 'name': 'Baraka', 'username': 'baraka'}
      ]),
    });
    final b = _Bench();
    await _pump(t, b);
    await b.cutOff();
    await _settle(t);
    await _tap(t, find.text('New takeaway'));
    expect(find.text('Baraka'), findsWidgets);
    expect(find.byType(TextField).evaluate().where((e) => (e.widget as TextField).obscureText),
        isEmpty);
    await _tap(t, find.text('Baraka').last);
    final o = b.queue.snapshot.orders.single;
    expect(o.waiterUid, 'U9');
    expect(o.waiterName, 'Baraka');
    expect(o.waiterUnconfirmed, isTrue);
    await _end(t);
  });

  testWidgets('the read-out groups taps and says notes and add-ons; it fits small screens',
      (t) async {
    addTearDown(t.view.reset);
    PrepSlip slip(String station, List<PrepSlipLine> lines) => PrepSlip(
        isVoid: false, stationUid: station, stationName: station, printerPort: 9100,
        orderNumber: 'ORD-0042', takeaway: false, tableName: '4', round: 1, reprint: false,
        byName: 'Asha', lines: lines);
    PrepSlipLine item(String name, {String? note, bool addOn = false}) =>
        PrepSlipLine(productName: name, quantity: 1, note: note, addOn: addOn);
    final slips = [
      slip('KITCHEN', [item('Burger', note: 'no onion'), item('Cheese', addOn: true)]),
      slip('GRILL', [item('Ribs')]),
      slip('BARISTA', [for (var i = 0; i < 2; i++) item('Latte')]),
    ];
    for (final (lang, why, where) in [
      ('en', 'KITCHEN, GRILL and BARISTA have no printer on this till. '
          'Tell them this order yourself.', 'Table 4 · ORD-0042'),
      ('sw', 'KITCHEN, GRILL na BARISTA hazina printa kwenye kaunta hii. '
          'Waambie oda hii mwenyewe.', 'Meza 4 · ORD-0042'),
    ]) {
      t.view.physicalSize = const Size(360, 700);
      t.view.devicePixelRatio = 1;
      L10n.setUiLanguage(lang);
      await t.pumpWidget(MaterialApp(
        key: ValueKey(lang),
        locale: Locale(lang),
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: Builder(
            builder: (context) => TextButton(
                onPressed: () => showTellStations(context, slips), child: const Text('go'))),
      ));
      await _settle(t);
      await _tap(t, find.text('go'));
      expect(find.text(where), findsOneWidget);
      expect(t.takeException(), isNull);
      await _told(t, ['KITCHEN: 1 x Burger (no onion)\n+ 1 x Cheese', 'GRILL: 1 x Ribs',
          'BARISTA: 2 x Latte'], why);
    }
    expect(AppLocalizationsSw().restOffStationNoPrinter(1, 'BARISTA'),
        'BARISTA haina printa kwenye kaunta hii. Waambie oda hii mwenyewe.');
  });

  testWidgets('a printer that fails offline: stays, with what to tell the station', (t) async {
    final slip = PrepSlip(
        isVoid: false, stationUid: 'S1', stationName: 'KITCHEN', printerPort: 9100,
        orderNumber: 'ORD-0042', takeaway: false, tableName: '4', round: 1, reprint: false,
        byName: 'Asha', lines: [PrepSlipLine(productName: 'Burger', quantity: 1)]);
    await t.pumpWidget(MaterialApp(
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: Builder(
          builder: (context) => TextButton(
              onPressed: () => showSlipFailures(
                  context, [SlipFailure(slip, 'Printer off.')], (_) async => null,
                  offline: true),
              child: const Text('go'))),
    ));
    await _tap(t, find.text('go'));
    await t.tapAt(const Offset(5, 5));
    await _settle(t);
    expect(find.text('KITCHEN: 1 x Burger'), findsOneWidget);
    expect(find.text('Printer off.'), findsOneWidget);
    await _tap(t, find.text(L10n.ui.commonReprint));
    expect(find.text(L10n.ui.restDlgPrinted), findsOneWidget);
    await _tap(t, find.text(L10n.ui.commonDone));
    expect(find.byType(AlertDialog), findsNothing);
  });

  group('back online (D-4)', () {
    testWidgets('saved with a remark: staff see it until they close it', (t) async {
      final b = _Bench();
      await _pump(t, b,
          child: const Column(children: [OfflineStatusStrip(), Expanded(child: RestaurantRegister())]));
      await b.cutOff();
      await b.desk.addItem('O1', productId: '102', unitId: '11');
      const said = 'Juice: the till had 1, the server has 2 and kept it.';
      b.server.onSync = (body) async {
        final a = await FloorServer.takeAll(body);
        (a['restaurantOrders'] as List).first['message'] = said;
        return a;
      };
      b.lineBack();
      await b.ctrl.probe();
      await _settle(t, 30);
      expect(b.queue.snapshot.orders, isEmpty);
      expect(b.state.floorLocked, isFalse);
      expect(find.text(L10n.ui.restOffNotesCount(1)), findsOneWidget);
      showOfflineSyncSheet(t.element(find.byType(RestaurantRegister)));
      await _settle(t);
      expect(find.text(said), findsOneWidget);
      expect(find.textContaining('ORD-0100 · Table 2'), findsOneWidget);
      await _tap(t, find.byKey(const ValueKey('order-note-ORD-0100')));
      expect(find.text(said), findsNothing);
      expect(b.queue.snapshot.orderNotes, isEmpty);
      await _end(t);
    });

    testWidgets('locked until the orders are on the server, then the floor opens', (t) async {
      final b = _Bench();
      await _pump(t, b);
      await b.cutOff();
      await _settle(t);
      await _tap(t, find.text('Table 1').first);
      await _tap(t, find.descendant(of: find.byType(AlertDialog), matching: find.text('2')));
      await _tap(t, find.text('Juice').first);
      expect(b.queue.snapshot.orders, hasLength(1));

      final gate = Completer<void>();
      b.server.onSync = (body) async {
        await gate.future;
        b.server.answers['/restaurant/orders'] = [
          serverOrder(),
          serverOrder(more: {'uid': 'SRV-O1', 'orderNumber': 'ORD-0100', 'tableUid': 'T1'}),
        ];
        return FloorServer.takeAll(body);
      };
      b.lineBack();
      await b.ctrl.probe();
      await _settle(t);
      expect(b.state.offline, isTrue, reason: 'an order is on screen');
      await _tap(t, find.text('Floor').first);
      expect(b.state.offline, isFalse);
      expect(find.text('Sending orders'), findsOneWidget);
      expect(find.text('Table 1'), findsNothing);

      gate.complete();
      await _settle(t, 30);
      expect(find.text('Sending orders'), findsNothing);
      expect(find.text('Table 1'), findsWidgets);
      expect(find.textContaining('ORD-0100'), findsWidgets);
      expect(b.queue.snapshot.orders, isEmpty);
      expect(b.server.syncs, hasLength(1));
      await _end(t);
    });

    testWidgets('no answer: stays locked with the reason, and the retry is the same request',
        (t) async {
      final b = _Bench();
      await _pump(t, b);
      await b.cutOff();
      await b.desk.pay('O1', tendered: [cash(15576)]);
      await _settle(t);
      var tries = 0;
      b.server.onSync = (body) async {
        if (++tries == 1) throw FloorServer.lost();
        return FloorServer.takeAll(body);
      };
      b.lineBack();
      await b.ctrl.probe();
      await _settle(t);
      expect(find.text('Sending orders'), findsOneWidget);
      await _tap(t, find.text('Try again'));
      await _settle(t, 30);
      expect(find.text('Sending orders'), findsNothing);
      final [first, second] = b.server.syncs;
      expect(second['restaurantOrders'], first['restaurantOrders']);
      expect(second['sales'][0]['idempotencyKey'], first['sales'][0]['idempotencyKey']);
      expect(b.queue.snapshot.sales, isEmpty);
      await _end(t);
    });

    testWidgets('a refused order is shown with its items until it is dismissed', (t) async {
      final b = _Bench();
      await _pump(t, b, child: const Column(children: [Expanded(child: RestaurantRegister())]));
      await b.cutOff();
      final o = await b.desk.open(tableUid: 'T1');
      await b.desk.addItem(o.uid, productId: '101', unitId: '11');
      b.server.onSync = (body) async => {
            'sessions': const [],
            'sales': const [],
            'periodsRecorded': (body['periods'] as List).length,
            'restaurantOrders': [
              {
                'clientKey': body['restaurantOrders'][0]['clientKey'],
                'status': 'REFUSED',
                'message': 'The table of this order was not found.'
              }
            ],
          };
      b.lineBack();
      await b.ctrl.probe();
      await _settle(t, 30);
      expect(find.text('Sending orders'), findsNothing, reason: 'a refusal does not lock the floor');
      unawaited(showOfflineSyncSheet(t.element(find.byType(RestaurantRegister))));
      await _settle(t);
      expect(find.text('The table of this order was not found.'), findsOneWidget);
      expect(find.textContaining('× Pilau'), findsOneWidget);
      await _tap(t, find.byKey(ValueKey('refused-order-${o.orderNumber}')));
      expect(find.text('The table of this order was not found.'), findsNothing);
      expect(b.queue.snapshot.orders, isEmpty);
      await _end(t);
    });

    testWidgets('deferred: the floor opens, the order waits on the till', (t) async {
      final b = _Bench();
      await _pump(t, b);
      await b.cutOff();
      await b.desk.open();
      b.server.onSync = (body) async => {
            'sessions': const [],
            'sales': const [],
            'periodsRecorded': (body['periods'] as List).length,
            'restaurantOrders': [
              {
                'clientKey': body['restaurantOrders'][0]['clientKey'],
                'status': 'DEFERRED',
                'message': 'Pay the subscription.'
              }
            ],
          };
      b.lineBack();
      await b.ctrl.probe();
      await _settle(t, 30);
      expect(b.state.floorLocked, isFalse);
      expect(b.state.ordersWaiting, 1);
      expect(b.state.lastSyncError, 'Pay the subscription.');
      expect(find.text('Table 1'), findsWidgets);

      // Signing out with it still here says so first, also when online.
      expect(b.state.offline, isFalse);
      bool? out;
      await t.pumpWidget(UncontrolledProviderScope(
        container: b.box,
        child: MaterialApp(
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: Consumer(
            builder: (context, ref, _) => TextButton(
                onPressed: () async => out = await confirmSignOutWhileOffline(context, ref),
                child: const Text('leave')),
          ),
        ),
      ));
      await _settle(t);
      await _tap(t, find.text('leave'));
      expect(find.text('1 order waiting to be sent'), findsOneWidget);
      await _tap(t, find.text('Back'));
      expect(out, isFalse);
      await _end(t);
    });
  });

  testWidgets('a payment that dies online is finished offline under the same key', (t) async {
    final b = _Bench();
    await _pump(t, b);
    b.server.answers['/restaurant/orders'] = [
      serverOrder(more: {'status': 'BILLED', 'billedTotalAmount': 15576})
    ];
    await b.ctrl.refreshFloor();
    b.server.onPost = (path, body) {
      if (path.endsWith('/quote')) {
        return {'undiscountedTotal': 15576, 'discountTotal': 0, 'grossTotal': 15576};
      }
      if (path.endsWith('/pay')) {
        b.server.down = true;
        b.reachable = false;
        return FloorServer.lost();
      }
      return null;
    };
    final order = await b.box.read(restaurantServiceProvider).get('O1');
    final done = <Object?>[];
    final context = t.element(find.byType(RestaurantRegister));
    await t.pumpWidget(UncontrolledProviderScope(
      container: b.box,
      child: MaterialApp(
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: Scaffold(
          body: Consumer(
              builder: (c, ref, _) => TextButton(
                  onPressed: () async => done.add(await openRestaurantPaymentSheet(
                      c, ref, RestaurantCheckout(order: order, total: 15576, tips: true))),
                  child: const Text('go'))),
        ),
      ),
    ));
    expect(context.mounted, isFalse);
    await _tap(t, find.text('go'));
    await _tap(t, find.textContaining('Complete').last);
    final key = b.server.calls.lastWhere((c) => c.path.endsWith('/pay')).key;
    expect(key, isNotNull);
    expect(b.queue.snapshot.paymentKeys['O1'], key, reason: 'on the disk before it was sent');
    await b.ctrl.probe();
    await b.ctrl.probe();
    await _settle(t);
    await _tap(t, find.text('No connection — finish this sale offline'));
    await _tap(t, find.text('Complete offline sale'));
    expect(b.queue.snapshot.sales.single.idempotencyKey, key);
    await _end(t);
  });

  group('other devices', () {
    testWidgets('another till: "Use the main till"', (t) async {
      final b = _Bench(main: false);
      await _pump(t, b, child: const RegisterScreen());
      await b.cutOff();
      await _settle(t);
      expect(find.text('No internet. Use the main till.'), findsOneWidget);
      expect(find.text('Table 1'), findsNothing);
      await _end(t);
    });

    testWidgets("a waiter's own device: the same, and its floor comes back", (t) async {
      final b = _Bench(waiter: true);
      await _pump(t, b);
      b.server.down = true;
      b.reachable = false;
      b.ctrl.onUnreachable();
      await b.ctrl.probe();
      await b.ctrl.probe();
      await _settle(t);
      expect(b.state.serverDown, isTrue);
      expect(find.text('No internet. Use the main till.'), findsOneWidget);
      b.lineBack();
      await b.ctrl.probe();
      await _settle(t);
      expect(find.text('Table 1'), findsWidgets);
      await _end(t);
    });

    testWidgets('an older server: the restaurant stops as it always did', (t) async {
      final b = _Bench(main: null);
      await _pump(t, b, child: const RegisterScreen());
      await b.cutOff();
      await _settle(t);
      expect(find.text('No internet. Use the main till.'), findsNothing);
      expect(find.text(L10n.ui.regRestaurantOfflineTitle), findsOneWidget);
      expect(b.floor.snapshot.savedAt, isNull);
      await _end(t);
    });
  });

  for (final lang in ['en', 'sw']) {
    for (final size in const [Size(360, 700), Size(800, 1200), Size(1024, 768)]) {
      testWidgets('fits ${size.width.toInt()}x${size.height.toInt()} in $lang', (t) async {
        final b = _Bench();
        await _pump(t, b, size: size, lang: lang);
        final s = L10n.ui;
        await b.cutOff();
        await _settle(t);
        expect(t.takeException(), isNull);
        await _tap(t, find.text('Table 2').last);
        final tab = find.byIcon(Icons.receipt_long_outlined);
        if (find.byType(TabBar).evaluate().isNotEmpty) await _tap(t, tab.first);
        await _tap(t, find.text(s.restRegPay));
        expect(find.text(s.offPayTitle), findsOneWidget);
        final e = t.takeException();
        expect(e, isNull, reason: e is FlutterError ? e.toStringDeep() : '$e');
        await _tap(t, find.byIcon(Icons.close).first);

        // Locked, with an error and the retry.
        await b.desk.pay('O1', tendered: [cash(15576)]);
        b.server.onSync = (_) async => throw FloorServer.lost();
        b.lineBack();
        await b.ctrl.returnOnline();
        await _settle(t);
        expect(find.text(s.restOffSending), findsOneWidget);
        expect(find.text(s.commonTryAgain), findsOneWidget);
        expect(t.takeException(), isNull);
        await _end(t);

        final other = _Bench(main: false);
        await _pump(t, other, size: size, lang: lang, child: const RegisterScreen());
        await other.cutOff();
        await _settle(t);
        expect(find.text(s.restOffUseMainTill), findsOneWidget);
        expect(t.takeException(), isNull);
        await _end(t);
      });
    }
  }
}
