import 'dart:convert';
import 'dart:io';

import 'package:pos_app/core/api/api_client.dart';
import 'package:pos_app/core/api/api_exception.dart';
import 'package:pos_app/core/api/token_manager.dart';
import 'package:pos_app/core/money.dart';
import 'package:pos_app/core/storage/secure_store.dart';
import 'package:pos_app/models/catalog.dart';
import 'package:pos_app/models/enums.dart';
import 'package:pos_app/models/parties.dart';
import 'package:pos_app/models/pos.dart';
import 'package:pos_app/offline/blob_store.dart';
import 'package:pos_app/offline/offline_catalog.dart';
import 'package:pos_app/offline/offline_queue.dart';
import 'package:pos_app/offline/offline_restaurant.dart';
import 'package:pos_app/offline/restaurant_floor.dart';

import 'offline_fixtures.dart';

/// The samples both sides of the contract test against (ERP ADR-0085 D-6).
Map<String, dynamic> offlineSample(String name) {
  final file = File('../docs/decisions/0085-offline-samples.json');
  final all = (jsonDecode(file.readAsStringSync()) as Map)['samples'] as List;
  return (all.firstWhere((s) => (s as Map)['name'] == name) as Map).cast<String, dynamic>();
}

/// The items, prices and customer of the samples: 101 = 12,000 and 102 = 6,000
/// before 18% VAT, unit 11, walk-in 201.
final plate = Unit(
    id: '11', uid: 'U-PLT', code: 'PLT', name: 'Plate', symbol: null, decimalPlaces: 0, fractional: false);

Product dish(String id, String name, {String? category, RestrictedKind kind = RestrictedKind.none}) =>
    Product(
      id: id,
      uid: 'P$id',
      code: 'D$id',
      name: name,
      category: category,
      sellable: true,
      baseUnitUid: 'U-PLT',
      baseUnitCode: 'PLT',
      baseUnitName: 'Plate',
      cost: const Money(0, 'TZS'),
      vatStatus: 'STANDARD',
      restrictedKind: kind,
      status: 'ACTIVE',
    );

final menu = [
  dish('101', 'Pilau', category: 'Food'),
  dish('102', 'Juice', category: 'Drinks'),
  dish('103', 'Extra sauce', category: 'Food'),
  dish('104', 'Unpriced soup', category: 'Food'),
  dish('900', 'Service charge'),
];

final walkInGuest = Customer(
    id: '201',
    uid: 'CUST201',
    code: 'WALKIN',
    displayName: 'Walk-in',
    customerKind: 'CASH_WALK_IN',
    defaultCurrency: 'TZS',
    status: 'ACTIVE');

CatalogSnapshot menuSnapshot({PosTill? till}) => CatalogSnapshot(
      companyId: '10',
      branchUid: 'BR1',
      currency: 'TZS',
      products: {for (final p in menu) p.uid: p},
      prices: const {
        'P101|': CachedPrice(12000, false),
        'P102|': CachedPrice(6000, false),
        'P103|': CachedPrice(1000, false),
        'P900|': CachedPrice(0, false),
      },
      vatRates: const {'STANDARD': 0.18},
      units: {'U-PLT': plate},
      walkIn: walkInGuest,
      till: till,
      pricesAsOf: DateTime.utc(2026, 12, 26, 8),
    );

