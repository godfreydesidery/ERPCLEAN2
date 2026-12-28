// ERP ADR-0085 at the till: sold out, service charge, tips, bookings with
// deposits, delivery orders and "was the food cooked?". The same till must work
// against an older server, which knows none of it.
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/api/api_client.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/core/api/token_manager.dart';
import 'package:pos_app/core/money.dart';
import 'package:pos_app/core/storage/secure_store.dart';
import 'package:pos_app/features/payment/payment_sheet.dart';
import 'package:pos_app/features/register/restaurant_register.dart';
import 'package:pos_app/features/register/supermarket_register.dart';
import 'package:pos_app/features/restaurant/bookings.dart';
import 'package:pos_app/features/restaurant/delivery.dart';
import 'package:pos_app/features/restaurant/money_entry.dart';
import 'package:pos_app/features/restaurant/tips.dart';
import 'package:pos_app/features/session/session_menu.dart';
import 'package:pos_app/l10n/l10n.dart';
import 'package:pos_app/models/auth.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/context.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/parties.dart';
import 'package:pos_app/models/pos.dart';
import 'package:pos_app/models/pos_scan.dart';
import 'package:pos_app/models/restaurant.dart';
import 'package:pos_app/services/catalog_service.dart';
import 'package:pos_app/services/restaurant_service.dart';
import 'package:pos_app/state/app_controller.dart';
import 'package:pos_app/state/cart_controller.dart';
import 'package:pos_app/state/pending_money_store.dart';
import 'package:pos_app/state/providers.dart';
import 'package:pos_app/state/sold_out_store.dart';
import 'package:shared_preferences/shared_preferences.dart';

typedef _Call = ({String method, String path, Map<String, dynamic> body, String? key});

ApiException _http(int status, String sentence, {String code = ''}) =>
    ApiException(statusCode: status, message: sentence, errors: [ApiError(code, sentence)]);

final _lost = ApiException(statusCode: null, isTimeout: true, message: 'No answer');

/// The server at the wire. [old]: before ADR-0085, so its paths do not exist.
class _Api extends ApiClient {
  _Api({this.old = false})
      : super(
            apiBase: 'http://erp.test/api/v1',
            tokens: TokenManager(apiBase: 'http://erp.test/api/v1', store: SecureStore()));

  final bool old;
  final List<_Call> calls = [];

  /// Answers by "METHOD path"; an [ApiException] is thrown.
  final Map<String, dynamic> answers = {};

  /// Thrown once each, before [answers] is looked at, by "METHOD path".
  final Map<String, List<ApiException>> failures = {};

  Map<String, dynamic> order = _order();
  List<Map<String, dynamic>> tables = [_table1, _table()];

  Iterable<_Call> sent(String method, String path) =>
      calls.where((c) => c.method == method && c.path == path);

  static const _new = ['/sold-out', '/settings', '/reservations', '/riders', '/deliveries', '/tips'];

  Future<dynamic> _answer(String method, String path, Object? body, String? key) async {
    calls.add((
      method: method,
      path: path,
      body: body is Map ? Map<String, dynamic>.from(body) : const {},
      key: key
    ));
    final at = '$method $path';
    final fail = failures[at];
    if (fail != null && fail.isNotEmpty) throw fail.removeAt(0);
    if (old && _new.any(path.contains)) throw _http(404, 'Not found.');
    if (answers.containsKey(at)) {
      final a = answers[at];
      if (a is ApiException) throw a;
      return a;
    }
    if (method == 'GET') {
      return switch (path) {
        '/restaurant/tables' => tables,
        '/restaurant/orders' => [order],
        '/restaurant/orders/uid/O1' => order,
        '/restaurant/settings' => {'serviceChargePercent': 10, 'deliveryFeeAmount': 2000},
        _ => <dynamic>[],
      };
    }
    if (path.startsWith('/restaurant/orders')) {
      if (path.endsWith('/void') || path.endsWith('/cancel') || path.endsWith('/send')) {
        return {'order': order, 'slips': <dynamic>[]};
      }
      return order;
    }
    return <String, dynamic>{};
  }

  @override
  Future<dynamic> get(String path, {Map<String, dynamic>? query}) =>
      _answer('GET', path, query, null);
  @override
  Future<dynamic> post(String path,
          {Object? body,
          Map<String, dynamic>? query,
          String? idempotencyKey,
          String? xRequestId,
          bool noAuth = false}) =>
      _answer('POST', path, body, idempotencyKey);
  @override
  Future<dynamic> put(String path, {Object? body}) => _answer('PUT', path, body, null);
  @override
  Future<dynamic> patch(String path, {Object? body}) => _answer('PATCH', path, body, null);
  @override
  Future<dynamic> delete(String path, {Object? body}) => _answer('DELETE', path, body, null);
}

Map<String, dynamic> _table({Map<String, dynamic>? booking, String state = 'FREE'}) => {
      'uid': 'T2',
      'name': 'Table 2',
      'status': 'ACTIVE',
      'seats': 4,
      'state': state,
      'nextReservation': booking,
    };

const _table1 = {
  'uid': 'T1',
  'name': 'Table 1',
  'status': 'ACTIVE',
  'seats': 4,
  'state': 'OCCUPIED',
  'liveOrderCount': 1,
};

final _booking = {
  'uid': 'R1',
  'guestName': 'Neema',
  'partySize': 6,
  'reservedFrom': DateTime(2026, 12, 26, 19, 30).toUtc().toIso8601String(),
};

const _sentLine = {
  'uid': 'L1',
  'productId': '1',
  'productUid': 'P-1',
  'productName': 'Pilau',
  'unitId': '1',
  'quantity': 1,
  'status': 'SENT',
  'prepStationName': 'Kitchen',
};

