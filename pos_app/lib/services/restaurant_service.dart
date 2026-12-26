import 'package:flutter/foundation.dart' show protected;

import '../core/api/api_client.dart';
import '../core/api/api_exception.dart';
import '../core/json.dart';
import '../models/restaurant.dart';
import '../state/pending_money_store.dart';

/// Restaurant orders (ERP ADR-0065). Order → send (slips per station) → bill →
/// pay (an ordinary POS sale). Every call works in the till's active branch.
class RestaurantService {
  RestaurantService(this._api);
  final ApiClient _api;

  static const _base = '/restaurant';
  static const _orders = '$_base/orders';

  /// One order as the server answered it. The offline-aware service also keeps
  /// it for the main till (ERP ADR-0085 D-1).
  @protected
  RestaurantOrder readOrder(dynamic data) => RestaurantOrder.fromJson(asMap(data));

  OrderWithSlips _readSent(dynamic data) {
    final j = asMap(data);
    readOrder(j['order']);
    return OrderWithSlips.fromJson(j);
  }

  RestaurantPayment _readPaid(dynamic data) {
    final j = asMap(data);
    readOrder(j['order']);
    return RestaurantPayment.fromJson(j);
  }

  // ---------------------------------------------------------------- floor

  Future<List<RestaurantTable>> listTables() async =>
      asList(await _api.get('$_base/tables'), RestaurantTable.fromJson);

  Future<List<PrepStation>> listStations() async =>
      asList(await _api.get('$_base/prep-stations'), PrepStation.fromJson);

  /// Where each department prints in this branch.
  Future<List<CategoryRoute>> listCategoryRoutes() async =>
      asList(await _api.get('$_base/category-routes'), CategoryRoute.fromJson);

  /// Sends [category]'s items to [stationUid] from now on. The server only lets
  /// a product manager route a department that has no route yet (Tulia
  /// 2026-11-12); moving one is done in the ERP's Restaurant Setup.
  Future<CategoryRoute> setCategoryRoute(String category, String stationUid) async =>
      CategoryRoute.fromJson(asMap(await _api.put('$_base/category-routes/one',
          body: {'category': category.trim(), 'prepStationUid': stationUid})));

  /// The branch's waiters, for the sign-in tiles (J COB 2026-10-30).
  Future<List<RestaurantWaiter>> listWaiters() async =>
      asList(await _api.get('$_base/waiters'), RestaurantWaiter.fromJson);

  // ---------------------------------------------------------------- orders

  /// The branch's live orders (open and billed), optionally for one table.
  Future<List<RestaurantOrder>> listLiveOrders({String? tableUid}) async =>
      asList(await _api.get(_orders, query: {'tableUid': tableUid}),
          RestaurantOrder.fromJson);

  /// Today's paid orders in the branch (the "Completed" bills), newest first.
  Future<List<PaidOrder>> listPaidToday() async =>
      asList(await _api.get('$_orders/paid'), PaidOrder.fromJson);

  /// The order priced as it would be paid, with an optional discount. Read-only.
  Future<RestaurantQuote> quote(String uid,
          {String? customerId,
          required String currency,
          double? percent,
          double? amount}) async =>
      RestaurantQuote.fromJson(asMap(await _api.post('$_orders/uid/$uid/quote', body: {
        'customerId': ?customerId,
        'currency': currency,
        'discountPercent': ?percent,
        'discountAmount': ?amount,
      })));

  Future<RestaurantOrder> get(String uid) async =>
      readOrder(await _api.get('$_orders/uid/$uid'));