/// The restaurant as the server answers it, one list per path.
Map<String, dynamic> restaurantAnswers() => {
      '/restaurant/tables': [
        {'uid': 'T1', 'name': 'Table 1', 'status': 'ACTIVE', 'seats': 4, 'state': 'FREE'},
        {
          'uid': 'T2',
          'name': 'Table 2',
          'status': 'ACTIVE',
          'seats': 4,
          'state': 'OCCUPIED',
          'liveOrderCount': 1
        },
      ],
      '/restaurant/orders': [serverOrder()],
      '/restaurant/prep-stations': [
        {'uid': 'S-K', 'name': 'Kitchen', 'status': 'ACTIVE', 'defaultStation': true},
        {'uid': 'S-B', 'name': 'Bar', 'status': 'ACTIVE'},
      ],
      '/restaurant/category-routes': [
        {'category': 'Drinks', 'prepStationUid': 'S-B', 'prepStationName': 'Bar'},
      ],
      '/restaurant/modifier-groups': [
        {
          'uid': 'G1',
          'name': 'Extras',
          'status': 'ACTIVE',
          'minChoices': 0,
          'maxChoices': 2,
          'options': [
            {'uid': 'O-HOT', 'label': 'Hot', 'status': 'ACTIVE', 'sortOrder': 1},
            {
              'uid': 'O-SAUCE',
              'label': 'Sauce',
              'status': 'ACTIVE',
              'sortOrder': 2,
              'productUid': 'P103',
              'productId': '103'
            },
          ],
        },
      ],
      '/restaurant/modifier-links': [
        {
          'productUid': 'P101',
          'groupUids': ['G1']
        },
      ],
      '/restaurant/sold-out': <dynamic>[],
      '/restaurant/settings': {
        'serviceChargePercent': 10,
        'serviceChargeDineIn': true,
        'serviceChargeTakeaway': false,
        'serviceChargeProductUid': 'P900',
        'serviceChargeProductName': 'Service charge',
        'deliveryFeeAmount': 0,
      },
    };

/// Table 2's order: item 101 sent before the outage, as in the second sample.
Map<String, dynamic> serverOrder({List<Map<String, dynamic>>? lines, Map<String, dynamic> more = const {}}) =>
    {
      'uid': 'O1',
      'orderNumber': 'ORD-0002',
      'orderType': 'DINE_IN',
      'status': 'OPEN',
      'tableUid': 'T2',
      'tableName': 'Table 2',
      'waiterUid': 'U9',
      'waiterName': 'Baraka',
      'openedAt': '2026-12-26T08:00:00Z',
      'billPrintCount': 0,
      'pendingLineCount': 0,
      'serviceChargePercent': 10,
      'openedOffline': false,
      'lines': lines ??
          [
            {
              'uid': 'L10',
              'productId': '101',
              'productUid': 'P101',
              'productName': 'Pilau',
              'unitId': '11',
              'unitName': 'Plate',
              'quantity': 1,
              'status': 'SENT',
              'fireRound': 1,
              'course': 1,
              'prepStationUid': 'S-K',
              'prepStationName': 'Kitchen',
            }
          ],
      ...more,
    };

/// An item keyed in online that nobody has sent yet, as the server answers it.
Map<String, dynamic> unsentLine(String uid, String productId, String name,
        {double quantity = 1, Map<String, dynamic> more = const {}}) =>
    {
      'uid': uid,
      'productId': productId,
      'productUid': 'P$productId',
      'productName': name,
      'unitId': '11',
      'unitName': 'Plate',
      'quantity': quantity,
      'status': 'PENDING',
      'course': 1,
      'held': false,
      ...more,
    };

/// Table 2's order with [unsent] beside the item sent before.
Map<String, dynamic> orderWithUnsent(List<Map<String, dynamic>> unsent) {
  final o = serverOrder();
  return {
    ...o,
    'lines': [...o['lines'] as List, ...unsent],
    'pendingLineCount': unsent.length,
  };
}

/// A server that can be cut off. It answers the restaurant's lists, keeps every
/// request, and answers a sync with [onSync].
class FloorServer extends ApiClient {
  FloorServer()
      : super(
            apiBase: 'http://erp.test/api/v1',
            tokens: TokenManager(apiBase: 'http://erp.test/api/v1', store: SecureStore()));

  bool down = false;
  final Map<String, dynamic> answers = restaurantAnswers();
  final List<({String method, String path, Map<String, dynamic> body, String? key})> calls = [];

  /// Answers one sync; the default takes everything.
  Future<Map<String, dynamic>> Function(Map<String, dynamic> body) onSync = takeAll;

