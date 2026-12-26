import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:uuid/uuid.dart';

import '../core/api/api_exception.dart';
import '../core/json.dart';
import '../l10n/l10n.dart';
import '../models/catalog.dart';
import '../models/enums.dart';
import '../models/parties.dart';
import '../models/pos.dart';
import '../models/restaurant.dart';
import '../state/cart_controller.dart' show minorUnitsFor, roundMinor;
import 'offline_catalog.dart';
import 'offline_controller.dart' show offlineShiftKeyOf;
import 'offline_models.dart';
import 'offline_order.dart';
import 'offline_queue.dart';
import 'offline_sale.dart';
import 'restaurant_floor.dart';
import 'ulid.dart';

/// Something the restaurant cannot do without internet, in the words for the
/// cashier. An [ApiException], so every screen shows it as it shows a refusal
/// of the server.
class RestaurantOfflineRefusal extends ApiException {
  RestaurantOfflineRefusal(String message, {super.errorCode})
      : super(statusCode: 409, message: message);
}

/// Who and where the main till is, for the order it writes.
class DeskContext {
  const DeskContext({
    required this.till,
    required this.branchUid,
    required this.currency,
    required this.meUid,
    required this.meName,
    required this.unitsByUid,
    required this.vatFraction,
    this.walkIn,
    this.shift,
    this.periodKey,
  });

  final PosTill till;
  final String branchUid;
  final String currency;
  final String meUid;
  final String meName;
  final Map<String, Unit> unitsByUid;
  final double Function(String vatStatus) vatFraction;
  final Customer? walkIn;
  final PosSession? shift;
  final String? periodKey;
}

/// What an order costs, from the server's cached prices.
class OfflineOrderPrice {
  const OfflineOrderPrice({
    required this.lines,
    required this.food,
    required this.net,
    required this.vat,
    required this.percent,
    required this.charge,
    required this.chargeName,
    required this.chargeVatFraction,
    required this.chargeVatStatus,
  });

  /// The food, identical items together, as the server prices them.
  final List<OfflineLine> lines;
  final double food;

  /// Of the whole bill, the service charge included.
  final double net;
  final double vat;
  final double percent;
  final double charge;
  final String chargeName;
  final double chargeVatFraction;
  final String chargeVatStatus;

  double get total => food + charge;
}

/// Runs the restaurant on the main till while the server is unreachable (ERP
/// ADR-0085 D): the saved floor, the orders in the sealed queue, the server's
/// cached prices. Every change is on the disk before this answers.
///
/// It works out nothing the server would do differently: identical items are
/// priced together and rounded per line, the charge is taken on the food total,
/// and items go to the station their department is routed to.
class OfflineRestaurantDesk {
  OfflineRestaurantDesk({
    required this.queue,
    required this.floor,
    required this.catalog,
    required this.context,
    required this.problem,
    required this.changed,
    this.clock = DateTime.now,
  });

  final OfflineQueue queue;
  final RestaurantFloorCache floor;
  final OfflineCatalog catalog;
  final DeskContext Function() context;

  /// Why nothing may be written now (the 24-hour limit, a queue that cannot be
  /// opened); null when it may. [money]: a shift is needed too.
  final String? Function({required bool money}) problem;

  /// Told after each write, so the counts on screen follow.
  final void Function() changed;
  final DateTime Function() clock;

  static RestaurantOfflineRefusal _no(String message) => RestaurantOfflineRefusal(message);

  void _mayWrite({bool money = false}) {
    final why = problem(money: money);
    if (why != null) throw _no(why);
  }

  // ---------------------------------------------------------------- reading

  /// The saved floor, when it is this branch's.
  FloorSnapshot get _floor {
    final f = floor.snapshot;
    if (f.savedAt == null || f.branchUid != context().branchUid) {
      throw _no(L10n.ui.restOffNoFloor);
    }
    return f;
  }

  RestaurantSettings? get settings => RestaurantSettings.parse(floor.snapshot.settings);

  /// The charge on an order: what the server said of its own, else the branch's
  /// setting for this kind of order.
  double _percent(OfflineOrder o) {
    final b = o.base;
    if (b != null && b.containsKey('serviceChargePercent')) {
      return asNumOr(b['serviceChargePercent']);
    }
    return settings?.percentFor(takeaway: o.orderType == 'TAKEAWAY') ?? 0;
  }

  RestaurantOrder _view(OfflineOrder o) => o.view(servicePercent: _percent(o));

  /// Server orders this till has paid: they are off the floor even though the
  /// server does not know it yet.
  Set<String> get _paidHere => {
        for (final o in queue.snapshot.orders)
          if (o.paid) o.viewUid,
        for (final s in queue.snapshot.sales) ?s.restaurant?.orderUid,
      };