  /// Opens an order at [tableUid], or a takeaway when it is null.
  /// [waiterUid]: the waiter signed in on this shared till (ADR-0066 D-8); the
  /// server re-verifies it and records them as the order's server.
  /// [customerName]: whose table it is, printed on the bill; blank = none.
  /// [delivery] makes it a delivery order (ADR-0085 C-4).
  /// [waiterUnconfirmed]: the cashier picked the waiter's name without a PIN,
  /// which only happens without internet; the server is not told online.
  Future<RestaurantOrder> open(
          {String? tableUid,
          int? guestCount,
          String? waiterUid,
          String? customerName,
          DeliveryInfo? delivery,
          bool waiterUnconfirmed = false}) async =>
      readOrder(await _api.post(_orders, body: {
        'orderType': delivery != null
            ? 'DELIVERY'
            : tableUid == null
                ? 'TAKEAWAY'
                : 'DINE_IN',
        'tableUid': ?tableUid,
        'guestCount': ?guestCount,
        'waiterUid': ?waiterUid,
        if (customerName != null && customerName.trim().isNotEmpty)
          'customerName': customerName.trim(),
        'delivery': ?delivery?.toJson(),
      }));

  /// Sets whose table it is; '' removes the name.
  Future<RestaurantOrder> setCustomerName(String uid, String customerName) async =>
      readOrder(
          await _api.patch('$_orders/uid/$uid', body: {'customerName': customerName.trim()}));

  Future<RestaurantOrder> moveTo(String uid, String tableUid) async =>
      readOrder(
          await _api.patch('$_orders/uid/$uid', body: {'tableUid': tableUid}));

  /// Adds an item. [lineUid] and [addOnUids] (choice → uid, for the choices with
  /// a price) are made by the till, so the same add sent twice is one line; an
  /// older server ignores them.
  Future<RestaurantOrder> addItem(String uid,
          {required String productId,
          required String unitId,
          double? quantity,
          String? note,
          List<String> optionUids = const [],
          int? course,
          bool held = false,
          String? lineUid,
          Map<String, String> addOnUids = const {}}) async =>
      readOrder(await _api.post('$_orders/uid/$uid/lines', body: {
        'uid': ?lineUid,
        if (addOnUids.isNotEmpty) 'addOnUids': addOnUids,
        'productId': productId,
        'unitId': unitId,
        'quantity': ?quantity,
        'note': ?note,
        if (optionUids.isNotEmpty) 'modifierOptionUids': optionUids,
        'course': ?course,
        if (held) 'held': true,
      }));

  /// Changes an item that has not been sent yet.
  Future<RestaurantOrder> changeItem(String uid, String lineUid,
          {required double quantity, String? note, int? course, bool? held}) async =>
      readOrder(await _api.patch(
          '$_orders/uid/$uid/lines/uid/$lineUid',
          body: {'quantity': quantity, 'note': note, 'course': ?course, 'held': ?held}));

  /// Releases held items — of [course], or all — and sends them ("mains now").
  Future<OrderWithSlips> fire(String uid, {int? course, String? waiterUid}) async =>
      _readSent(await _api.post('$_orders/uid/$uid/fire',
          body: {'course': ?course, 'waiterUid': ?waiterUid}));

  // ---------------------------------------------------------------- choices (ADR-0066 D-4)

  /// The active choices of the company's menu.
  Future<List<ModifierGroup>> listModifierGroups() async =>
      ModifierGroup.activeFrom(await _api.get('$_base/modifier-groups'));

  /// Product uid → the uids of the groups it offers, in order.
  Future<Map<String, List<String>>> listModifierLinks() async {
    final data = await _api.get('$_base/modifier-links');
    final out = <String, List<String>>{};
    if (data is List) {
      for (final m in data.whereType<Map>()) {
        final uid = m['productUid']?.toString();
        final groups = (m['groupUids'] as List? ?? const []).map((e) => e.toString()).toList();
        if (uid != null && groups.isNotEmpty) out[uid] = groups;
      }
    }
    return out;
  }

  /// Removes an item that has not been sent yet.
  Future<RestaurantOrder> removeItem(String uid, String lineUid) async =>
      readOrder(await _api.delete('$_orders/uid/$uid/lines/uid/$lineUid'));

  /// Fires every unsent item; returns one slip per station to print.
  Future<OrderWithSlips> send(String uid, {String? waiterUid}) async =>
      _readSent(await _api.post('$_orders/uid/$uid/send',
          body: waiterUid == null ? null : {'waiterUid': waiterUid}));