Map<String, dynamic> _order({Map<String, dynamic> more = const {}}) => {
      'uid': 'O1',
      'orderNumber': 'R-0001',
      'orderType': 'DINE_IN',
      'status': 'OPEN',
      'tableUid': 'T1',
      'tableName': 'Table 1',
      'waiterName': 'Asha',
      'lines': [_sentLine],
      ...more,
    };

const _delivery = {
  'orderType': 'DELIVERY',
  'tableUid': null,
  'tableName': null,
  'customerName': 'Juma',
  'delivery': {
    'phone': '0700000001',
    'address': 'Green gate, second street',
    'feeAmount': 2000,
    'riderUid': 'RD1',
    'riderName': 'Said',
    'status': 'PREPARING',
  },
};

Product _product(String n, String name) => Product(
    id: n,
    uid: 'P-$n',
    code: 'C$n',
    name: name,
    sellable: true,
    baseUnitUid: 'U-PCS',
    baseUnitCode: 'PCS',
    baseUnitName: 'Pieces',
    cost: const Money(0, 'TZS'),
    vatStatus: 'STANDARD',
    restrictedKind: RestrictedKind.none,
    status: 'ACTIVE');

class _Catalog implements CatalogService {
  final all = [_product('1', 'Pilau'), _product('2', 'Samaki'), _product('3', 'Chapati')];

  @override
  Future<List<Product>> searchProducts(String companyId,
          {String? q, String? category, int page = 0, int size = 50}) async =>
      [
        for (final p in all)
          if (p.name.toLowerCase().contains((q ?? '').toLowerCase())) p
      ];
  @override
  Future<List<String>> listCategories(String companyId) async => const [];
  @override
  Future<Map<String, StockLevel>> stockByProduct({String? q, int page = 0, int size = 200}) async =>
      const {};
  @override
  Future<List<ResolvedUnitPrice>> resolvePrices(List<String> productUids,
          {String? unitUid, String? customerUid, String? currency}) async =>
      const [];
  @override
  Future<List<ProductPrice>> listPrices(String productUid) async => const [];
  @override
  Future<List<ProductPack>> listPacks(String productUid) async => const [];
  @override
  Future<Product> getProduct(String uid) async => all.firstWhere((p) => p.uid == uid);
  @override
  Future<PosScanResult?> scan(String companyId, String code,
          {String? customerUid, String? currency}) async =>
      null;
  @override
  dynamic noSuchMethod(Invocation i) => throw UnimplementedError(i.memberName.toString());
}

const _supervisor = {
  Perms.saleCreate,
  Perms.sessionOpen,
  Perms.sessionClose,
  Perms.sessionReconcile,
  Perms.restaurantOrderVoid,
  Perms.restaurantOrderManage,
  Perms.restaurantSetupManage,
};

class _App extends AppController {
  _App(this.perms);
  final Set<String> perms;
  @override
  AppData build() => AppData(
        phase: AppPhase.register,
        mode: BusinessMode.restaurant,
        cashierId: '7',
        me: Me(
            uid: 'U1',
            username: 'neema',
            displayName: 'Neema',
            isRoot: false,
            activeCompanyUid: 'C-1',
            activeBranchUid: 'B-1',
            permissions: perms),
        shift: PosSession.fromJson(const {
          'id': '55',
          'uid': 'S1',
          'posTillId': '9',
          'cashierId': '7',
          'sessionNumber': 'POS-0007',
          'status': 'OPEN',
          'openedAt': '2026-12-26T06:15:00Z',
          'openingFloatAmount': 20000,
        }),
        context: PosContext(
          organisationUid: 'ORG',
          company: Company(id: '1', uid: 'C-1', name: 'Test Co'),
          branch: Branch(
              id: '1',
              uid: 'B-1',
              companyId: '1',
              companyUid: 'C-1',
              code: 'HQ',
              name: 'HQ',
              isDefault: true,
              status: 'ACTIVE'),
        ),
        unitsByUid: {
          'U-PCS': Unit(
              id: '1',
              uid: 'U-PCS',
              code: 'PCS',
              name: 'Pieces',
              symbol: 'pc',
              decimalPlaces: 0,
              fractional: false),
        },
      );

  @override
  dynamic noSuchMethod(Invocation i) => super.noSuchMethod(i);
}

/// Lets futures, dialogs and toasts through without waiting for the floor's
/// endless refresh timer.
Future<void> _settle(WidgetTester t) async {
  for (var i = 0; i < 12; i++) {
    await t.pump(const Duration(milliseconds: 60));
  }
}

late ProviderContainer _box;

Future<void> _pump(WidgetTester t, _Api api, Widget child,
    {Size size = const Size(1280, 900),
    Set<String> perms = _supervisor,
    String lang = 'en'}) async {
  t.view.physicalSize = size;
  t.view.devicePixelRatio = 1;
  addTearDown(t.view.reset);
  _box = ProviderContainer(overrides: [
    apiClientProvider.overrideWithValue(api),
    catalogServiceProvider.overrideWithValue(_Catalog()),
    restaurantServiceProvider.overrideWithValue(RestaurantService(api)),
    appControllerProvider.overrideWith(() => _App(perms)),
  ]);
  _box.read(cartProvider.notifier).start(
      customer: Customer.fromJson(const {'id': '77', 'uid': 'CU1', 'displayName': 'Walk-in'}),
      currency: 'TZS');
  await t.pumpWidget(UncontrolledProviderScope(
    container: _box,
    child: MaterialApp(
      locale: Locale(lang),
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: Scaffold(body: child),
    ),
  ));
  await _settle(t);
}

/// Stops the floor's timers before the test ends.
Future<void> _end(WidgetTester t) async {
  await t.pumpWidget(const SizedBox());
  await t.pump(const Duration(seconds: 10));
  _box.dispose();
}