  /// Every open order of the branch, as this till knows it.
  List<RestaurantOrder> liveOrders({String? tableUid}) {
    final f = _floor;
    final paid = _paidHere;
    final mine = queue.snapshot.openOrders
        .where((o) => !o.paid && o.branchUid == f.branchUid)
        .toList();
    final touched = {for (final o in mine) ?o.orderUid};
    return [
      for (final j in f.orders)
        if (!touched.contains(asStr(j['uid'])) && !paid.contains(asStr(j['uid'])))
          RestaurantOrder.fromJson(j),
      for (final o in mine) _view(o),
    ].where((o) => tableUid == null || o.tableUid == tableUid).toList();
  }

  List<RestaurantTable> tables() {
    final live = liveOrders();
    return [
      for (final t in _floor.tables)
        () {
          final here = live.where((o) => o.tableUid == asStr(t['uid'])).toList();
          return RestaurantTable.fromJson({
            ...t,
            'liveOrderCount': here.length,
            'state': here.isEmpty
                ? 'FREE'
                : here.any((o) => o.status == OrderStatus.billed)
                    ? 'BILLED'
                    : 'OCCUPIED',
          });
        }(),
    ];
  }

  List<PrepStation> stations() => asList(_floor.stations, PrepStation.fromJson);
  List<CategoryRoute> routes() => asList(_floor.routes, CategoryRoute.fromJson);
  List<ModifierGroup> modifierGroups() => ModifierGroup.activeFrom(floor.snapshot.groups);

  Map<String, List<String>> modifierLinks() => {
        for (final m in floor.snapshot.links)
          if (m['productUid'] != null && m['groupUids'] is List)
            m['productUid'].toString(): [
              for (final g in m['groupUids'] as List) g.toString()
            ],
      };

  RestaurantOrder get(String uid) => _view(_draft(uid));

  /// Today's orders paid on this till that the server has not got yet.
  List<PaidOrder> paidHere() {
    final sales = {for (final s in queue.snapshot.sales) s.idempotencyKey: s};
    return [
      for (final o in queue.snapshot.orders.reversed)
        if (o.paid)
          PaidOrder(
            order: _view(o),
            invoiceNumber: sales[o.saleKey]?.offlineNumber,
            paidTotal: sales[o.saleKey]?.grossTotal,
          ),
    ];
  }

  // ---------------------------------------------------------------- the order

  /// The order as it stands, or the message to show.
  OfflineOrder _draft(String uid) => queue.order(uid) ?? _adopt(uid)('', '');

  /// Takes a server order up as the server last sent it.
  OfflineOrder Function(String number, String clientKey) _adopt(String uid) {
    if (_paidHere.contains(uid)) throw _no(L10n.ui.restOffAlreadyPaid);
    Map<String, dynamic>? base;
    for (final o in floor.snapshot.orders) {
      if (asStr(o['uid']) == uid) base = o;
    }
    final b = base;
    if (b == null || floor.snapshot.branchUid != context().branchUid) {
      throw _no(L10n.ui.restOffOrderNotHere);
    }
    final ctx = context();
    final now = clock().toUtc();
    return (number, key) => OfflineOrder(
          clientKey: key,
          offlineNumber: number,
          tillUid: ctx.till.uid,
          branchUid: ctx.branchUid,
          orderUid: uid,
          base: b,
          orderType: asStrOr(b['orderType'], 'DINE_IN'),
          tableUid: asStr(b['tableUid']),
          tableName: asStr(b['tableName']),
          guestCount: asInt(b['guestCount']),
          customerName: asStr(b['customerName']),
          notes: asStr(b['notes']),
          openedAt: (asDate(b['openedAt']) ?? now).toUtc(),
          changedAt: now,
          waiterUid: asStr(b['waiterUid']),
          waiterName: asStr(b['waiterName']) ?? asStrOr(b['openedByName']),
        );
  }

  Never _refuse(String message) => throw _no(message);

  /// Changes one order in one durable write.
  Future<OfflineOrder> _edit(
      String uid, OfflineOrder Function(OfflineOrder order) change) async {
    final before = _draft(uid);
    if (before.orderType == 'DELIVERY') _refuse(L10n.ui.restOffNeedsInternet);
    final known = queue.order(uid) != null;
    final saved = await queue.editOrder(
      uid,
      create: known ? (_, _) => _refuse(L10n.ui.restOffOrderNotHere) : _adopt(uid),
      change: change,
    );
    changed();
    return saved;
  }

  Future<RestaurantOrder> open({
    String? tableUid,
    int? guestCount,
    String? customerName,
    String? waiterUid,
    String waiterName = '',
    bool waiterUnconfirmed = false,
  }) async {
    _mayWrite();
    final ctx = context();
    Map<String, dynamic>? table;
    for (final t in _floor.tables) {
      if (asStr(t['uid']) == tableUid) table = t;
    }
    if (tableUid != null && table == null) _refuse(L10n.ui.restOffOrderNotHere);
    final now = clock().toUtc();
    final name = customerName?.trim() ?? '';
    final order = await queue.editOrder(
      null,
      create: (number, key) => OfflineOrder(
        clientKey: key,
        offlineNumber: number,
        tillUid: ctx.till.uid,
        branchUid: ctx.branchUid,
        orderType: tableUid == null ? 'TAKEAWAY' : 'DINE_IN',
        tableUid: tableUid,
        tableName: asStr(table?['name']),
        guestCount: guestCount,
        customerName: name.isEmpty ? null : name,
        openedAt: now,
        changedAt: now,
        waiterUid: waiterUid ?? ctx.meUid,
        waiterName: waiterUid == null ? ctx.meName : waiterName,
        waiterUnconfirmed: waiterUid != null && waiterUnconfirmed,
      ),
    );
    changed();
    return _view(order);
  }

