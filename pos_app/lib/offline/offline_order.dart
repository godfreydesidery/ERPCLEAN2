/// Restaurant orders worked on the main till without internet (ERP ADR-0085 D):
/// what the till keeps in its sealed queue, and the wire shapes that
/// `POST /pos/offline-sync` gained for them.
///
/// The till only ADDS to an order (D-4). An order from before the outage is
/// kept as the server last sent it ([OfflineOrder.base]) with the till's own
/// new lines beside it, so nothing of the server's is ever rewritten. The one
/// thing the till may do to a server line is send it, when nobody had: then the
/// line stands in [OfflineOrder.lines] too, under the server's uid.
library;

import '../core/json.dart';
import '../models/restaurant.dart';

/// The order number printed without internet: `R-{device}-{000012}` (D-3).
String formatOfflineOrderNumber(String deviceTag, int seq) =>
    'R-$deviceTag-${seq.toString().padLeft(6, '0')}';

/// One item the till added without internet, or a server item it sent.
class OfflineOrderLine {
  const OfflineOrderLine({
    required this.uid,
    this.parentUid,
    required this.productId,
    required this.productUid,
    required this.productName,
    required this.unitId,
    required this.unitName,
    required this.quantity,
    this.note,
    this.course = 1,
    this.held = false,
    required this.addedAt,
    this.sentAt,
    this.round,
    this.sentByUid,
    this.sentByName,
    this.stationUid,
    this.stationName,
    this.offered = false,
  });

  final String uid;

  /// Set on an add-on: the item it was chosen on.
  final String? parentUid;
  final String productId;
  final String productUid;
  final String productName;
  final String unitId;
  final String unitName;
  final double quantity;
  final String? note;
  final int course;
  final bool held;
  final DateTime addedAt;

  /// Set once its slip was made for the kitchen or bar.
  final DateTime? sentAt;
  final int? round;
  final String? sentByUid;
  final String? sentByName;
  final String? stationUid;
  final String? stationName;

  /// This line was in a sync call: the server may already have it, and it skips
  /// a uid it knows. So it may no longer change here.
  final bool offered;

  bool get sent => sentAt != null;

  OfflineOrderLine copyWith({
    double? quantity,
    String? note,
    bool clearNote = false,
    int? course,
    bool? held,
    DateTime? sentAt,
    int? round,
    String? sentByUid,
    String? sentByName,
    String? stationUid,
    String? stationName,
    bool? offered,
  }) =>
      OfflineOrderLine(
        uid: uid,
        parentUid: parentUid,
        productId: productId,
        productUid: productUid,
        productName: productName,
        unitId: unitId,
        unitName: unitName,
        quantity: quantity ?? this.quantity,
        note: clearNote ? null : (note ?? this.note),
        course: course ?? this.course,
        held: held ?? this.held,
        addedAt: addedAt,
        sentAt: sentAt ?? this.sentAt,
        round: round ?? this.round,
        sentByUid: sentByUid ?? this.sentByUid,
        sentByName: sentByName ?? this.sentByName,
        stationUid: stationUid ?? this.stationUid,
        stationName: stationName ?? this.stationName,
        offered: offered ?? this.offered,
      );

  /// A server line nobody has sent yet, exactly as the server gave it. The
  /// server has it, so nothing but sending it may happen here.
  factory OfflineOrderLine.ofServer(Map<String, dynamic> j, {required DateTime openedAt}) =>
      OfflineOrderLine(
        uid: asStrOr(j['uid']),
        parentUid: asStr(j['parentLineUid']),
        productId: asStrOr(j['productId']),
        productUid: asStrOr(j['productUid']),
        productName: asStrOr(j['productName'], 'Item'),
        unitId: asStrOr(j['unitId']),
        unitName: asStrOr(j['unitName']),
        quantity: asNumOr(j['quantity']),
        note: asStr(j['note']),
        course: asIntOr(j['course'], 1),
        held: asBool(j['held']),
        addedAt: openedAt,
        offered: true,
      );

  Map<String, dynamic> toWire() => {
        'uid': uid,
        'parentUid': ?parentUid,
        'productId': productId,
        'unitId': unitId,
        'quantity': quantity,
        'note': ?note,
        'course': course,
        'held': held,
        'addedAt': addedAt.toUtc().toIso8601String(),
        'sentAt': ?sentAt?.toUtc().toIso8601String(),
        'round': ?round,
        'sentByUid': ?sentByUid,
      };

  Map<String, dynamic> toJson() => {
        ...toWire(),
        'productUid': productUid,
        'productName': productName,
        'unitName': unitName,
        'sentByName': ?sentByName,
        'stationUid': ?stationUid,
        'stationName': ?stationName,
        'offered': offered,
      };