  /// A station's slips sent or voided after [since] — for a device that prints
  /// the station itself. [since] null starts the cursor now (no history).
  Future<({DateTime until, List<PrepSlip> slips})> stationSlips(String stationUid,
      {DateTime? since}) async {
    final data = asMap(await _api.get('$_base/kitchen/slips', query: {
      'stationUid': stationUid,
      'since': since?.toUtc().toIso8601String(),
    }));
    return (
      until: asDate(data['until']) ?? DateTime.now(),
      slips: asList(data['slips'], PrepSlip.fromJson),
    );
  }

  /// Slips rebuilt for a reprint ([round] null = the latest).
  Future<List<PrepSlip>> slips(String uid, {int? round, String? stationUid}) async =>
      asList(
          await _api.get('$_orders/uid/$uid/slips',
              query: {'round': round, 'stationUid': stationUid}),
          PrepSlip.fromJson);

  /// Voids a SENT item. [authorisedByUid] is a manager step-up, when the cashier
  /// may not void alone. [quantity] null voids the whole line.
  Future<OrderWithSlips> voidItem(String uid, String lineUid,
          {required String reason,
          double? quantity,
          String? authorisedByUid,
          VoidOutcome? outcome}) async =>
      _readSent(await _api.post(
          '$_orders/uid/$uid/lines/uid/$lineUid/void',
          body: {
            'reason': reason,
            'quantity': ?quantity,
            'authorisedByUid': ?authorisedByUid,
            'outcome': ?outcome?.wire,
          }));

  Future<OrderWithSlips> cancel(String uid,
          {String? reason, String? authorisedByUid, VoidOutcome? outcome}) async =>
      _readSent(await _api.post('$_orders/uid/$uid/cancel', body: {
        'reason': ?reason,
        'authorisedByUid': ?authorisedByUid,
        'outcome': ?outcome?.wire,
      }));

  /// Moves the chosen items (line uid → quantity) onto a new check at the same
  /// table (ADR-0066 D-2). Returns (what is left, the new check).
  Future<({RestaurantOrder original, RestaurantOrder created})> split(
      String uid, Map<String, double> items) async {
    final data = asMap(await _api.post('$_orders/uid/$uid/split', body: {
      'items': [
        for (final e in items.entries) {'lineUid': e.key, 'quantity': e.value},
      ],
    }));
    return (
      original: readOrder(data['original']),
      created: readOrder(data['created']),
    );
  }

  /// Moves every item of [fromOrderUid] onto order [uid] and closes it (D-3).
  /// Moves the order to another waiter (ADR-0067). [actingWaiterUid] is the
  /// waiter doing it when one is acting; then [authorisedByUid] is the manager
  /// who approved it at the till.
  Future<RestaurantOrder> transfer(String uid,
          {required String toWaiterUid, String? actingWaiterUid, String? authorisedByUid}) async =>
      readOrder(await _api.post('$_orders/uid/$uid/transfer', body: {
        'toWaiterUid': toWaiterUid,
        'actingWaiterUid': ?actingWaiterUid,
        'authorisedByUid': ?authorisedByUid,
      }));

  Future<RestaurantOrder> merge(String uid, String fromOrderUid) async =>
      readOrder(await _api.post('$_orders/uid/$uid/merge',
          body: {'fromOrderUid': fromOrderUid}));

  /// Prices the order for [customerId] and records the bill.
  Future<RestaurantBill> bill(String uid,
          {String? customerId, required String currency}) async =>
      RestaurantBill.fromJson(asMap(await _api.post('$_orders/uid/$uid/bill', body: {
        'customerId': ?customerId,
        'currency': currency,
      })));

  /// Takes payment: the order becomes a POS sale. Reuse [idempotencyKey] on a
  /// retry — the same sale comes back, never a second one.
  Future<RestaurantPayment> pay(String uid, Map<String, dynamic> body,
          {required String idempotencyKey}) async =>
      _readPaid(await _api.post('$_orders/uid/$uid/pay',
          body: body, idempotencyKey: idempotencyKey, xRequestId: idempotencyKey));

