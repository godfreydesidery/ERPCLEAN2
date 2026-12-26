import '../core/api/api_exception.dart';
import '../core/json.dart';
import '../l10n/l10n.dart';
import '../models/restaurant.dart';
import '../services/restaurant_service.dart';
import '../state/pending_money_store.dart';
import 'offline_restaurant.dart';

/// The restaurant calls the register makes: to the server while it answers, to
/// [OfflineRestaurantDesk] while the main till is offline (ERP ADR-0085 D).
///
/// Like the offline-aware catalogue it sits at the service seam, so the
/// register works the same way in both. What needs a manager or the server is
/// refused here, each with its own words; the register also refuses before it
/// asks anything, so nobody fetches a manager for nothing.
class OfflineAwareRestaurantService extends RestaurantService {
  OfflineAwareRestaurantService(
    super.api, {
    required OfflineRestaurantDesk desk,
    required bool Function() isOffline,
    required String? Function() keepsFloorFor,
    required Future<String> Function(String waiterUid) waiterName,
  })  : _desk = desk,
        _offline = isOffline,
        _keepsFloorFor = keepsFloorFor,
        _waiterName = waiterName;

  final OfflineRestaurantDesk _desk;
  final bool Function() _offline;

  /// The branch whose floor this device saves (the main till online), or null.
  final String? Function() _keepsFloorFor;
  final Future<String> Function(String waiterUid) _waiterName;

  static Never _refuse(String message) => throw RestaurantOfflineRefusal(message);
  Never _needsManager() => _refuse(L10n.ui.restOffNeedsManager);
  Never _notPossible() => _refuse(L10n.ui.restOffNotPossible);
  Never _needsInternet() => _refuse(L10n.ui.restOffNeedsInternet);

  /// The main till keeps each order as the server just answered it, so a line
  /// that drops a second later does not lose the last items.
  @override
  RestaurantOrder readOrder(dynamic data) {
    final branch = _keepsFloorFor();
    if (branch != null) {
      _desk.floor.noteOrder(asMap(data), branchUid: branch);
      _desk.sawOrder(asMap(data));
    }
    return super.readOrder(data);
  }

  Future<String> _nameOf(String? waiterUid) async =>
      waiterUid == null ? '' : await _waiterName(waiterUid);

  // ---------------------------------------------------------------- floor

  @override
  Future<List<RestaurantTable>> listTables() async =>
      _offline() ? _desk.tables() : super.listTables();

  @override
  Future<List<PrepStation>> listStations() async =>
      _offline() ? _desk.stations() : super.listStations();

  @override
  Future<List<CategoryRoute>> listCategoryRoutes() async =>
      _offline() ? _desk.routes() : super.listCategoryRoutes();

  @override
  Future<CategoryRoute> setCategoryRoute(String category, String stationUid) async =>
      _offline() ? _needsInternet() : super.setCategoryRoute(category, stationUid);

  @override
  Future<List<ModifierGroup>> listModifierGroups() async =>
      _offline() ? _desk.modifierGroups() : super.listModifierGroups();

  @override
  Future<Map<String, List<String>>> listModifierLinks() async =>
      _offline() ? _desk.modifierLinks() : super.listModifierLinks();

  @override
  Future<RestaurantSettings?> settings() async =>
      _offline() ? _desk.settings : super.settings();

  // ---------------------------------------------------------------- orders

  @override
  Future<List<RestaurantOrder>> listLiveOrders({String? tableUid}) async => _offline()
      ? _desk.liveOrders(tableUid: tableUid)
      : super.listLiveOrders(tableUid: tableUid);

  @override
  Future<List<PaidOrder>> listPaidToday() async =>
      _offline() ? _desk.paidHere() : super.listPaidToday();

  @override
  Future<RestaurantOrder> get(String uid) async => _offline() ? _desk.get(uid) : super.get(uid);

  @override
  Future<RestaurantQuote> quote(String uid,
      {String? customerId, required String currency, double? percent, double? amount}) async {
    if (!_offline()) {
      return super.quote(uid,
          customerId: customerId, currency: currency, percent: percent, amount: amount);
    }
    if (percent != null || amount != null) _needsManager();
    final p = _desk.price(uid);
    return RestaurantQuote(
      undiscountedTotal: p.total,
      discountTotal: 0,
      grossTotal: p.total,
      charges: BillCharges(servicePercent: p.percent, serviceAmount: p.charge),
    );
  }