  factory OfflineOrderLine.fromJson(Map<String, dynamic> j) => OfflineOrderLine(
        uid: asStrOr(j['uid']),
        parentUid: asStr(j['parentUid']),
        productId: asStrOr(j['productId']),
        productUid: asStrOr(j['productUid']),
        productName: asStrOr(j['productName'], 'Item'),
        unitId: asStrOr(j['unitId']),
        unitName: asStrOr(j['unitName']),
        quantity: asNumOr(j['quantity']),
        note: asStr(j['note']),
        course: asIntOr(j['course'], 1),
        held: asBool(j['held']),
        addedAt: (asDate(j['addedAt']) ?? DateTime.now()).toUtc(),
        sentAt: asDate(j['sentAt'])?.toUtc(),
        round: asInt(j['round']),
        sentByUid: asStr(j['sentByUid']),
        sentByName: asStr(j['sentByName']),
        stationUid: asStr(j['stationUid']),
        stationName: asStr(j['stationName']),
        offered: asBool(j['offered']),
      );

  /// What sending changes on the server's own line.
  Map<String, dynamic> toSentView() => {
        'held': held,
        'status': sent ? 'SENT' : 'PENDING',
        'fireRound': round,
        'prepStationUid': stationUid,
        'prepStationName': stationName,
      };

  /// The line as the server's order DTO shows one.
  Map<String, dynamic> toView() => {
        'uid': uid,
        'parentLineUid': parentUid,
        'productId': productId,
        'productUid': productUid,
        'productName': productName,
        'unitId': unitId,
        'unitName': unitName,
        'quantity': quantity,
        'note': note,
        'course': course,
        ...toSentView(),
      };
}

/// An item sent to the server online, kept until the answer comes. Without an
/// answer nobody knows whether the server has it, so it goes again, or comes
/// onto the order without internet, under the same uids (ERP ADR-0085 D).
class UnansweredAdd {
  const UnansweredAdd({
    required this.uid,
    required this.orderUid,
    required this.branchUid,
    required this.asked,
    this.addOnUids = const {},
    this.lines = const [],
    this.settled = false,
    required this.at,
  });

  /// The item's line uid.
  final String uid;
  final String orderUid;
  final String branchUid;

  /// What was tapped: the same tap again is the same add.
  final String asked;

  /// Choice → line uid, for the choices with a price.
  final Map<String, String> addOnUids;

  /// The item and its add-ons as an order without internet shows them; empty
  /// when this till has no saved price for one of them.
  final List<OfflineOrderLine> lines;

  /// The server has since shown the order without it. It is kept only for a
  /// retry, and no longer comes onto the order by itself.
  final bool settled;
  final DateTime at;

  UnansweredAdd get asSettled => UnansweredAdd(
      uid: uid,
      orderUid: orderUid,
      branchUid: branchUid,
      asked: asked,
      addOnUids: addOnUids,
      lines: lines,
      settled: true,
      at: at);

  Map<String, dynamic> toJson() => {
        'uid': uid,
        'orderUid': orderUid,
        'branchUid': branchUid,
        'asked': asked,
        'addOnUids': addOnUids,
        'lines': [for (final l in lines) l.toJson()],
        'settled': settled,
        'at': at.toUtc().toIso8601String(),
      };

  factory UnansweredAdd.fromJson(Map<String, dynamic> j) => UnansweredAdd(
        uid: asStrOr(j['uid']),
        orderUid: asStrOr(j['orderUid']),
        branchUid: asStrOr(j['branchUid']),
        asked: asStrOr(j['asked']),
        addOnUids: {for (final e in asMap(j['addOnUids']).entries) e.key: asStrOr(e.value)},
        lines: asList(j['lines'], OfflineOrderLine.fromJson),
        settled: asBool(j['settled']),
        at: (asDate(j['at']) ?? DateTime.now()).toUtc(),
      );
}

/// An order opened, added to, billed or paid on this till without internet.
class OfflineOrder {
  const OfflineOrder({
    required this.clientKey,
    required this.offlineNumber,
    required this.tillUid,
    required this.branchUid,
    this.orderUid,
    this.base,
    required this.orderType,
    this.tableUid,
    this.tableName,
    this.guestCount,
    this.customerName,
    this.notes,
    required this.openedAt,
    required this.changedAt,
    this.waiterUid,
    this.waiterName = '',
    this.waiterUnconfirmed = false,
    this.billedAt,
    this.billedTotal,
    this.billPrints = 0,
    this.reopened = false,
    this.lines = const [],
    this.saleKey,
    this.paidAt,
    this.refusal,
  });