  // ================================================================ round 6 (ADR-0085)
  //
  // Each read below answers null when this server does not have the feature
  // (404), or this user may not use it (403): the till then hides it. Any other
  // failure is thrown, so a weak line does not hide what was there a moment ago.

  Future<T?> _ifOffered<T>(Future<dynamic> Function() read, T? Function(dynamic data) parse) async {
    try {
      return parse(await read());
    } on ApiException catch (e) {
      if (e.isNotFound || e.isForbidden || e.statusCode == 405) return null;
      rethrow;
    }
  }

  static List<T>? _listOrNull<T>(dynamic data, T Function(Map<String, dynamic>) item) =>
      data is List ? asList(data, item) : null;

  // ---------------------------------------------------------------- sold out (A-1)

  static const _soldOut = '$_base/sold-out';

  Future<List<SoldOutMark>?> listSoldOut() =>
      _ifOffered(() => _api.get(_soldOut), (d) => _listOrNull(d, SoldOutMark.fromJson));

  /// [limitQty] 0 = sold out, N = only N left from now. Again replaces it.
  Future<void> markSoldOut(String productUid, double limitQty) =>
      _api.put(_soldOut, body: {'productUid': productUid, 'limitQty': limitQty});

  Future<void> clearSoldOut(String productUid) =>
      _api.delete('$_soldOut/product/uid/$productUid');

  // ---------------------------------------------------------------- charges (A-2, A-3)

  Future<RestaurantSettings?> settings() =>
      _ifOffered(() => _api.get('$_base/settings'), RestaurantSettings.parse);

  /// Both open a billed order again: its printed bill no longer stands.
  Future<RestaurantOrder> removeServiceCharge(String uid,
          {required String reason, String? authorisedByUid}) async =>
      readOrder(await _api.post('$_orders/uid/$uid/service-charge/remove',
          body: {'reason': reason, 'authorisedByUid': ?authorisedByUid}));

  Future<RestaurantOrder> restoreServiceCharge(String uid, {String? authorisedByUid}) async =>
      readOrder(await _api.post('$_orders/uid/$uid/service-charge/restore',
          body: {'authorisedByUid': ?authorisedByUid}));

  // ---------------------------------------------------------------- tips (A-5)

  static String tipsPath(String orderUid) => '$_orders/uid/$orderUid/tips';
  static String tipPayoutPath(String sessionUid) => '/pos/sessions/uid/$sessionUid/tips/payout';

  /// The tips on an order that still stand.
  Future<List<RestaurantTip>?> listTips(String orderUid) => _ifOffered(
      () => _api.get(tipsPath(orderUid)),
      (d) => _listOrNull(d, RestaurantTip.fromJson)?.where((t) => !t.voided).toList());

  Future<void> voidTip(String tipUid, {required String reason, String? authorisedByUid}) =>
      _api.post('$_base/tips/uid/$tipUid/void',
          body: {'reason': reason, 'authorisedByUid': ?authorisedByUid});

  /// Every waiter with tips not paid out yet.
  Future<List<TipBalance>?> tipBalances(String sessionUid) => _ifOffered(
      () => _api.get('/pos/sessions/uid/$sessionUid/tips/balances'),
      (d) => _listOrNull(d, TipBalance.fromJson));

  /// Books a money entry under its own key; the same key again never books twice.
  Future<dynamic> sendMoney(PendingMoney m) =>
      _api.post(m.path, body: m.body, idempotencyKey: m.key, xRequestId: m.key);

  // ---------------------------------------------------------------- bookings (C-1, C-2)

  static const _reservations = '$_base/reservations';
  static String depositsPath(String uid) => '$_reservations/uid/$uid/deposits';

  static String _day(DateTime d) =>
      '${d.year.toString().padLeft(4, '0')}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';

  /// The branch's bookings on [day], by time.
  Future<List<Reservation>?> listReservations(DateTime day) => _ifOffered(
      () => _api.get(_reservations, query: {'from': _day(day), 'to': _day(day)}),
      (d) => _listOrNull(d, Reservation.fromJson)
        ?..sort((a, b) => (a.from ?? DateTime(0)).compareTo(b.from ?? DateTime(0))));