  Future<RestaurantOrder> setCustomerName(String uid, String customerName) async {
    _mayWrite();
    return _view(await _edit(uid, (o) {
      if (o.base != null || o.lines.any((l) => l.offered)) {
        _refuse(L10n.ui.restOffNeedsInternet);
      }
      return o.copyWith(customerName: customerName.trim());
    }));
  }

  // ---------------------------------------------------------------- items

  Product? _productById(String productId) {
    for (final p in catalog.snapshot.products.values) {
      if (p.id == productId) return p;
    }
    return null;
  }

  Unit? _baseUnitOf(Product p) {
    final ctx = context();
    return ctx.unitsByUid[p.baseUnitUid] ?? catalog.snapshot.units[p.baseUnitUid];
  }

  /// The item may be ordered here: known, priced, and not one the till cannot
  /// sell without the server.
  void _orderable(Product? p, String name) {
    final t = L10n.ui;
    if (p == null || catalog.price(p.uid) == null) _refuse(t.offCtlNoSavedPrice(name));
    if (p.needsSerials) _refuse(t.serialNotOffline(p.name));
    final s = settings;
    if (s != null &&
        ((s.serviceChargePercent > 0 && p.uid == s.serviceChargeProductUid) ||
            (s.deliveryFeeAmount > 0 && p.uid == s.deliveryFeeProductUid))) {
      _refuse(t.restOffAddedByItself(p.name));
    }
  }

  /// Today's sold-out list as this till can count it: what was left when the
  /// floor was saved, less everything ordered or sold here since. Nothing on
  /// another day — the list starts again each day.
  List<SoldOutMark> soldOut() {
    final f = floor.snapshot;
    final saved = f.savedAt?.toLocal();
    final now = clock().toLocal();
    if (saved == null ||
        f.branchUid != context().branchUid ||
        saved.year != now.year ||
        saved.month != now.month ||
        saved.day != now.day) {
      return const [];
    }
    final used = <String, double>{};
    void use(String productUid, double quantity) =>
        used[productUid] = (used[productUid] ?? 0) + quantity;
    for (final o in queue.snapshot.openOrders) {
      final counted = o.serverLineUids; // in the server's count already
      for (final l in o.lines) {
        if (!counted.contains(l.uid)) use(l.productUid, l.quantity);
      }
    }
    for (final s in queue.snapshot.sales) {
      if (s.restaurant != null) continue; // its items are on the order
      for (final l in s.lines) {
        use(l.productUid, l.quantity * _factor(l.productUid, l.unitId));
      }
    }
    return [
      for (final j in f.soldOut)
        () {
          final m = SoldOutMark.fromJson(j);
          final left = m.remaining - (used[m.productUid] ?? 0);
          return SoldOutMark.fromJson({...j, 'remaining': left < 0 ? 0 : left});
        }(),
    ];
  }

  /// How many base units one [unitId] of a product holds.
  double _factor(String productUid, String unitId) {
    for (final p in catalog.snapshot.packs[productUid] ?? const <CachedPack>[]) {
      if (catalog.snapshot.units[p.unitUid]?.id == unitId) return p.factor;
    }
    return 1;
  }

  void _available(Map<String, ({String name, double quantity})> wanted) {
    final marks = {for (final m in soldOut()) m.productUid: m};
    for (final e in wanted.entries) {
      final m = marks[e.key];
      if (m == null || m.remaining >= e.value.quantity) continue;
      if (m.soldOut) {
        throw RestaurantOfflineRefusal(L10n.ui.soldOutRefused(e.value.name), errorCode: kSoldOut);
      }
      throw RestaurantOfflineRefusal(
          L10n.ui.soldOutOnlyLeft(e.value.name, _count(m.remaining)),
          errorCode: kOnlyNLeft);
    }
  }

  static String _count(double v) => v % 1 == 0 ? v.toStringAsFixed(0) : v.toString();