  @override
  Future<RestaurantOrder> open(
      {String? tableUid,
      int? guestCount,
      String? waiterUid,
      String? customerName,
      DeliveryInfo? delivery,
      bool waiterUnconfirmed = false}) async {
    if (!_offline()) {
      return super.open(
          tableUid: tableUid,
          guestCount: guestCount,
          waiterUid: waiterUid,
          customerName: customerName,
          delivery: delivery);
    }
    if (delivery != null) _needsInternet();
    return _desk.open(
        tableUid: tableUid,
        guestCount: guestCount,
        customerName: customerName,
        waiterUid: waiterUid,
        waiterName: await _nameOf(waiterUid),
        waiterUnconfirmed: waiterUnconfirmed);
  }

  @override
  Future<RestaurantOrder> setCustomerName(String uid, String customerName) async => _offline()
      ? _desk.setCustomerName(uid, customerName)
      : super.setCustomerName(uid, customerName);

  @override
  Future<RestaurantOrder> moveTo(String uid, String tableUid) async =>
      _offline() ? _notPossible() : super.moveTo(uid, tableUid);

  /// On the main till an item gets its uid before it goes to the server, kept
  /// sealed, so a lost answer neither loses nor doubles it. Every other device
  /// sends none, and the server puts equal items on one line as it always did.
  @override
  Future<RestaurantOrder> addItem(String uid,
      {required String productId,
      required String unitId,
      double? quantity,
      String? note,
      List<String> optionUids = const [],
      int? course,
      bool held = false,
      String? lineUid,
      Map<String, String> addOnUids = const {}}) async {
    if (_offline()) {
      return _desk.addItem(uid,
          productId: productId,
          unitId: unitId,
          quantity: quantity,
          note: note,
          optionUids: optionUids,
          course: course,
          held: held);
    }
    Future<RestaurantOrder> post(String? lineUid, Map<String, String> addOnUids) =>
        super.addItem(uid,
            productId: productId,
            unitId: unitId,
            quantity: quantity,
            note: note,
            optionUids: optionUids,
            course: course,
            held: held,
            lineUid: lineUid,
            addOnUids: addOnUids);
    final branch = _keepsFloorFor();
    if (branch == null) return post(lineUid, addOnUids);
    final add = await _desk.beginAdd(uid,
        branchUid: branch,
        productId: productId,
        unitId: unitId,
        quantity: quantity,
        note: note,
        optionUids: optionUids,
        course: course,
        held: held);
    try {
      final order = await post(add.uid, add.addOnUids);
      await _desk.endAdd(add, answer: order);
      // Switched offline while it was on its way: the order goes on here.
      return _offline() ? _desk.get(uid) : order;
    } on ApiException catch (e) {
      await _desk.endAdd(add, refused: !e.isAmbiguous && (e.statusCode ?? 0) < 500);
      rethrow;
    } catch (_) {
      await _desk.endAdd(add);
      rethrow;
    }
  }

  @override
  Future<RestaurantOrder> changeItem(String uid, String lineUid,
          {required double quantity, String? note, int? course, bool? held}) async =>
      _offline()
          ? _desk.changeItem(uid, lineUid,
              quantity: quantity, note: note, course: course, held: held)
          : super.changeItem(uid, lineUid,
              quantity: quantity, note: note, course: course, held: held);

  @override
  Future<RestaurantOrder> removeItem(String uid, String lineUid) async =>
      _offline() ? _desk.removeItem(uid, lineUid) : super.removeItem(uid, lineUid);

  // ---------------------------------------------------------------- slips

  @override
  Future<OrderWithSlips> send(String uid, {String? waiterUid}) async => _offline()
      ? _desk.send(uid, waiterUid: waiterUid, waiterName: await _nameOf(waiterUid))
      : super.send(uid, waiterUid: waiterUid);

  @override
  Future<OrderWithSlips> fire(String uid, {int? course, String? waiterUid}) async => _offline()
      ? _desk.send(uid,
          fire: true,
          course: course,
          waiterUid: waiterUid,
          waiterName: await _nameOf(waiterUid))
      : super.fire(uid, course: course, waiterUid: waiterUid);

  /// Without internet a station's feed is quiet, and it goes on from the same
  /// moment afterwards. Slips sent on this till print on this till.
  @override
  Future<({DateTime until, List<PrepSlip> slips})> stationSlips(String stationUid,
          {DateTime? since}) async =>
      _offline()
          ? (until: since ?? DateTime.now(), slips: const <PrepSlip>[])
          : super.stationSlips(stationUid, since: since);

  @override
  Future<List<PrepSlip>> slips(String uid, {int? round, String? stationUid}) async => _offline()
      ? _desk.slips(uid, round: round, stationUid: stationUid)
      : super.slips(uid, round: round, stationUid: stationUid);

  // ---------------------------------------------------------------- what waits for the server

  @override
  Future<OrderWithSlips> voidItem(String uid, String lineUid,
          {required String reason,
          double? quantity,
          String? authorisedByUid,
          VoidOutcome? outcome}) async =>
      _offline()
          ? _needsManager()
          : super.voidItem(uid, lineUid,
              reason: reason,
              quantity: quantity,
              authorisedByUid: authorisedByUid,
              outcome: outcome);