  /// Answers a POST other than the sync; null = 404.
  dynamic Function(String path, Map<String, dynamic> body)? onPost;

  List<Map<String, dynamic>> get syncs =>
      [for (final c in calls) if (c.path == '/pos/offline-sync') c.body];

  static ApiException lost() => ApiException(statusCode: null, isNetwork: true, message: 'down');

  static Future<Map<String, dynamic>> takeAll(Map<String, dynamic> b) async => {
        'sessions': [
          for (final s in b['sessions'] as List)
            {'clientKey': s['clientKey'], 'sessionUid': 'SRV-9', 'sessionNumber': 'PS-77'},
        ],
        'restaurantOrders': [
          for (final (i, o) in ((b['restaurantOrders'] as List?) ?? const []).indexed)
            {
              'clientKey': o['clientKey'],
              'orderUid': o['orderUid'] ?? 'SRV-O${i + 1}',
              'orderNumber': 'ORD-010$i',
              'status': 'SAVED',
            },
        ],
        'sales': [for (final s in b['sales'] as List) posted(s as Map)],
        'periodsRecorded': (b['periods'] as List).length,
      };

  static Map<String, dynamic> posted(Map s) => {
        'offlineNumber': s['offlineNumber'],
        'idempotencyKey': s['idempotencyKey'],
        'status': 'POSTED',
        'invoiceUid': 'INV-1',
        'invoiceNumber': 'SI-0001',
        'flags': const [],
      };

  Map<String, dynamic> _keep(String method, String path, Object? body, String? key) {
    final b = body == null
        ? <String, dynamic>{}
        : (jsonDecode(jsonEncode(body)) as Map).cast<String, dynamic>();
    calls.add((method: method, path: path, body: b, key: key));
    return b;
  }

  @override
  Future<dynamic> get(String path, {Map<String, dynamic>? query}) async {
    _keep('GET', path, null, null);
    if (down) throw lost();
    if (answers.containsKey(path)) return jsonDecode(jsonEncode(answers[path]));
    for (final o in answers['/restaurant/orders'] as List) {
      if (path == '/restaurant/orders/uid/${o['uid']}') return jsonDecode(jsonEncode(o));
    }
    throw ApiException(statusCode: 404, message: 'Not found.');
  }

  @override
  Future<dynamic> post(String path,
      {Object? body,
      Map<String, dynamic>? query,
      String? idempotencyKey,
      String? xRequestId,
      bool noAuth = false}) async {
    final b = _keep('POST', path, body, idempotencyKey);
    if (down) throw lost();
    if (path == '/pos/offline-sync') return onSync(b);
    final r = onPost?.call(path, b);
    if (r is ApiException) throw r;
    if (r != null) return jsonDecode(jsonEncode(r));
    throw ApiException(statusCode: 404, message: 'Not found.');
  }
}

/// Order O1 on a server that adds items (ADR-0085 D): one that keeps the till's
/// line uids, or an older one that ignores them and makes its own.
class LineServer {
  LineServer(this.api, {this.keepsUids = true}) {
    api.onPost = _add;
    api.onSync = _sync;
    _publish();
  }

  final FloorServer api;
  final bool keepsUids;

  /// The item is saved, but the till never hears of it.
  bool loseAnswer = false;

  /// The request never arrives.
  bool loseRequest = false;
  final List<Map<String, dynamic>> lines = [...serverOrder()['lines'] as List];
  int _made = 0;

  Map<String, dynamic> get order => serverOrder(lines: [for (final l in lines) {...l}]);

  /// The items of [productId], as (uid, status, quantity).
  List<(String, String, num)> of(String productId) => [
        for (final l in lines)
          if (l['productId'] == productId)
            (l['uid'] as String, l['status'] as String, l['quantity'] as num),
      ];

  void _publish() => api.answers['/restaurant/orders'] = [order];

  String _name(String productId) => menu.firstWhere((p) => p.id == productId).name;