  /// The options chosen, in the order the menu shows them: priced add-ons as
  /// items of their own, the rest as words on the item's note.
  ({List<({String option, Product product, Unit unit})> addOns, List<String> words}) _choice(
      Product product, List<String> optionUids) {
    if (optionUids.isEmpty) return (addOns: const [], words: const []);
    final wanted = optionUids.toSet();
    final addOns = <({String option, Product product, Unit unit})>[];
    final words = <String>[];
    var found = 0;
    for (final uid in modifierLinks()[product.uid] ?? const <String>[]) {
      for (final g in floor.snapshot.groups) {
        if (asStr(g['uid']) != uid || asStr(g['status']) != 'ACTIVE') continue;
        final options = asList(g['options'], (o) => o)
            .where((o) => asStr(o['status']) == 'ACTIVE' && wanted.contains(asStr(o['uid'])))
            .toList()
          ..sort((a, b) {
            final c = asIntOr(a['sortOrder']).compareTo(asIntOr(b['sortOrder']));
            return c != 0 ? c : asStrOr(a['label']).compareTo(asStrOr(b['label']));
          });
        for (final o in options) {
          found++;
          final label = asStrOr(o['label']);
          final productUid = asStr(o['productUid']);
          if (productUid == null) {
            words.add(label);
            continue;
          }
          final p = catalog.product(productUid);
          _orderable(p, label);
          final unit = _baseUnitOf(p!);
          if (unit == null) _refuse(L10n.ui.offCtlNoSavedPrice(label));
          addOns.add((option: asStrOr(o['uid']), product: p, unit: unit));
        }
      }
    }
    if (found < wanted.length) _refuse(L10n.ui.restOffChoiceNotHere);
    return (addOns: addOns, words: words);
  }

  Unit? _unitById(String unitId) {
    Unit? unit;
    for (final u in [...context().unitsByUid.values, ...catalog.snapshot.units.values]) {
      if (u.id == unitId) unit = u;
    }
    return unit;
  }

  /// The words on an item: its choices without a price, then what was typed.
  static String? _words(List<String> chosen, String? note) {
    final typed = note?.trim() ?? '';
    final parts = [
      if (chosen.isNotEmpty) chosen.join(', '),
      if (typed.isNotEmpty) typed,
    ];
    return parts.isEmpty ? null : parts.join(' — ');
  }

  // ---------------------------------------------------------------- adding online

  /// The adds on their way to the server now.
  final Set<String> _underWay = {};

  /// Makes the uids of an item about to be added online and keeps them, sealed,
  /// before it is sent. The same tap again after a lost answer gets the same
  /// uids. When it cannot be kept the item still goes, as it always did.
  Future<UnansweredAdd> beginAdd(
    String orderUid, {
    required String branchUid,
    required String productId,
    required String unitId,
    double? quantity,
    String? note,
    List<String> optionUids = const [],
    int? course,
    bool held = false,
  }) async {
    final now = clock().toUtc();
    final uid = newUlid(at: now);
    final qty = quantity ?? 1;
    var addOnUids = <String, String>{};
    var lines = <OfflineOrderLine>[];
    try {
      final p = _productById(productId);
      final unit = _unitById(unitId);
      if (p != null && unit != null) {
        final choice = _choice(p, optionUids);
        OfflineOrderLine line(String uid, Product item, Unit u, {String? parent, String? note}) =>
            OfflineOrderLine(
              uid: uid,
              parentUid: parent,
              productId: item.id,
              productUid: item.uid,
              productName: item.name,
              unitId: u.id,
              unitName: u.name,
              quantity: qty,
              note: note,
              course: course ?? 1,
              held: held,
              addedAt: now,
              offered: true, // the server may have it: it may not change here
            );
        addOnUids = {for (final a in choice.addOns) a.option: newUlid(at: now)};
        lines = [
          line(uid, p, unit, note: _words(choice.words, note)),
          for (final a in choice.addOns)
            line(addOnUids[a.option]!, a.product, a.unit, parent: uid),
        ];
      }
    } on ApiException catch (_) {
      // Not saved well enough to show without internet; a retry is still safe.
    }
    var add = UnansweredAdd(
      uid: uid,
      orderUid: orderUid,
      branchUid: branchUid,
      asked: jsonEncode([
        productId, unitId, qty, note?.trim() ?? '', [...optionUids]..sort(), course ?? 1, held, //
      ]),
      addOnUids: addOnUids,
      lines: lines,
      at: now,
    );
    try {
      add = await queue.rememberAdd(add, underWay: _underWay);
    } catch (e) {
      debugPrint('POS could not keep an item before sending it: $e');
    }
    _underWay.add(add.uid);
    return add;
  }

  /// The end of [beginAdd]: [answer] is the server's order; without one,
  /// [refused] says the server said no, so the item is not on the order.
  Future<void> endAdd(UnansweredAdd add, {RestaurantOrder? answer, bool refused = false}) async {
    _underWay.remove(add.uid);
    if (answer == null && !refused) return;
    try {
      await queue.forgetAdds((a) => a.uid == add.uid,
          keepsLineUids: answer?.lines.any((l) => l.uid == add.uid));
    } catch (e) {
      debugPrint('POS could not clear an answered item: $e');
    }
  }

  /// The server answered with an order: the items on it are not in doubt.
  Future<void> sawOrder(Map<String, dynamic> order) async {
    if (queue.snapshot.adds.isEmpty) return;
    final uids = _lineUids(order);
    try {
      await queue.forgetAdds((a) => !_underWay.contains(a.uid) && uids.contains(a.uid));
    } catch (_) {/* the next read of the floor clears it */}
  }

  static Set<String> _lineUids(Map<String, dynamic> order) =>
      {for (final l in asList(order['lines'], (l) => l)) asStrOr(l['uid'])};