  /// `{offlineNumber}|{UUID}`, at most 64 characters (D-3).
  final String clientKey;
  final String offlineNumber;
  final String tillUid;
  final String branchUid;

  /// The server's order, when it was opened before the outage.
  final String? orderUid;

  /// That order exactly as the server last sent it; null when opened here.
  final Map<String, dynamic>? base;

  /// DINE_IN or TAKEAWAY.
  final String orderType;
  final String? tableUid;
  final String? tableName;
  final int? guestCount;
  final String? customerName;
  final String? notes;
  final DateTime openedAt;

  /// When this till first worked on it without internet: the 24-hour limit
  /// counts from the oldest one, as it does for a sale.
  final DateTime changedAt;
  final String? waiterUid;
  final String waiterName;

  /// The cashier picked the waiter's name; nobody checked it (D-8).
  final bool waiterUnconfirmed;
  final DateTime? billedAt;
  final double? billedTotal;
  final int billPrints;

  /// Something was added after the server's bill: that bill no longer stands.
  final bool reopened;
  final List<OfflineOrderLine> lines;

  /// Set once it was paid here: the idempotency key of its sale.
  final String? saleKey;
  final DateTime? paidAt;

  /// Why the server refused it; it stays on the till until staff dismiss it.
  final String? refusal;

  bool get paid => saleKey != null;
  bool get refused => refusal != null;

  /// What the screens call it: the server's uid, or this till's key.
  String get viewUid => orderUid ?? clientKey;

  /// What is printed: an order from before keeps its ordinary number.
  String get number {
    final n = asStr(base?['orderNumber']) ?? '';
    return n.isEmpty ? offlineNumber : n;
  }

  List<Map<String, dynamic>> get _baseLines => switch (base?['lines']) {
        final List l => [for (final j in l.whereType<Map>()) asMap(j)],
        _ => const [],
      };

  /// The uids of the items the server already had when this till took it up.
  Set<String> get serverLineUids => {for (final j in _baseLines) asStrOr(j['uid'])};

  /// The server's items nobody had sent, and this till has not sent either.
  List<OfflineOrderLine> get unsentServerLines {
    final here = {for (final l in lines) l.uid};
    return [
      for (final j in _baseLines)
        if (asStr(j['status']) == 'PENDING' && !here.contains(asStr(j['uid'])))
          OfflineOrderLine.ofServer(j, openedAt: openedAt),
    ];
  }

  OfflineOrder copyWith({
    String? orderUid,
    String? customerName,
    List<OfflineOrderLine>? lines,
    DateTime? billedAt,
    double? billedTotal,
    int? billPrints,
    bool? reopened,
    String? saleKey,
    DateTime? paidAt,
    String? refusal,
    bool clearBill = false,
  }) =>
      OfflineOrder(
        clientKey: clientKey,
        offlineNumber: offlineNumber,
        tillUid: tillUid,
        branchUid: branchUid,
        orderUid: orderUid ?? this.orderUid,
        base: base,
        orderType: orderType,
        tableUid: tableUid,
        tableName: tableName,
        guestCount: guestCount,
        customerName: customerName ?? this.customerName,
        notes: notes,
        openedAt: openedAt,
        changedAt: changedAt,
        waiterUid: waiterUid,
        waiterName: waiterName,
        waiterUnconfirmed: waiterUnconfirmed,
        billedAt: clearBill ? null : (billedAt ?? this.billedAt),
        billedTotal: clearBill ? null : (billedTotal ?? this.billedTotal),
        billPrints: billPrints ?? this.billPrints,
        reopened: reopened ?? this.reopened,
        lines: lines ?? this.lines,
        saleKey: saleKey ?? this.saleKey,
        paidAt: paidAt ?? this.paidAt,
        refusal: refusal ?? this.refusal,
      );

  /// This order with [next] as its lines: a printed bill no longer stands.
  OfflineOrder withLines(List<OfflineOrderLine> next) =>
      copyWith(lines: next, clearBill: true, reopened: true);

  Map<String, dynamic> toWire() => {
        'clientKey': clientKey,
        'orderUid': ?orderUid,
        'offlineNumber': offlineNumber,
        'orderType': orderType,
        'tableUid': ?tableUid,
        'guestCount': ?guestCount,
        'customerName': ?customerName,
        'notes': ?notes,
        'openedAt': openedAt.toUtc().toIso8601String(),
        'waiterUid': ?waiterUid,
        if (waiterUnconfirmed) 'waiterUnconfirmed': true,
        'billedAt': ?billedAt?.toUtc().toIso8601String(),
        'billedTotal': ?billedTotal,
        'lines': [for (final l in lines) l.toWire()],
      };