  @override
  Future<OrderWithSlips> cancel(String uid,
          {String? reason, String? authorisedByUid, VoidOutcome? outcome}) async =>
      _offline()
          ? _needsManager()
          : super.cancel(uid,
              reason: reason, authorisedByUid: authorisedByUid, outcome: outcome);

  @override
  Future<({RestaurantOrder original, RestaurantOrder created})> split(
          String uid, Map<String, double> items) async =>
      _offline() ? _notPossible() : super.split(uid, items);

  @override
  Future<RestaurantOrder> transfer(String uid,
          {required String toWaiterUid,
          String? actingWaiterUid,
          String? authorisedByUid}) async =>
      _offline()
          ? _notPossible()
          : super.transfer(uid,
              toWaiterUid: toWaiterUid,
              actingWaiterUid: actingWaiterUid,
              authorisedByUid: authorisedByUid);

  @override
  Future<RestaurantOrder> merge(String uid, String fromOrderUid) async {
    if (_offline()) _notPossible();
    final merged = await super.merge(uid, fromOrderUid);
    final branch = _keepsFloorFor();
    if (branch != null) {
      // The merged order is closed; its items must not be on the saved floor twice.
      await _desk.floor
          .noteOrder({'uid': fromOrderUid, 'status': 'CANCELLED'}, branchUid: branch);
    }
    return merged;
  }

  @override
  Future<RestaurantOrder> removeServiceCharge(String uid,
          {required String reason, String? authorisedByUid}) async =>
      _offline()
          ? _needsManager()
          : super.removeServiceCharge(uid, reason: reason, authorisedByUid: authorisedByUid);

  @override
  Future<RestaurantOrder> restoreServiceCharge(String uid, {String? authorisedByUid}) async =>
      _offline()
          ? _needsManager()
          : super.restoreServiceCharge(uid, authorisedByUid: authorisedByUid);

  // ---------------------------------------------------------------- bill and money

  @override
  Future<RestaurantBill> bill(String uid, {String? customerId, required String currency}) async =>
      _offline() ? _desk.bill(uid) : super.bill(uid, customerId: customerId, currency: currency);

  /// Offline the payment sheet pays through the desk: the sale is written on
  /// this device and there is no invoice yet to answer with.
  @override
  Future<RestaurantPayment> pay(String uid, Map<String, dynamic> body,
          {required String idempotencyKey}) async =>
      _offline() ? _needsInternet() : super.pay(uid, body, idempotencyKey: idempotencyKey);

  @override
  Future<List<SoldOutMark>?> listSoldOut() async =>
      _offline() ? _desk.soldOut() : super.listSoldOut();

  @override
  Future<void> markSoldOut(String productUid, double limitQty) async =>
      _offline() ? _needsInternet() : super.markSoldOut(productUid, limitQty);

  @override
  Future<void> clearSoldOut(String productUid) async =>
      _offline() ? _needsInternet() : super.clearSoldOut(productUid);

  @override
  Future<List<RestaurantTip>?> listTips(String orderUid) async =>
      _offline() ? _needsInternet() : super.listTips(orderUid);

  @override
  Future<void> voidTip(String tipUid, {required String reason, String? authorisedByUid}) async =>
      _offline()
          ? _needsInternet()
          : super.voidTip(tipUid, reason: reason, authorisedByUid: authorisedByUid);

  @override
  Future<List<TipBalance>?> tipBalances(String sessionUid) async =>
      _offline() ? _needsInternet() : super.tipBalances(sessionUid);

  @override
  Future<dynamic> sendMoney(PendingMoney m) async =>
      _offline() ? _needsInternet() : super.sendMoney(m);

  // ---------------------------------------------------------------- bookings and deliveries

  @override
  Future<List<Reservation>?> listReservations(DateTime day) async =>
      _offline() ? _needsInternet() : super.listReservations(day);

  @override
  Future<RestaurantOrder> seatReservation(String uid,
          {String? tableUid, String? waiterUid}) async =>
      _offline()
          ? _needsInternet()
          : super.seatReservation(uid, tableUid: tableUid, waiterUid: waiterUid);

  @override
  Future<List<Rider>?> listRiders() async => _offline() ? _needsInternet() : super.listRiders();

  @override
  Future<List<RestaurantOrder>?> listDeliveries() async =>
      _offline() ? _needsInternet() : super.listDeliveries();

  @override
  Future<RestaurantOrder> changeDelivery(String uid, DeliveryInfo d) async =>
      _offline() ? _needsInternet() : super.changeDelivery(uid, d);
}