  /// The unanswered adds a read of the floor that starts now can settle.
  Set<String> get openAdds => {
        for (final a in queue.snapshot.adds)
          if (!_underWay.contains(a.uid)) a.uid,
      };

  /// The floor was read after the adds [asked] had failed.
  Future<void> settleAdds(Set<String> asked) async {
    if (asked.isEmpty) return;
    final orders = floor.snapshot.orders;
    try {
      await queue.settleAdds(asked,
          orderUids: {for (final o in orders) asStrOr(o['uid'])},
          lineUids: {for (final o in orders) ..._lineUids(o)});
    } catch (_) {/* the next read tries again */}
  }

  /// The till goes offline: an item whose answer never came goes onto its order
  /// here, under the uid the server may already know. Only with a server that
  /// keeps that uid; with an older one the item would be there twice, so there
  /// it is keyed in again, as before.
  ///
  /// It runs just before the till is offline, so it does not tell [changed]: an
  /// order waiting while online would lock the floor and close the one on screen.
  Future<void> takeUpUnanswered() async {
    final all = queue.snapshot.adds;
    if (all.isEmpty) return;
    final branch = context().branchUid;
    if (queue.snapshot.keepsLineUids) {
      final byOrder = <String, List<UnansweredAdd>>{};
      for (final a in all) {
        if (a.branchUid == branch && !a.settled && a.lines.isNotEmpty) {
          byOrder.putIfAbsent(a.orderUid, () => []).add(a);
        }
      }
      for (final e in byOrder.entries) {
        try {
          final had = _draft(e.key);
          final known = {...had.serverLineUids, for (final l in had.lines) l.uid};
          final add = [
            for (final a in e.value)
              if (!known.contains(a.uid)) ...a.lines,
          ];
          if (add.isEmpty) continue;
          if (had.orderType == 'DELIVERY') continue; // waits for the internet
          await queue.editOrder(
            e.key,
            create: queue.order(e.key) == null
                ? _adopt(e.key)
                : (_, _) => _refuse(L10n.ui.restOffOrderNotHere),
            change: (o) => o.withLines([...o.lines, ...add]),
          );
        } on ApiException catch (_) {
          // Its order is gone or already paid: nothing to add it to.
        }
      }
    }
    await queue.forgetAdds((a) => a.branchUid == branch);
  }

  // ---------------------------------------------------------------- adding offline

  Future<RestaurantOrder> addItem(
    String uid, {
    required String productId,
    required String unitId,
    double? quantity,
    String? note,
    List<String> optionUids = const [],
    int? course,
    bool held = false,
  }) async {
    _mayWrite();
    final product = _productById(productId);
    _orderable(product, product?.name ?? '');
    final p = product!;
    final unit = _unitById(unitId);
    if (unit == null || catalog.price(p.uid, unitUid: unit.uid) == null) {
      _refuse(L10n.ui.offCtlNoSavedPrice(p.name));
    }
    final u = unit;
    final qty = quantity ?? 1;
    final choice = _choice(p, optionUids);
    final words = _words(choice.words, note);
    if (words != null && words.length > 200) _refuse(L10n.ui.restOffNoteTooLong);

    final wanted = <String, ({String name, double quantity})>{
      p.uid: (name: p.name, quantity: qty * _factor(p.uid, u.id)),
    };
    for (final a in choice.addOns) {
      wanted[a.product.uid] = (
        name: a.product.name,
        quantity: (wanted[a.product.uid]?.quantity ?? 0) + qty,
      );
    }
    final now = clock().toUtc();
    final at = course ?? 1;
    final saved = await _edit(uid, (o) {
      // Counted inside the write, so two quick taps cannot both take the last.
      _available(wanted);
      // The same plain item again adds to its unsent line, as on the server.
      if (words == null && choice.addOns.isEmpty) {
        final i = o.lines.indexWhere((l) =>
            !l.sent &&
            !l.offered &&
            l.parentUid == null &&
            l.note == null &&
            l.course == at &&
            l.held == held &&
            l.productId == p.id &&
            l.unitId == u.id &&
            !o.lines.any((c) => c.parentUid == l.uid));
        if (i >= 0) {
          return o.withLines([
            for (var k = 0; k < o.lines.length; k++)
              k == i
                  ? o.lines[k].copyWith(quantity: o.lines[k].quantity + qty)
                  : o.lines[k],
          ]);
        }
      }
      OfflineOrderLine line(Product item, Unit unit, {String? parentUid, String? note}) =>
          OfflineOrderLine(
            uid: newUlid(at: now),
            parentUid: parentUid,
            productId: item.id,
            productUid: item.uid,
            productName: item.name,
            unitId: unit.id,
            unitName: unit.name,
            quantity: qty,
            note: note,
            course: at,
            held: held,
            addedAt: now,
          );
      final item = line(p, u, note: words);
      return o.withLines([
        ...o.lines,
        item,
        for (final a in choice.addOns) line(a.product, a.unit, parentUid: item.uid),
      ]);
    });
    return _view(saved);
  }