  Map<String, dynamic> toJson() => {
        ...toWire(),
        'tillUid': tillUid,
        'branchUid': branchUid,
        'base': ?base,
        'tableName': ?tableName,
        'changedAt': changedAt.toUtc().toIso8601String(),
        'waiterName': waiterName,
        'waiterUnconfirmed': waiterUnconfirmed,
        'billPrints': billPrints,
        'reopened': reopened,
        'lines': [for (final l in lines) l.toJson()],
        'saleKey': ?saleKey,
        'paidAt': ?paidAt?.toUtc().toIso8601String(),
        'refusal': ?refusal,
      };

  factory OfflineOrder.fromJson(Map<String, dynamic> j) => OfflineOrder(
        clientKey: asStrOr(j['clientKey']),
        offlineNumber: asStrOr(j['offlineNumber']),
        tillUid: asStrOr(j['tillUid']),
        branchUid: asStrOr(j['branchUid']),
        orderUid: asStr(j['orderUid']),
        base: j['base'] is Map ? asMap(j['base']) : null,
        orderType: asStrOr(j['orderType'], 'DINE_IN'),
        tableUid: asStr(j['tableUid']),
        tableName: asStr(j['tableName']),
        guestCount: asInt(j['guestCount']),
        customerName: asStr(j['customerName']),
        notes: asStr(j['notes']),
        openedAt: (asDate(j['openedAt']) ?? DateTime.now()).toUtc(),
        changedAt: (asDate(j['changedAt']) ?? DateTime.now()).toUtc(),
        waiterUid: asStr(j['waiterUid']),
        waiterName: asStrOr(j['waiterName']),
        waiterUnconfirmed: asBool(j['waiterUnconfirmed']),
        billedAt: asDate(j['billedAt'])?.toUtc(),
        billedTotal: asNum(j['billedTotal']),
        billPrints: asIntOr(j['billPrints']),
        reopened: asBool(j['reopened']),
        lines: asList(j['lines'], OfflineOrderLine.fromJson),
        saleKey: asStr(j['saleKey']),
        paidAt: asDate(j['paidAt'])?.toUtc(),
        refusal: asStr(j['refusal']),
      );

  /// The order as the server's DTO would show it now, for the screens: what the
  /// server had, then what this till added. [servicePercent] is used only for
  /// an order the server has never priced.
  Map<String, dynamic> toView({double servicePercent = 0}) {
    final b = base ?? const <String, dynamic>{};
    // A server item sent from here is one item: the server's, now sent.
    final here = {for (final l in lines) l.uid: l};
    final all = <Map<String, dynamic>>[
      for (final j in _baseLines) {...j, ...?here.remove(asStr(j['uid']))?.toSentView()},
      for (final l in here.values) l.toView(),
    ];
    final baseBilled = !reopened && asStr(b['status']) == 'BILLED';
    return {
      'orderType': orderType,
      'tableUid': tableUid,
      'tableName': tableName,
      'guestCount': guestCount,
      'openedByName': waiterName,
      'waiterUid': waiterUid,
      'waiterName': waiterName,
      'openedAt': openedAt.toUtc().toIso8601String(),
      'serviceChargePercent': servicePercent,
      ...b,
      'customerName': customerName,
      'uid': viewUid,
      'orderNumber': number,
      'status': paid
          ? 'PAID'
          : billedAt != null || baseBilled
              ? 'BILLED'
              : 'OPEN',
      'billedTotalAmount': billedTotal ?? (baseBilled ? b['billedTotalAmount'] : null),
      'billPrintCount': asIntOr(b['billPrintCount']) + billPrints,
      'pendingLineCount': all
          .where((l) =>
              asStr(l['status']) == 'PENDING' &&
              !asBool(l['held']) &&
              l['parentLineUid'] == null)
          .length,
      'lines': all,
      'openedOffline': base == null,
      'offlineNumber': offlineNumber,
    };
  }

  RestaurantOrder view({double servicePercent = 0}) =>
      RestaurantOrder.fromJson(toView(servicePercent: servicePercent));
}

/// What `sales[].restaurant` carries: which order the sale pays, exactly what
/// the guest was billed for, the service charge and the tips (D-6).
class OfflineRestaurantBill {
  const OfflineRestaurantBill({
    required this.clientKey,
    this.orderUid,
    required this.lines,
    this.serviceChargePercent = 0,
    this.serviceChargeAmount = 0,
    this.tips = const [],
    this.chargeName = '',
    this.chargeVatFraction = 0,
    this.chargeVatStatus = 'STANDARD',
  });