  Future<Reservation> getReservation(String uid) async =>
      Reservation.fromJson(asMap(await _api.get('$_reservations/uid/$uid')));

  /// Adds a booking, or changes [uid].
  Future<Reservation> saveReservation({
    String? uid,
    required String guestName,
    String? guestPhone,
    required int partySize,
    required DateTime from,
    required DateTime until,
    required List<String> tableUids,
    String? note,
  }) async {
    final body = {
      'guestName': guestName.trim(),
      if ((guestPhone ?? '').trim().isNotEmpty) 'guestPhone': guestPhone!.trim(),
      'partySize': partySize,
      'reservedFrom': from.toUtc().toIso8601String(),
      'reservedUntil': until.toUtc().toIso8601String(),
      'tableUids': tableUids,
      if ((note ?? '').trim().isNotEmpty) 'note': note!.trim(),
    };
    return Reservation.fromJson(asMap(uid == null
        ? await _api.post(_reservations, body: body)
        : await _api.put('$_reservations/uid/$uid', body: body)));
  }

  /// The guests are here: opens the order at [tableUid] (null = the booked one).
  Future<RestaurantOrder> seatReservation(String uid, {String? tableUid, String? waiterUid}) async =>
      readOrder(await _api.post('$_reservations/uid/$uid/seat',
          body: {'tableUid': ?tableUid, 'waiterUid': ?waiterUid}));

  Future<void> cancelReservation(String uid, String reason) =>
      _api.post('$_reservations/uid/$uid/cancel', body: {'reason': reason});

  Future<void> noShowReservation(String uid) =>
      _api.post('$_reservations/uid/$uid/no-show', body: const <String, dynamic>{});

  // ---------------------------------------------------------------- riders and deliveries (C-3, C-4)

  static const _riders = '$_base/riders';
  static String settlePath(String riderUid) => '$_riders/uid/$riderUid/settle';

  Future<List<Rider>?> listRiders() =>
      _ifOffered(() => _api.get(_riders), (d) => _listOrNull(d, Rider.fromJson));

  Future<void> saveRider({String? uid, required String name, String? phone, bool active = true}) {
    final body = {
      'name': name.trim(),
      if ((phone ?? '').trim().isNotEmpty) 'phone': phone!.trim(),
      'status': active ? 'ACTIVE' : 'INACTIVE',
    };
    return uid == null ? _api.post(_riders, body: body) : _api.put('$_riders/uid/$uid', body: body);
  }

  /// Delivery orders: every unpaid one and today's; null when not offered.
  Future<List<RestaurantOrder>?> listDeliveries() => _ifOffered(
      () => _api.get('$_base/deliveries'), (d) => _listOrNull(d, RestaurantOrder.fromJson));

  /// Changes where it goes, the fee or the rider (none = taken off).
  Future<RestaurantOrder> changeDelivery(String uid, DeliveryInfo d) async =>
      readOrder(await _api.put('$_orders/uid/$uid/delivery',
          body: {...d.toJson(), 'riderUid': d.riderUid ?? ''}));

  Future<RestaurantOrder> _deliveryStep(
          String uid, String step, Map<String, dynamic> body) async =>
      readOrder(await _api.post('$_orders/uid/$uid/delivery/$step', body: body));

  Future<RestaurantOrder> deliveryOut(String uid, {String? riderUid}) =>
      _deliveryStep(uid, 'out', {'riderUid': ?riderUid});

  Future<RestaurantOrder> deliveryDelivered(String uid) =>
      _deliveryStep(uid, 'delivered', const {});

  Future<RestaurantOrder> deliveryReturned(String uid, String reason) =>
      _deliveryStep(uid, 'returned', {'reason': reason});

  /// Money the riders carry for orders they took out.
  Future<List<RiderOwing>?> ridersOwing() => _ifOffered(
      () => _api.get('$_riders/owing'), (d) => _listOrNull(d, RiderOwing.fromJson));
}