  /// The till's own unsent line [lineUid] of [o], or the refusal.
  OfflineOrderLine _changeable(OfflineOrder o, String lineUid) {
    for (final l in o.lines) {
      if (l.uid != lineUid) continue;
      if (l.offered || l.parentUid != null) _refuse(L10n.ui.restOffItemLater);
      if (l.sent) _refuse(L10n.ui.restOffNeedsManager);
      return l;
    }
    _refuse(L10n.ui.restOffItemLater);
  }

  Future<RestaurantOrder> changeItem(String uid, String lineUid,
      {required double quantity, String? note, int? course, bool? held}) async {
    _mayWrite();
    final text = note?.trim() ?? '';
    return _view(await _edit(uid, (o) {
      final line = _changeable(o, lineUid);
      final more = quantity - line.quantity;
      if (more > 0) {
        final wanted = <String, ({String name, double quantity})>{};
        for (final l in o.lines.where((l) => l.uid == lineUid || l.parentUid == lineUid)) {
          wanted[l.productUid] = (
            name: l.productName,
            quantity: (wanted[l.productUid]?.quantity ?? 0) + more * _factor(l.productUid, l.unitId),
          );
        }
        _available(wanted);
      }
      return o.withLines([
        for (final l in o.lines)
          if (l.uid == lineUid)
            l.copyWith(
                quantity: quantity,
                note: text,
                clearNote: text.isEmpty,
                course: course,
                held: held)
          else if (l.parentUid == lineUid)
            l.copyWith(quantity: quantity, course: course, held: held)
          else
            l,
      ]);
    }));
  }

  Future<RestaurantOrder> removeItem(String uid, String lineUid) async {
    _mayWrite();
    return _view(await _edit(uid, (o) {
      _changeable(o, lineUid);
      return o.withLines([
        for (final l in o.lines)
          if (l.uid != lineUid && l.parentUid != lineUid) l,
      ]);
    }));
  }

  // ---------------------------------------------------------------- slips

  /// Where [category] prints: its route, else the default station, else the
  /// first one by name — the server's own rule.
  PrepStation? _stationFor(String? category) {
    final active = stations().where((s) => s.active).toList();
    final route = CategoryRoute.find(
        routes().where((r) => active.any((s) => s.uid == r.stationUid)).toList(), category ?? '');
    if (route != null) return active.firstWhere((s) => s.uid == route.stationUid);
    if (active.isEmpty) return null;
    return active.where((s) => s.isDefault).firstOrNull ??
        (active..sort((a, b) => a.name.toLowerCase().compareTo(b.name.toLowerCase()))).first;
  }

  /// Sends the unsent items to the kitchen and bar, those added here and those
  /// the server had but nobody sent before the outage; with [course] (or
  /// [fire]) the held items of that course too.
  Future<OrderWithSlips> send(String uid,
      {bool fire = false, int? course, String? waiterUid, String waiterName = ''}) async {
    _mayWrite();
    final ctx = context();
    final by = waiterUid ?? ctx.meUid;
    final byName = waiterUid == null ? ctx.meName : waiterName;
    final now = clock().toUtc();
    var round = 0;
    var sent = <String>{};
    final saved = await _edit(uid, (o) {
      bool goes(OfflineOrderLine l) =>
          !l.sent && (!l.held || (fire && (course == null || l.course == course)));
      final lines = [...o.unsentServerLines.where(goes), ...o.lines];
      sent = {for (final l in lines.where(goes)) l.uid};
      if (sent.isEmpty) _refuse(L10n.ui.restRegNothingSent);
      round = 1 +
          [
            for (final l in _view(o).lines) l.fireRound ?? 0,
          ].fold(0, (a, b) => a > b ? a : b);
      final stationOf = <String, PrepStation?>{
        for (final l in lines)
          if (l.parentUid == null) l.uid: _stationFor(catalog.product(l.productUid)?.category),
      };
      return o.copyWith(lines: [
        for (final l in lines)
          if (!sent.contains(l.uid))
            l
          else
            () {
              final s = stationOf[l.parentUid ?? l.uid];
              return l.copyWith(
                  held: false,
                  sentAt: now,
                  round: round,
                  sentByUid: by,
                  sentByName: byName,
                  stationUid: s?.uid,
                  stationName: s?.name);
            }(),
      ]);
    });
    final view = saved.toView(servicePercent: _percent(saved));
    return OrderWithSlips(
        RestaurantOrder.fromJson(view),
        _slips(view, (l) => sent.contains(asStr(l['uid'])),
            round: round, reprint: false, byName: byName, at: now));
  }

  /// The slips of [round] (null = the latest) again, for a reprint.
  List<PrepSlip> slips(String uid, {int? round, String? stationUid}) {
    final o = _draft(uid);
    final view = o.toView();
    final rounds = [
      for (final l in RestaurantOrder.fromJson(view).lines)
        if (l.isSent) l.fireRound ?? 0
    ];
    if (rounds.isEmpty) return const [];
    final r = round ?? rounds.reduce((a, b) => a > b ? a : b);
    String? byName;
    for (final l in o.lines) {
      if (l.round == r) byName = l.sentByName;
    }
    return _slips(
        view,
        (l) =>
            asStr(l['status']) == 'SENT' &&
            asInt(l['fireRound']) == r &&
            (stationUid == null || asStr(l['prepStationUid']) == stationUid),
        round: r,
        reprint: true,
        byName: byName ?? o.waiterName,
        at: clock().toUtc());
  }