  dynamic _add(String path, Map<String, dynamic> b) {
    if (path != '/restaurant/orders/uid/O1/lines') return null;
    if (loseRequest) return FloorServer.lost();
    final sent = keepsUids ? b['uid'] as String? : null;
    if (sent == null || !lines.any((l) => l['uid'] == sent)) {
      final id = b['productId'] as String;
      final uid = sent ?? 'SRV-L${++_made}';
      lines.add(unsentLine(uid, id, _name(id), quantity: (b['quantity'] as num? ?? 1).toDouble()));
      for (final o in (b['modifierOptionUids'] as List? ?? const [])) {
        if (o != 'O-SAUCE') continue;
        final uids = b['addOnUids'] as Map? ?? const {};
        final own = keepsUids ? uids[o] as String? : null;
        lines.add(unsentLine(own ?? 'SRV-L${++_made}', '103', 'Extra sauce',
            more: {'parentLineUid': uid}));
      }
    }
    _publish();
    return loseAnswer ? FloorServer.lost() : order;
  }

  Future<Map<String, dynamic>> _sync(Map<String, dynamic> b) async {
    for (final o in (b['restaurantOrders'] as List? ?? const [])) {
      for (final l in o['lines'] as List) {
        final known = lines.where((x) => x['uid'] == l['uid']).firstOrNull;
        if (known == null) {
          lines.add(unsentLine(l['uid'], l['productId'], _name(l['productId']),
              quantity: (l['quantity'] as num).toDouble(),
              more: {'status': l['sentAt'] == null ? 'PENDING' : 'SENT', 'parentLineUid': l['parentUid']}));
        } else if (known['status'] == 'PENDING' && l['sentAt'] != null) {
          known['status'] = 'SENT';
        }
      }
    }
    _publish();
    return FloorServer.takeAll(b);
  }
}

/// The desk over stores that outlive it: [restart] is the till starting again.
class DeskBench {
  DeskBench({BlobStore? queueStore, BlobStore? floorStore})
      : queueStore = queueStore ?? MemoryBlobStore(),
        floorStore = floorStore ?? MemoryBlobStore();

  final BlobStore queueStore;
  final BlobStore floorStore;
  final server = FloorServer();
  DateTime now = DateTime.utc(2026, 12, 26, 9);
  String? problem;
  bool hasShift = true;
  Customer? walkIn = walkInGuest;
  final catalog = OfflineCatalog(MemoryBlobStore());

  late OfflineQueue queue;
  late RestaurantFloorCache floor;
  late OfflineRestaurantDesk desk;

  Future<DeskBench> start({bool withFloor = true}) async {
    await catalog.save(menuSnapshot());
    await restart();
    if (withFloor) await floor.refresh(server, branchUid: 'BR1', now: now);
    return this;
  }

  Future<void> restart() async {
    queue = OfflineQueue(queueStore, TestCipher());
    await queue.load();
    floor = RestaurantFloorCache(floorStore, TestCipher());
    await floor.load();
    desk = OfflineRestaurantDesk(
      queue: queue,
      floor: floor,
      catalog: catalog,
      problem: ({required money}) => problem,
      changed: () {},
      clock: () => now,
      context: () => DeskContext(
        till: till(),
        branchUid: 'BR1',
        currency: 'TZS',
        meUid: 'U1',
        meName: 'Asha',
        unitsByUid: {'U-PLT': plate},
        vatFraction: (s) => s == 'STANDARD' ? 0.18 : 0,
        walkIn: walkIn,
        shift: hasShift ? shift('SESS1') : null,
      ),
    );
  }

  Future<void> add(String orderUid, String productId, {double quantity = 1, List<String> options = const []}) =>
      desk.addItem(orderUid,
          productId: productId, unitId: '11', quantity: quantity, optionUids: options);

  /// The next request, as it goes over the wire.
  Map<String, dynamic> wire() =>
      (jsonDecode(jsonEncode(queue.nextBatch(branchUid: 'BR1')!.toWire())) as Map)
          .cast<String, dynamic>();
}