/// A page with one button that runs [action].
Future<void> _run(WidgetTester t, _Api api, Future<void> Function(BuildContext, WidgetRef) action,
    {Size size = const Size(1280, 900),
    Set<String> perms = _supervisor,
    String lang = 'en'}) async {
  await _pump(
      t,
      api,
      Consumer(
          builder: (c, ref, _) =>
              TextButton(onPressed: () => action(c, ref), child: const Text('go'))),
      size: size,
      perms: perms,
      lang: lang);
  await t.tap(find.text('go'));
  await _settle(t);
}

Future<void> _tap(WidgetTester t, Finder f) async {
  await t.ensureVisible(f);
  await t.pump();
  await t.tap(f);
  await _settle(t);
}

Finder _field(int i) =>
    find.descendant(of: find.byType(AlertDialog).last, matching: find.byType(TextField)).at(i);

Future<void> _menu(WidgetTester t, String item) async {
  await _tap(t, find.byType(PopupMenuButton<String>).last);
  await _tap(t, find.text(item).last);
}

void main() {
  setUp(() => SharedPreferences.setMockInitialValues({}));
  tearDown(() => L10n.setUiLanguage('en'));

  for (final lang in ['en', 'sw']) {
    testWidgets('the keys on an order line are big enough to touch, $lang', (t) async {
      final api = _Api()
        ..tables = [_table1]
        ..order = _order(more: {
          'lines': [
            {..._sentLine, 'status': 'PENDING', 'course': 1}
          ]
        });
      await _pump(t, api, const RestaurantRegister(), size: const Size(1024, 529), lang: lang);
      await _tap(t, find.text('Table 1').first);
      final words = AppLocalizations.of(t.element(find.byType(RestaurantRegister)))!;
      final keys = [
        find.byIcon(Icons.remove),
        find.byIcon(Icons.add).last,
        find.text(words.restRegCourseChip(1)),
        find.text(words.restRegHold),
      ];
      final boxes = [
        for (final k in keys) t.getRect(find.ancestor(of: k, matching: find.byType(InkWell)).first)
      ];
      for (final b in boxes) {
        expect(b.width, greaterThanOrEqualTo(40));
        expect(b.height, greaterThanOrEqualTo(40));
        for (final other in boxes) {
          if (!identical(b, other)) expect(b.inflate(2).overlaps(other), isFalse);
        }
      }
      expect(t.takeException(), isNull);
      await _end(t);
    });
  }

  group('an older server', () {
    testWidgets('shows none of it, and ordering still works', (t) async {
      final api = _Api(old: true);
      await _pump(t, api, const RestaurantRegister());
      for (final x in ['New delivery', 'Deliveries', 'Bookings', 'Sold out today']) {
        expect(find.text(x), findsNothing, reason: x);
      }
      await _tap(t, find.text('Table 1').first);
      await _tap(t, find.text('Samaki'));
      expect(api.sent('POST', '/restaurant/orders/uid/O1/lines').single.body['productId'], '2');
      expect(find.textContaining('service charge'), findsNothing);
      await _end(t);
    });

    testWidgets('a void does not ask about cooking and sends the old request', (t) async {
      final api = _Api(old: true);
      await _pump(t, api, const RestaurantRegister());
      await _tap(t, find.text('Table 1').first);
      await _menu(t, 'Cancel order');
      await t.enterText(_field(0), 'left');
      await _settle(t);
      await _tap(t, find.text('Cancel order').last);
      expect(find.text('Was the food cooked?'), findsNothing);
      expect(api.sent('POST', '/restaurant/orders/uid/O1/cancel').single.body.keys,
          isNot(contains('outcome')));
      await _end(t);
    });

    testWidgets('the new paths are asked once, not on every refresh', (t) async {
      final api = _Api(old: true);
      await _pump(t, api, const RestaurantRegister());
      await t.pump(const Duration(seconds: 65));
      await _settle(t);
      for (final p in ['/restaurant/settings', '/restaurant/riders', '/restaurant/sold-out']) {
        expect(api.sent('GET', p), hasLength(1), reason: p);
      }
      await _end(t);
    });

    testWidgets('payment: no charges, no tip, and the old request', (t) async {
      final api = _Api(old: true);
      await _run(
          t,
          api,
          (c, r) => openRestaurantPaymentSheet(
              c, r, RestaurantCheckout(order: RestaurantOrder.fromJson(api.order), total: 11000)));
      expect(find.byKey(const Key('pay-tip')), findsNothing);
      expect(find.byKey(const Key('pay-use-deposit')), findsNothing);
      await _tap(t, find.text('Complete sale'));
      final body = api.sent('POST', '/restaurant/orders/uid/O1/pay').single.body;
      expect(body.keys, isNot(contains('tips')));
      expect(body.keys, isNot(contains('useDeposit')));
      expect(body.keys, isNot(contains('tenders')));
      expect(body['tenderedAmount'], 11000);
      await _end(t);
    });

    testWidgets('no tip payout in the cash menu', (t) async {
      await _run(t, _Api(old: true), (c, r) async => openSessionMenu(c, r));
      expect(find.text('Cash payout'), findsOneWidget);
      expect(find.text("Pay waiter's tips"), findsNothing);
      await _end(t);
    });

    test('404, 403 and a strange answer all read as "not offered"; a fault does not', () async {
      final api = _Api();
      final svc = RestaurantService(api);
      for (final a in [_http(404, 'x'), _http(403, 'x'), <String, dynamic>{}]) {
        api.answers['GET /restaurant/riders'] = a;
        expect(await svc.listRiders(), isNull);
      }
      api.answers['GET /restaurant/riders'] = _http(500, 'x');
      expect(svc.listRiders(), throwsA(isA<ApiException>()));
    });
  });

  group('sold out', () {
    Map<String, dynamic> mark(String n, String name, num limit, num left) => {
          'productUid': 'P-$n',
          'productId': n,
          'productName': name,
          'limitQty': limit,
          'remaining': left,
          'markedByName': 'Asha',
        };

    testWidgets('badges on the menu; a sold-out item is not added', (t) async {
      final api = _Api()
        ..answers['GET /restaurant/sold-out'] = [
          mark('1', 'Pilau', 0, 0),
          mark('2', 'Samaki', 5, 3)
        ];
      await _pump(t, api, const RestaurantRegister());
      await _tap(t, find.text('Table 1').first);
      expect(find.text('Sold out'), findsOneWidget);
      expect(find.text('3 left'), findsOneWidget);
      await _tap(t, find.text('Pilau').first);
      expect(find.text('Pilau is sold out.'), findsOneWidget);
      expect(api.sent('POST', '/restaurant/orders/uid/O1/lines'), isEmpty);
      await _tap(t, find.text('Samaki'));
      expect(api.sent('POST', '/restaurant/orders/uid/O1/lines'), hasLength(1));
      await _end(t);
    });

    testWidgets('the server says only N left: a clear sentence and a new badge', (t) async {
      final api = _Api();
      await _pump(t, api, const RestaurantRegister());
      await _tap(t, find.text('Table 1').first);
      api.failures['POST /restaurant/orders/uid/O1/lines'] = [
        _http(409, 'Only 2 left', code: 'ONLY_N_LEFT')
      ];
      api.answers['GET /restaurant/sold-out'] = [mark('2', 'Samaki', 2, 2)];
      await _tap(t, find.text('Samaki'));
      expect(find.text('Only 2 left of Samaki.'), findsOneWidget);
      expect(find.text('2 left'), findsOneWidget);
      await _end(t);
    });

    testWidgets('someone who may mark: sold out, N left, available again', (t) async {
      final api = _Api();
      await _pump(t, api, const RestaurantRegister());
      await _tap(t, find.text('Sold out today'));
      await t.enterText(_field(0), 'sam');
      await t.pump(const Duration(milliseconds: 600));
      await _settle(t);
      await _tap(t, find.text('Samaki').last);
      api.answers['GET /restaurant/sold-out'] = [mark('2', 'Samaki', 4, 4)];
      await t.enterText(_field(0), '4');
      await _settle(t);
      await _tap(t, find.text('Sell only this many'));
      expect(api.sent('PUT', '/restaurant/sold-out').single.body,
          {'productUid': 'P-2', 'limitQty': 4.0});
      api.answers['GET /restaurant/sold-out'] = <dynamic>[];
      await _tap(t, find.text('Available again').first);
      expect(api.sent('DELETE', '/restaurant/sold-out/product/uid/P-2'), hasLength(1));
      expect(find.text('Nothing is sold out.'), findsOneWidget);
      await _end(t);
    });

    testWidgets('someone who may not mark only reads the list', (t) async {
      final api = _Api()
        ..answers['GET /restaurant/sold-out'] = [mark('1', 'Pilau', 0, 0)];
      await _pump(t, api, const RestaurantRegister(), perms: const {Perms.saleCreate});
      await _tap(t, find.text('Sold out today'));
      expect(find.text('Marked by Asha'), findsOneWidget);
      expect(find.text('Available again'), findsNothing);
      expect(find.byType(TextField), findsNothing);
      await _end(t);
    });

    testWidgets('an ordinary register refuses it too', (t) async {
      final api = _Api()
        ..answers['GET /restaurant/sold-out'] = [mark('1', 'Pilau', 0, 0)];
      await _pump(t, api, const SupermarketRegister());
      await _box.read(soldOutProvider.notifier).refresh();
      await t.enterText(find.byType(TextField).first, 'pil');
      await t.pump(const Duration(milliseconds: 600));
      await _settle(t);
      expect(find.text('Sold out'), findsOneWidget);
      await _tap(t, find.text('Pilau'));
      expect(find.text('Pilau is sold out.'), findsOneWidget);
      expect(_box.read(cartProvider).lines, isEmpty);
      await _end(t);
    });

    testWidgets('a failed refresh keeps the last list', (t) async {
      final api = _Api()
        ..answers['GET /restaurant/sold-out'] = [mark('1', 'Pilau', 0, 0)];
      await _pump(t, api, const SizedBox());
      final store = _box.read(soldOutProvider.notifier);
      await store.refresh();
      api.answers['GET /restaurant/sold-out'] = _lost;
      await store.refresh();
      expect(_box.read(soldOutProvider).of('P-1')?.soldOut, isTrue);
      await _end(t);
    });
  });

  group('service charge on the order', () {
    testWidgets('is named under the total, and removed with a reason', (t) async {
      final api = _Api()..order = _order(more: {'serviceChargePercent': 10});
      await _pump(t, api, const RestaurantRegister());
      await _tap(t, find.text('Table 1').first);
      expect(find.text('Includes service charge 10%'), findsOneWidget);
      await _menu(t, 'Remove service charge');
      await t.enterText(_field(0), 'Long wait');
      await _settle(t);
      api.order = _order(more: {'serviceChargePercent': 0, 'serviceChargeRemoved': true});
      await _tap(t, find.text('Remove charge'));
      expect(
          api.sent('POST', '/restaurant/orders/uid/O1/service-charge/remove').single.body['reason'],
          'Long wait');
      expect(find.text('Service charge removed'), findsWidgets);
      await _menu(t, 'Put service charge back');
      expect(api.sent('POST', '/restaurant/orders/uid/O1/service-charge/restore'), hasLength(1));
      await _end(t);
    });

    testWidgets('a cashier needs a manager for it', (t) async {
      final api = _Api()..order = _order(more: {'serviceChargePercent': 10});
      await _pump(t, api, const RestaurantRegister(),
          perms: const {Perms.saleCreate, Perms.restaurantOrderManage});
      await _tap(t, find.text('Table 1').first);
      await _menu(t, 'Remove service charge');
      await t.enterText(_field(0), 'Long wait');
      await _settle(t);
      await _tap(t, find.text('Remove charge'));
      expect(find.text('Manager approval — service charge'), findsOneWidget);
      expect(api.sent('POST', '/restaurant/orders/uid/O1/service-charge/remove'), isEmpty);
      await _end(t);
    });
  });

  testWidgets('cancelling a sent order says whether the food was cooked', (t) async {
    final api = _Api();
    await _pump(t, api, const RestaurantRegister());
    await _tap(t, find.text('Table 1').first);
    await _menu(t, 'Cancel order');
    await t.enterText(_field(0), 'left');
    await _settle(t);
    await _tap(t, find.text('Cancel order').last);
    expect(find.text('Was the food cooked?'), findsOneWidget);
    await _tap(t, find.text('Yes, already made'));
    expect(api.sent('POST', '/restaurant/orders/uid/O1/cancel').single.body['outcome'], 'MADE');
    await _end(t);
  });

  group('payment', () {
    Future<void> open(WidgetTester t, _Api api,
            {Map<String, dynamic>? charges,
            double total = 11000,
            Size size = const Size(1280, 900),
            String lang = 'en'}) =>
        _run(
            t,
            api,
            (c, r) => openRestaurantPaymentSheet(
                c,
                r,
                RestaurantCheckout(
                    order: RestaurantOrder.fromJson(api.order),
                    total: total,
                    charges: charges == null ? null : BillCharges.parse(charges),
                    tips: true)),
            size: size,
            lang: lang);

    const full = {
      'serviceChargePercent': 10,
      'serviceChargeAmount': 1000,
      'deliveryFeeAmount': 0,
      'depositAvailable': 5000,
      'amountDue': 6000,
    };

    testWidgets('the deposit comes off; expectedTotal stays the whole bill', (t) async {
      final api = _Api();
      await open(t, api, charges: full);
      expect(find.text('Service charge 10%'), findsOneWidget);
      expect(find.text('To pay now'), findsOneWidget);
      await _tap(t, find.text('Complete sale'));
      final call = api.sent('POST', '/restaurant/orders/uid/O1/pay').single;
      expect(call.key, isNotEmpty);
      expect(call.body['expectedTotal'], 11000);
      expect(call.body['useDeposit'], isTrue);
      expect((call.body['tenders'] as List).single['tenderType'], 'CASH');
      expect((call.body['tenders'] as List).single['amount'], 6000);
      expect('${call.body['tenders']}', isNot(contains('DEPOSIT')));
      await _end(t);
    });

    testWidgets('switched off, the whole bill is paid now', (t) async {
      final api = _Api();
      await open(t, api, charges: full);
      await _tap(t, find.byKey(const Key('pay-use-deposit')));
      await _tap(t, find.text('Complete sale'));
      final body = api.sent('POST', '/restaurant/orders/uid/O1/pay').single.body;
      expect(body.keys, isNot(contains('useDeposit')));
      expect(body['tenderedAmount'], 11000);
      await _end(t);
    });

    testWidgets('a deposit bigger than the bill takes no money', (t) async {
      final api = _Api();
      await open(t, api, charges: {...full, 'depositAvailable': 20000, 'amountDue': 0});
      await _tap(t, find.text('Complete sale'));
      final body = api.sent('POST', '/restaurant/orders/uid/O1/pay').single.body;
      expect(body['tenders'], isEmpty);
      expect(body['useDeposit'], isTrue);
      expect(body['tenderedAmount'], isNull);
      await _end(t);
    });

    testWidgets('a tip is beside the bill, and the change is worked out first', (t) async {
      final api = _Api();
      await open(t, api);
      await t.enterText(find.byType(EditableText).first, '15000');
      await _settle(t);
      await _tap(t, find.byKey(const Key('pay-tip')));
      await t.enterText(_field(0), '1000');
      await _tap(t, find.text('Save'));
      expect(find.text('Change to give, after the tip'), findsOneWidget);
      expect(find.text('3,000.00'), findsWidgets);
      await _tap(t, find.text('Complete sale'));
      final body = api.sent('POST', '/restaurant/orders/uid/O1/pay').single.body;
      expect(body['expectedTotal'], 11000);
      expect(body['tenderedAmount'], 15000);
      expect(body['tips'], [
        {'tenderType': 'CASH', 'amount': 1000.0}
      ]);
      await _end(t);
    });

    testWidgets('a tip larger than the bill is asked about', (t) async {
      final api = _Api();
      await open(t, api);
      await _tap(t, find.byKey(const Key('pay-tip')));
      await t.enterText(_field(0), '100000');
      await _tap(t, find.text('Save'));
      expect(find.text('Is this tip right?'), findsOneWidget);
      await _tap(t, find.text('Change it'));
      expect(_field(0), findsOneWidget);
      await _end(t);
    });

    for (final lang in ['en', 'sw']) {
      for (final size in [const Size(360, 700), const Size(800, 1200), const Size(1024, 768)]) {
        testWidgets('fits ${size.width.toInt()}x${size.height.toInt()} in $lang', (t) async {
          final api = _Api();
          await open(t, api, charges: full, size: size, lang: lang);
          expect(t.takeException(), isNull);
          await _tap(t, find.byKey(const Key('pay-tip')));
          expect(t.takeException(), isNull);
          await _end(t);
        });
      }
    }
  });

  group('money whose answer is lost', () {
    final order = RestaurantOrder.fromJson(_order(more: {'status': 'PAID'}));
    const tips = '/restaurant/orders/uid/O1/tips';

    Future<void> tip(WidgetTester t, _Api api) async {
      await _run(t, api,
          (c, r) => showPaidBillTips(c, r, order: order, total: 11000, sessionUid: 'S1'));
      await t.enterText(_field(0), '1000');
      await _tap(t, find.text('Record'));
    }

    testWidgets('a mobile tip with no number is recorded as NA', (t) async {
      final api = _Api();
      await _run(t, api,
          (c, r) => showPaidBillTips(c, r, order: order, total: 11000, sessionUid: 'S1'));
      expect(find.text('Not available'), findsNothing);
      await _tap(t, find.byType(MoneyTenderField));
      await _tap(t, find.text(TenderType.mobileMoney.labelIn(L10n.en)).last);
      await t.enterText(_field(0), '1000');
      await _tap(t, find.text('Record'));
      expect(api.sent('POST', tips), isEmpty);
      await _tap(t, find.text('Not available'));
      await _tap(t, find.text('Record'));
      final body = api.sent('POST', tips).single.body;
      expect(body['tenderType'], 'MOBILE_MONEY');
      expect(body.values, contains('NA'));
      await _end(t);
    });

    testWidgets('a tip goes again under the same key and body', (t) async {
      final api = _Api()..failures['POST $tips'] = [_lost];
      await tip(t, api);
      expect(find.byType(AlertDialog), findsOneWidget);
      expect(await _box.read(pendingMoneyStoreProvider).read(), hasLength(1));
      await _tap(t, find.text('Try again'));
      final sent = api.sent('POST', tips).toList();
      expect(sent, hasLength(2));
      expect(sent[1].key, sent[0].key);
      expect(sent[1].body, sent[0].body);
      expect(sent[0].body['sessionUid'], 'S1');
      expect(await _box.read(pendingMoneyStoreProvider).read(), isEmpty);
      await _end(t);
    });

    testWidgets('a tip that did arrive is not sent again', (t) async {
      final api = _Api()..failures['POST $tips'] = [_lost];
      await tip(t, api);
      api.answers['GET $tips'] = [
        {'uid': 'TIP1', 'tenderType': 'CASH', 'amount': 1000}
      ];
      await _tap(t, find.text('Try again'));
      expect(api.sent('POST', tips), hasLength(1));
      expect(await _box.read(pendingMoneyStoreProvider).read(), isEmpty);
      await _end(t);
    });

    testWidgets('a conflict on the second try is not read as a refusal', (t) async {
      final api = _Api()
        ..failures['POST $tips'] = [_lost, _http(409, 'This is still being recorded.')];
      await tip(t, api);
      await _tap(t, find.text('Try again'));
      expect(find.text('This is still being recorded.'), findsOneWidget);
      expect(await _box.read(pendingMoneyStoreProvider).read(), hasLength(1));
      await _tap(t, find.text('Try again'));
      expect(api.sent('POST', tips).map((c) => c.key).toSet(), hasLength(1));
      expect(await _box.read(pendingMoneyStoreProvider).read(), isEmpty);
      await _end(t);
    });

    testWidgets('a refusal books nothing and keeps nothing', (t) async {
      final api = _Api()..failures['POST $tips'] = [_http(422, 'The shift is closed.')];
      await tip(t, api);
      expect(find.text('The shift is closed.'), findsOneWidget);
      expect(await _box.read(pendingMoneyStoreProvider).read(), isEmpty);
      await _end(t);
    });

    testWidgets('after a restart the entry is still there and goes under its key', (t) async {
      final api = _Api();
      final entry = PendingMoney(
          kind: MoneyKind.deposit,
          key: 'KEY1',
          path: '/restaurant/reservations/uid/R1/deposits',
          body: const {'sessionUid': 'S1', 'amount': 5000},
          what: 'B-1 Neema',
          amount: 5000,
          currency: 'TZS',
          startedAt: DateTime.now());
      await PendingMoneyStore().save(entry);
      bool? clear;
      await _run(t, api, (c, r) async => clear = await resolvePendingMoney(c, r));
      expect(find.text('Finish this first'), findsOneWidget);
      await _tap(t, find.text('Send again'));
      final sent = api.sent('POST', entry.path).single;
      expect(sent.key, 'KEY1');
      expect(sent.body, entry.body);
      expect(clear, isTrue);
      await _end(t);
    });
  });

  testWidgets("a waiter's tips are paid from the cash menu", (t) async {
    final api = _Api()
      ..answers['GET /pos/sessions/uid/S1/tips/balances'] = [
        {'waiterUid': 'W1', 'waiterName': 'Asha', 'unpaid': 3000}
      ];
    await _run(t, api, (c, r) async => openSessionMenu(c, r));
    await _tap(t, find.text("Pay waiter's tips"));
    await t.enterText(_field(0), '5000');
    await _tap(t, find.text('Pay out'));
    expect(find.textContaining('is waiting for this waiter'), findsOneWidget);
    await t.enterText(_field(0), '3000');
    await _tap(t, find.text('Pay out'));
    final call = api.sent('POST', '/pos/sessions/uid/S1/tips/payout').single;
    expect(call.body['waiterUid'], 'W1');
    expect(call.body['amount'], 3000);
    expect(call.key, isNotEmpty);
    await _end(t);
  });

  group('bookings', () {
    testWidgets('a reserved table shows when and who; arrival opens the order', (t) async {
      final api = _Api()..tables = [_table(booking: _booking)];
      await _pump(t, api, const RestaurantRegister());
      expect(find.text('Reserved'), findsOneWidget);
      expect(find.text('19:30 Neema'), findsOneWidget);
      await _tap(t, find.text('Table 2').first);
      expect(find.text('Table 2 is reserved'), findsOneWidget);
      await _tap(t, find.text('They have arrived'));
      expect(api.sent('POST', '/restaurant/reservations/uid/R1/seat').single.body['tableUid'], 'T2');
      await _end(t);
    });

    testWidgets('others may still sit there: a warning, never a block', (t) async {
      final api = _Api()..tables = [_table(booking: _booking)];
      await _pump(t, api, const RestaurantRegister());
      await _tap(t, find.text('Table 2').first);
      await _tap(t, find.text('Seat others here'));
      await _tap(t, find.text('Skip'));
      expect(api.sent('POST', '/restaurant/orders').single.body['tableUid'], 'T2');
      expect(api.sent('POST', '/restaurant/reservations/uid/R1/seat'), isEmpty);
      await _end(t);
    });

    Map<String, dynamic> row({String status = 'BOOKED', num held = 0}) => {
          ..._booking,
          'number': 'B-1',
          'guestPhone': '0700000002',
          'reservedUntil': DateTime(2026, 12, 26, 21, 30).toUtc().toIso8601String(),
          'tables': [
            {'uid': 'T2', 'name': 'Table 2'}
          ],
          'status': status,
          'depositHeld': held,
          'currency': 'TZS',
        };

    Future<void> list(WidgetTester t, _Api api,
            {Size size = const Size(1280, 900), String lang = 'en'}) =>
        _run(
            t,
            api,
            (c, r) => showBookings(c,
                tables: [RestaurantTable.fromJson(_table())], waiterUid: () => null),
            size: size,
            lang: lang);

    testWidgets('a new booking', (t) async {
      final api = _Api();
      await list(t, api);
      expect(find.text('No bookings on this day.'), findsOneWidget);
      await _tap(t, find.text('New booking'));
      await _tap(t, find.text('Save'));
      expect(find.text("Enter the guest's name."), findsOneWidget);
      await t.enterText(_field(0), 'Neema');
      await t.enterText(_field(1), '0700000002');
      await t.enterText(_field(2), '6');
      await _tap(t, find.text('Table 2 (4)'));
      api.answers['POST /restaurant/reservations'] = row();
      await _tap(t, find.text('Save'));
      final body = api.sent('POST', '/restaurant/reservations').single.body;
      expect(body['guestName'], 'Neema');
      expect(body['partySize'], 6);
      expect(body['tableUids'], ['T2']);
      expect(body['reservedFrom'], endsWith('Z'));
      await _end(t);
    });

    testWidgets('guests still to come are listed first', (t) async {
      final api = _Api()
        ..answers['GET /restaurant/reservations'] = [
          {...row(status: 'SEATED'), 'uid': 'R0', 'guestName': 'Early Guest'},
          {...row(), 'guestName': 'Late Guest'},
        ];
      await list(t, api);
      expect(t.getTopLeft(find.textContaining('Late Guest')).dy,
          lessThan(t.getTopLeft(find.textContaining('Early Guest')).dy));
      await _end(t);
    });

    testWidgets('a deposit is taken under a key', (t) async {
      final api = _Api()..answers['GET /restaurant/reservations'] = [row()];
      await list(t, api);
      await _tap(t, find.byType(PopupMenuButton<int>).last);
      await _tap(t, find.text('Take a deposit'));
      await t.enterText(_field(0), '5000');
      await _tap(t, find.text('Record'));
      final call = api.sent('POST', '/restaurant/reservations/uid/R1/deposits').single;
      expect(call.body['amount'], 5000);
      expect(call.body['tenderType'], 'CASH');
      expect(call.body['sessionUid'], 'S1');
      expect(call.body['idempotencyKey'], call.key);
      await _end(t);
    });

    testWidgets('keeping a deposit is offered only when they did not come', (t) async {
      final api = _Api()..answers['GET /restaurant/reservations'] = [row(held: 5000)];
      await list(t, api);
      await _tap(t, find.byType(PopupMenuButton<int>).last);
      expect(find.text('Give the deposit back'), findsOneWidget);
      expect(find.text('Keep the deposit'), findsNothing);
      await _end(t);

      api.answers['GET /restaurant/reservations'] = [row(status: 'NO_SHOW', held: 5000)];
      await list(t, api);
      await _tap(t, find.byType(PopupMenuButton<int>).last);
      await _tap(t, find.text('Keep the deposit'));
      await t.enterText(_field(0), 'Did not come');
      await _tap(t, find.text('Record'));
      expect(api.sent('POST', '/restaurant/reservations/uid/R1/deposits/keep').single.body['reason'],
          'Did not come');
      await _end(t);
    });

    for (final lang in ['en', 'sw']) {
      testWidgets('fits a phone in $lang', (t) async {
        final api = _Api()..answers['GET /restaurant/reservations'] = [row(held: 5000)];
        await list(t, api, size: const Size(360, 700), lang: lang);
        expect(t.takeException(), isNull);
        await _tap(t, find.text(lang == 'en' ? 'New booking' : 'Hifadhi nafasi'));
        expect(t.takeException(), isNull);
        await _end(t);
      });
    }
  });

  group('deliveries', () {
    const riders = [
      {'uid': 'RD1', 'name': 'Said', 'status': 'ACTIVE'}
    ];

    testWidgets('a new delivery order', (t) async {
      final api = _Api()..answers['GET /restaurant/riders'] = riders;
      await _pump(t, api, const RestaurantRegister());
      await _tap(t, find.text('New delivery'));
      expect(find.text('2,000'), findsOneWidget, reason: 'the usual fee');
      await _tap(t, find.text('Start order'));
      expect(find.text("Enter the customer's name."), findsOneWidget);
      await t.enterText(_field(0), 'Juma');
      await t.enterText(_field(1), '0700000001');
      await t.enterText(_field(2), 'Green gate');
      api.order = _order(more: _delivery);
      await _tap(t, find.text('Start order'));
      final body = api.sent('POST', '/restaurant/orders').single.body;
      expect(body['orderType'], 'DELIVERY');
      expect(body['customerName'], 'Juma');
      expect(body['delivery'],
          {'phone': '0700000001', 'address': 'Green gate', 'feeAmount': 2000.0});
      expect(find.textContaining('Green gate, second street'), findsOneWidget);
      // One order from start to end: no table, no split, no merge.
      await _tap(t, find.byType(PopupMenuButton<String>).last);
      expect(find.text('Delivery details'), findsOneWidget);
      expect(find.text(L10n.en.restRegMenuMove), findsNothing);
      expect(find.text(L10n.en.restRegMenuSplit), findsNothing);
      await _end(t);
    });

    testWidgets('out, then delivered', (t) async {
      final api = _Api()
        ..answers['GET /restaurant/riders'] = riders
        ..answers['GET /restaurant/deliveries'] = [_order(more: _delivery)];
      await _run(t, api, (c, r) => showDeliveries(c, restricted: (_) async => false));
      final out = _order(more: {
        ..._delivery,
        'delivery': {...(_delivery['delivery']! as Map<String, Object?>), 'status': 'OUT'}
      });
      api.answers['GET /restaurant/deliveries'] = [out];
      await _tap(t, find.text('Send out'));
      expect(api.sent('POST', '/restaurant/orders/uid/O1/delivery/out'), hasLength(1));
      await _tap(t, find.text('Delivered'));
      expect(api.sent('POST', '/restaurant/orders/uid/O1/delivery/delivered'), hasLength(1));
      await _end(t);
    });

    Map<String, dynamic> due(String n, num total) => _order(more: {
          ..._delivery,
          'uid': 'D$n',
          'orderNumber': 'R-000$n',
          'status': 'BILLED',
          'billedTotalAmount': total,
          'delivery': {...(_delivery['delivery']! as Map<String, Object?>), 'status': 'OUT'},
        });

    testWidgets('money from a rider settles several orders under one key', (t) async {
      const path = '/restaurant/riders/uid/RD1/settle';
      final api = _Api()
        ..answers['GET /restaurant/riders/owing'] = [
          {'riderUid': 'RD1', 'riderName': 'Said', 'orders': 3, 'amount': 30000}
        ]
        ..answers['GET /restaurant/deliveries'] = [due('1', 5000), due('2', 10000), due('3', 15000)]
        ..answers['POST $path'] = {'total': 15000, 'currency': 'TZS'}
        ..failures['POST $path'] = [_lost];
      await _run(t, api, (c, r) => takeRiderMoney(c, r, restricted: (_) async => false));
      expect(find.textContaining('30,000'), findsWidgets);
      await _tap(t, find.byType(CheckboxListTile).last);
      await _tap(t, find.text('Record'));
      await _tap(t, find.text('Try again'));
      final sent = api.sent('POST', path).toList();
      expect(sent.map((c) => c.key).toSet(), hasLength(1));
      expect(sent.last.body, sent.first.body);
      expect(sent.last.body['orderUids'], ['D1', 'D2']);
      expect(sent.last.body['tenderType'], 'CASH');
      expect('${sent.last.body['idempotencyKey']}'.length, lessThanOrEqualTo(50));
      expect(find.byType(CheckboxListTile), findsNothing, reason: 'done');
      expect(await _box.read(pendingMoneyStoreProvider).read(), isEmpty);
      await _end(t);
    });

    for (final lang in ['en', 'sw']) {
      testWidgets('the list and the form fit a phone in $lang', (t) async {
        final api = _Api()
          ..answers['GET /restaurant/riders'] = riders
          ..answers['GET /restaurant/deliveries'] = [due('1', 5000)];
        await _run(t, api, (c, r) => showDeliveries(c, restricted: (_) async => false),
            size: const Size(360, 700), lang: lang);
        expect(t.takeException(), isNull);
        await _end(t);
        await _run(
            t, api, (c, r) async => askDelivery(c, riders: const [], currency: 'TZS', usualFee: 2000),
            size: const Size(360, 700), lang: lang);
        expect(t.takeException(), isNull);
        await _end(t);
      });
    }
  });

  group('the floor and the order fit', () {
    for (final lang in ['en', 'sw']) {
      for (final size in [const Size(360, 700), const Size(800, 1200), const Size(1024, 768)]) {
        testWidgets('${size.width.toInt()}x${size.height.toInt()} in $lang', (t) async {
          final api = _Api()
            ..tables = [
              _table(booking: _booking),
              {..._table(booking: _booking, state: 'OCCUPIED'), 'uid': 'T3', 'name': 'Table 3'}
            ]
            ..answers['GET /restaurant/sold-out'] = [
              {'productUid': 'P-1', 'productName': 'Pilau', 'limitQty': 0, 'remaining': 0}
            ]
            ..order = _order(more: {
              ..._delivery,
              'serviceChargePercent': 10,
              'depositAvailable': 5000,
            });
          await _pump(t, api, const RestaurantRegister(), size: size, lang: lang);
          expect(t.takeException(), isNull);
          final more = find.byKey(const ValueKey('floor-more'));
          if (more.evaluate().isNotEmpty) {
            await _tap(t, more);
            expect(find.byIcon(Icons.delivery_dining_outlined), findsWidgets);
            await t.tapAt(const Offset(2, 2));
            await _settle(t);
          }
          await _tap(t, find.byIcon(Icons.receipt_long_outlined).first);
          await _tap(t, find.textContaining('R-0001').first);
          expect(t.takeException(), isNull);
          await _end(t);
        });
      }
    }
  });
}