  /// One slip per station, by course, each item followed by its add-ons.
  List<PrepSlip> _slips(Map<String, dynamic> view, bool Function(Map<String, dynamic>) on,
      {required int round,
      required bool reprint,
      required String byName,
      required DateTime at}) {
    final byStation = <String, List<Map<String, dynamic>>>{};
    for (final l in asList(view['lines'], (l) => l).where(on)) {
      final s = asStr(l['prepStationUid']);
      if (s != null) byStation.putIfAbsent(s, () => []).add(l);
    }
    final known = {for (final s in stations()) s.uid: s};
    final out = <PrepSlip>[];
    for (final e in byStation.entries) {
      final s = known[e.key];
      if (s == null) continue;
      final uids = {for (final l in e.value) asStr(l['uid'])};
      final items = e.value.where((l) => l['parentLineUid'] == null).toList();
      final sorted = [
        for (final c in {for (final l in items) asIntOr(l['course'], 1)}.toList()..sort())
          ...items.where((l) => asIntOr(l['course'], 1) == c),
      ];
      final ordered = [
        for (final item in sorted) ...[
          item,
          ...e.value.where((l) => l['parentLineUid'] == item['uid']),
        ],
        ...e.value.where((l) => l['parentLineUid'] != null && !uids.contains(l['parentLineUid'])),
      ];
      out.add(PrepSlip(
        isVoid: false,
        stationUid: s.uid,
        stationName: s.name,
        printerHost: s.printerHost,
        printerPort: s.printerPort,
        orderNumber: asStrOr(view['orderNumber']),
        takeaway: asStr(view['orderType']) == 'TAKEAWAY',
        tableName: asStr(view['tableName']),
        guestCount: asInt(view['guestCount']),
        round: round,
        reprint: reprint,
        byName: byName,
        at: at,
        lineUids: [for (final l in ordered) asStrOr(l['uid'])],
        lines: [
          for (final l in ordered)
            PrepSlipLine(
              productName: asStrOr(l['productName'], 'Item'),
              unitName: asStr(l['unitName']),
              quantity: asNumOr(l['quantity']),
              note: asStr(l['note']),
              addOn: l['parentLineUid'] != null,
              course: asIntOr(l['course'], 1),
            ),
        ],
      ));
    }
    return out;
  }

  // ---------------------------------------------------------------- money

  int get _minor => minorUnitsFor(context().currency);

  OfflineOrderPrice price(String uid) => _price(_draft(uid));

  OfflineOrderPrice _price(OfflineOrder o) {
    final ctx = context();
    final t = L10n.ui;
    if (o.orderType == 'DELIVERY') _refuse(t.restOffNeedsInternet);
    // Only the walk-in's prices are saved: another customer's bill waits.
    final named = asStr(o.base?['customerId']);
    if (ctx.walkIn == null) _refuse(t.offCtlNoWalkIn);
    if (named != null && named != ctx.walkIn!.id) _refuse(t.offCtlWalkInOnly);
    final active = _view(o).activeLines;
    if (active.isEmpty) _refuse(t.restRegAddItemFirst);

    // Identical items together, first seen first: what the server's bill does.
    final quantities = <(String, String), double>{};
    final firstOf = <(String, String), RestaurantOrderLine>{};
    for (final l in active) {
      final key = (l.productId, l.unitId);
      firstOf.putIfAbsent(key, () => l);
      quantities[key] = (quantities[key] ?? 0) + l.quantity;
    }
    final lines = <OfflineLine>[];
    for (final e in quantities.entries) {
      final l = firstOf[e.key]!;
      final p = catalog.product(l.productUid ?? '') ?? _productById(l.productId);
      Unit? unit;
      for (final u in [...ctx.unitsByUid.values, ...catalog.snapshot.units.values]) {
        if (u.id == l.unitId) unit = u;
      }
      final price =
          p == null || unit == null ? null : catalog.price(p.uid, unitUid: unit.uid);
      if (p == null || unit == null || price == null) {
        _refuse(t.offCtlNoSavedPrice(l.productName));
      }
      lines.add(OfflineLine(
        productId: p.id,
        productUid: p.uid,
        productCode: p.code,
        productName: p.name,
        unitId: unit.id,
        unitName: unit.name,
        quantity: e.value,
        unitPrice: price.amount,
        priceInclusive: price.vatInclusive,
        vatFraction: ctx.vatFraction(p.vatStatus),
        vatStatus: p.vatStatus,
      ));
    }
    final minor = _minor;
    var food = 0.0, net = 0.0, vat = 0.0;
    for (final l in lines) {
      final a = l.amounts(minor);
      food += a.gross;
      net += a.net;
      vat += a.vat;
    }
    final percent = _percent(o);
    final charge = percent > 0 ? roundMinor(food * percent / 100, minor) : 0.0;
    final s = settings;
    final chargeItem = catalog.product(s?.serviceChargeProductUid ?? '');
    final status = chargeItem?.vatStatus ?? 'STANDARD';
    final fraction = ctx.vatFraction(status);
    final chargeNet = roundMinor(charge / (1 + fraction), minor);
    return OfflineOrderPrice(
      lines: lines,
      food: food,
      net: roundMinor(net + chargeNet, minor),
      vat: roundMinor(vat + charge - chargeNet, minor),
      percent: percent,
      charge: charge,
      chargeName: chargeItem?.name ?? s?.serviceChargeProductName ?? t.restOffChargeName,
      chargeVatFraction: fraction,
      chargeVatStatus: status,
    );
  }