  final String clientKey;
  final String? orderUid;

  /// Every line the guest was billed for: its uid and quantity.
  final List<({String uid, double quantity})> lines;
  final double serviceChargePercent;
  final double serviceChargeAmount;
  final List<TipEntry> tips;

  /// How the charge prints on the receipt; never sent.
  final String chargeName;
  final double chargeVatFraction;
  final String chargeVatStatus;

  OfflineRestaurantBill withOrderUid(String uid) => OfflineRestaurantBill(
        clientKey: clientKey,
        orderUid: uid,
        lines: lines,
        serviceChargePercent: serviceChargePercent,
        serviceChargeAmount: serviceChargeAmount,
        tips: tips,
        chargeName: chargeName,
        chargeVatFraction: chargeVatFraction,
        chargeVatStatus: chargeVatStatus,
      );

  Map<String, dynamic> toWire() => {
        'clientKey': clientKey,
        'orderUid': ?orderUid,
        'lines': [
          for (final l in lines) {'uid': l.uid, 'quantity': l.quantity}
        ],
        'serviceChargePercent': serviceChargePercent,
        'serviceChargeAmount': serviceChargeAmount,
        'tips': [for (final t in tips) t.toJson()],
      };

  Map<String, dynamic> toJson() => {
        ...toWire(),
        'chargeName': chargeName,
        'chargeVatFraction': chargeVatFraction,
        'chargeVatStatus': chargeVatStatus,
      };

  factory OfflineRestaurantBill.fromJson(Map<String, dynamic> j) => OfflineRestaurantBill(
        clientKey: asStrOr(j['clientKey']),
        orderUid: asStr(j['orderUid']),
        lines: asList(
            j['lines'], (l) => (uid: asStrOr(l['uid']), quantity: asNumOr(l['quantity']))),
        serviceChargePercent: asNumOr(j['serviceChargePercent']),
        serviceChargeAmount: asNumOr(j['serviceChargeAmount']),
        tips: asList(j['tips'], TipEntry.fromJson),
        chargeName: asStrOr(j['chargeName']),
        chargeVatFraction: asNumOr(j['chargeVatFraction']),
        chargeVatStatus: asStrOr(j['chargeVatStatus'], 'STANDARD'),
      );
}

/// What the server remarked on an order it saved, for example that it kept
/// another quantity. It says so once, so the till keeps it until staff read it.
class OrderNote {
  const OrderNote({
    required this.clientKey,
    required this.number,
    this.tableName,
    this.waiterName = '',
    required this.message,
    required this.at,
  });

  final String clientKey;
  final String number;
  final String? tableName;
  final String waiterName;
  final String message;
  final DateTime at;

  Map<String, dynamic> toJson() => {
        'clientKey': clientKey,
        'number': number,
        'tableName': ?tableName,
        'waiterName': waiterName,
        'message': message,
        'at': at.toUtc().toIso8601String(),
      };

  factory OrderNote.fromJson(Map<String, dynamic> j) => OrderNote(
        clientKey: asStrOr(j['clientKey']),
        number: asStrOr(j['number']),
        tableName: asStr(j['tableName']),
        waiterName: asStrOr(j['waiterName']),
        message: asStrOr(j['message']),
        at: (asDate(j['at']) ?? DateTime.now()).toUtc(),
      );
}

/// One order's outcome in the sync answer.
class SyncOrderResult {
  const SyncOrderResult({
    required this.clientKey,
    this.orderUid,
    this.orderNumber,
    required this.status,
    this.followOnOrderUid,
    this.message,
  });

  final String clientKey;
  final String? orderUid;
  final String? orderNumber;

  /// SAVED, REFUSED or DEFERRED. Any other word keeps the order: it is sent
  /// again, which is safe on the same key.
  final String status;

  /// Items the guest was not billed for went to this new open order (D-4).
  final String? followOnOrderUid;
  final String? message;

  bool get saved => status == 'SAVED';
  bool get refused => status == 'REFUSED';
  bool get deferred => status == 'DEFERRED';

  factory SyncOrderResult.fromJson(Map<String, dynamic> j) => SyncOrderResult(
        clientKey: asStrOr(j['clientKey']),
        orderUid: asStr(j['orderUid']),
        orderNumber: asStr(j['orderNumber']),
        status: asStrOr(j['status']),
        followOnOrderUid: asStr(j['followOnOrderUid']),
        message: asStr(j['message']),
      );
}