  /// Prices the order and records its bill, to be printed.
  Future<RestaurantBill> bill(String uid) async {
    _mayWrite();
    final now = clock().toUtc();
    late OfflineOrderPrice priced;
    final saved = await _edit(uid, (o) {
      priced = _price(o);
      return o.copyWith(
          billedAt: now, billedTotal: priced.total, billPrints: o.billPrints + 1);
    });
    final view = _view(saved);
    final minor = _minor;
    return RestaurantBill(
      orderUid: view.uid,
      orderNumber: view.orderNumber,
      takeaway: view.takeaway,
      tableName: view.tableName,
      guestCount: view.guestCount,
      serverName: view.waiterName,
      billedAt: now,
      printCount: view.billPrintCount,
      currency: context().currency,
      lines: [
        for (final l in priced.lines)
          BillLine(
            productName: l.productName,
            quantity: l.quantity,
            unitPrice: l.priceInclusive
                ? l.unitPrice
                : roundMinor(l.unitPrice * (1 + l.vatFraction), minor),
            amount: l.amounts(minor).gross,
          ),
      ],
      netTotal: priced.net,
      vatTotal: priced.vat,
      grossTotal: priced.total,
      unsentLineCount: view.lines.where((l) => l.isPending).length,
      customerName: view.customerName,
      charges: BillCharges(
        servicePercent: priced.percent,
        serviceAmount: priced.charge,
        serviceRemoved: view.charges?.serviceRemoved ?? false,
      ),
    );
  }

  /// Takes payment. The sale, its tips and the order marked paid are one write;
  /// a payment that got no answer online goes again under its own key.
  Future<OfflineSale> pay(
    String uid, {
    required List<OfflineTender> tendered,
    List<TipEntry> tips = const [],
    bool ageVerified = false,
  }) async {
    _mayWrite(money: true);
    final ctx = context();
    final shift = ctx.shift;
    if (shift == null) _refuse(L10n.ui.offCtlOpenShiftFirst);
    final draft = _draft(uid);
    if (asBool(draft.base?['offlinePaymentHeld'])) _refuse(L10n.ui.restOffPaymentHeld);
    final known = queue.order(uid) != null;
    final now = clock().toUtc();
    final offKey = offlineShiftKeyOf(shift);
    final cash = tendered
        .where((t) => t.type == TenderType.cash)
        .fold(0.0, (s, t) => s + t.amount);
    _checkTenders(draft, tendered);
    final sale = await queue.payOrder(
      uid,
      tillCode: ctx.till.code,
      tillUid: ctx.till.uid,
      create: known ? (_, _) => _refuse(L10n.ui.restOffAlreadyPaid) : _adopt(uid),
      build: (order, number, unansweredKey) {
        final priced = _price(order);
        return OfflineSale(
          idempotencyKey: unansweredKey ?? const Uuid().v4(),
          offlineNumber: number,
          soldAt: now,
          tillUid: ctx.till.uid,
          branchUid: ctx.branchUid,
          sessionUid: offKey == null ? shift.uid : null,
          sessionClientKey: offKey,
          customerId: ctx.walkIn!.id,
          customerName: ctx.walkIn!.displayName,
          currency: ctx.currency,
          lines: priced.lines,
          tenders: recordedTenders(priced.total, tendered),
          grossTotal: priced.total,
          ageVerified: ageVerified,
          cashierName: ctx.meName,
          periodKey: ctx.periodKey,
          cashTendered: cash > 0 ? cash : null,
          rungByUid: ctx.meUid,
          restaurant: OfflineRestaurantBill(
            clientKey: order.clientKey,
            orderUid: order.orderUid,
            lines: [
              for (final l in _view(order).activeLines) (uid: l.uid, quantity: l.quantity)
            ],
            serviceChargePercent: priced.percent,
            serviceChargeAmount: priced.charge,
            tips: tips,
            chargeName: priced.chargeName,
            chargeVatFraction: priced.chargeVatFraction,
            chargeVatStatus: priced.chargeVatStatus,
          ),
        );
      },
    );
    changed();
    return sale;
  }

  void _checkTenders(OfflineOrder o, List<OfflineTender> tendered) {
    final problem = offlineTenderProblem(_price(o).total, tendered);
    if (problem != null) _refuse(problem);
  }
}
