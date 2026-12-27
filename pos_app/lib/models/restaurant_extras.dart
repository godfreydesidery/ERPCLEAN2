import '../core/json.dart';
import 'enums.dart';

/// Restaurant round 6 (ERP ADR-0085): the sold-out list, the charges on a bill,
/// tips, bookings with deposits, riders and deliveries. Every reader is
/// tolerant: an older server sends none of it, and then the feature is hidden.

// ---------------------------------------------------------------- sold out (A-1)

/// One row of today's sold-out list.
class SoldOutMark {
  const SoldOutMark({
    required this.productUid,
    required this.productId,
    required this.productName,
    required this.limitQty,
    required this.remaining,
    this.markedByName,
    this.markedAt,
  });

  final String productUid;
  final String productId;
  final String productName;

  /// 0 = sold out, N = only N left when it was marked.
  final double limitQty;

  /// How many are left now.
  final double remaining;
  final String? markedByName;
  final DateTime? markedAt;

  bool get soldOut => remaining <= 0;

  factory SoldOutMark.fromJson(Map<String, dynamic> j) {
    final limit = asNumOr(j['limitQty']);
    return SoldOutMark(
      productUid: asStrOr(j['productUid']),
      productId: asStrOr(j['productId']),
      productName: asStrOr(j['productName']),
      limitQty: limit,
      remaining: asNumOr(j['remaining'], limit),
      markedByName: asStr(j['markedByName']),
      markedAt: asDate(j['markedAt']),
    );
  }
}

// ---------------------------------------------------------------- charges (A-2, A-3)

/// The branch's charge and fee settings.
class RestaurantSettings {
  const RestaurantSettings({
    this.serviceChargePercent = 0,
    this.deliveryFeeAmount = 0,
    this.deliveryFeeProductUid,
    this.serviceChargeDineIn = false,
    this.serviceChargeTakeaway = false,
    this.serviceChargeProductUid,
    this.serviceChargeProductName,
  });

  final double serviceChargePercent;

  /// Which orders carry the charge, and the item it is sold as.
  final bool serviceChargeDineIn;
  final bool serviceChargeTakeaway;
  final String? serviceChargeProductUid;
  final String? serviceChargeProductName;

  /// The percentage of an order of this kind; 0 when it carries none.
  double percentFor({required bool takeaway}) =>
      (serviceChargeProductUid ?? '').isNotEmpty &&
              (takeaway ? serviceChargeTakeaway : serviceChargeDineIn)
          ? serviceChargePercent
          : 0;

  /// The usual delivery fee; it can be changed on each order.
  final double deliveryFeeAmount;
  final String? deliveryFeeProductUid;

  /// Null when [data] is not a settings object (an older server).
  static RestaurantSettings? parse(dynamic data) {
    if (data is! Map || !data.containsKey('serviceChargePercent')) return null;
    final j = asMap(data);
    return RestaurantSettings(
      serviceChargePercent: asNumOr(j['serviceChargePercent']),
      deliveryFeeAmount: asNumOr(j['deliveryFeeAmount']),
      deliveryFeeProductUid: asStr(j['deliveryFeeProductUid']),
      serviceChargeDineIn: asBool(j['serviceChargeDineIn']),
      serviceChargeTakeaway: asBool(j['serviceChargeTakeaway']),
      serviceChargeProductUid: asStr(j['serviceChargeProductUid']),
      serviceChargeProductName: asStr(j['serviceChargeProductName']),
    );
  }
}

/// What a bill, quote or order carries on top of the food.
class BillCharges {
  const BillCharges({
    this.servicePercent = 0,
    this.serviceAmount = 0,
    this.serviceRemoved = false,
    this.deliveryFee = 0,
    this.depositAvailable = 0,
    this.amountDue,
  });

  final double servicePercent;
  final double serviceAmount;
  final bool serviceRemoved;
  final double deliveryFee;

  /// A booking deposit that can be used on this bill.
  final double depositAvailable;
  final double? amountDue;

  static const _keys = [
    'serviceChargePercent',
    'serviceChargeAmount',
    'serviceChargeRemoved',
    'deliveryFeeAmount',
    'depositAvailable',
    'amountDue',
  ];

  /// Null when the server sends none of the keys (an older one).
  static BillCharges? parse(Map<String, dynamic> j) {
    if (!_keys.any(j.containsKey)) return null;
    return BillCharges(
      servicePercent: asNumOr(j['serviceChargePercent']),
      serviceAmount: asNumOr(j['serviceChargeAmount']),
      serviceRemoved: asBool(j['serviceChargeRemoved']),
      deliveryFee: asNumOr(j['deliveryFeeAmount']),
      depositAvailable: asNumOr(j['depositAvailable']),
      amountDue: asNum(j['amountDue']),
    );
  }
}

// ---------------------------------------------------------------- tips (A-5)

/// The payment types a tip or a booking deposit can be given in.
const List<TenderType> kTipTenders = [
  TenderType.cash,
  TenderType.mobileMoney,
  TenderType.card,
];

/// A tip as the cashier keyed it.
class TipEntry {
  const TipEntry({required this.tenderType, required this.amount, this.reference});
  final TenderType tenderType;
  final double amount;
  final String? reference;

  Map<String, dynamic> toJson() => {
        'tenderType': tenderType.wire,
        'amount': amount,
        if ((reference ?? '').isNotEmpty) 'reference': reference,
      };

  factory TipEntry.fromJson(Map<String, dynamic> j) => TipEntry(
        tenderType: TenderType.fromWire(asStr(j['tenderType'])),
        amount: asNumOr(j['amount']),
        reference: asStr(j['reference']),
      );
}

/// A tip the server holds for an order.
class RestaurantTip {
  const RestaurantTip({
    required this.uid,
    required this.tenderType,
    required this.amount,
    this.reference,
    this.waiterName,
    this.voided = false,
  });
  final String uid;
  final TenderType tenderType;
  final double amount;
  final String? reference;
  final String? waiterName;
  final bool voided;

  factory RestaurantTip.fromJson(Map<String, dynamic> j) => RestaurantTip(
        uid: asStrOr(j['uid']),
        tenderType: TenderType.fromWire(asStr(j['tenderType'])),
        amount: asNumOr(j['amount']),
        reference: asStr(j['reference']),
        waiterName: asStr(j['waiterName']),
        voided: j['voidedAt'] != null || asBool(j['voided']),
      );
}

/// What a waiter is still owed from tips.
class TipBalance {
  const TipBalance({required this.waiterUid, required this.waiterName, required this.unpaid});
  final String waiterUid;
  final String waiterName;
  final double unpaid;

  factory TipBalance.fromJson(Map<String, dynamic> j) => TipBalance(
        waiterUid: asStrOr(j['waiterUid']),
        waiterName: asStrOr(j['waiterName']),
        unpaid: asNumOr(j['unpaid']),
      );
}

// ---------------------------------------------------------------- bookings (C-1, C-2)

enum ReservationStatus {
  booked('BOOKED'),
  seated('SEATED'),
  noShow('NO_SHOW'),
  cancelled('CANCELLED');

  const ReservationStatus(this.wire);
  final String wire;

  static ReservationStatus parse(String? s) => ReservationStatus.values
      .firstWhere((v) => v.wire == s, orElse: () => booked);
}

typedef ReservedTable = ({String uid, String name});

class Reservation {
  const Reservation({
    required this.uid,
    required this.number,
    required this.guestName,
    this.guestPhone,
    required this.partySize,
    this.from,
    this.until,
    this.tables = const [],
    this.note,
    required this.status,
    this.orderUid,
    this.depositHeld = 0,
    this.currency,
  });

  final String uid;
  final String number;
  final String guestName;
  final String? guestPhone;
  final int partySize;
  final DateTime? from;
  final DateTime? until;
  final List<ReservedTable> tables;
  final String? note;
  final ReservationStatus status;
  final String? orderUid;
  final double depositHeld;
  final String? currency;

  bool get isBooked => status == ReservationStatus.booked;
  String get tableNames => tables.map((t) => t.name).join(', ');

  factory Reservation.fromJson(Map<String, dynamic> j) => Reservation(
        uid: asStrOr(j['uid']),
        number: asStrOr(j['number']),
        guestName: asStrOr(j['guestName']),
        guestPhone: asStr(j['guestPhone']),
        partySize: asIntOr(j['partySize'], 1),
        from: asDate(j['reservedFrom'])?.toLocal(),
        until: asDate(j['reservedUntil'])?.toLocal(),
        tables: asList(
            j['tables'], (t) => (uid: asStrOr(t['uid']), name: asStrOr(t['name']))),
        note: asStr(j['note']),
        status: ReservationStatus.parse(asStr(j['status'])),
        orderUid: asStr(j['orderUid']),
        depositHeld: asNumOr(j['depositHeld']),
        currency: asStr(j['currency']),
      );
}

/// The booking about to use a table, on the table list.
class NextReservation {
  const NextReservation(
      {required this.uid, required this.guestName, required this.partySize, this.from});
  final String uid;
  final String guestName;
  final int partySize;
  final DateTime? from;

  static NextReservation? parse(dynamic data) {
    if (data is! Map) return null;
    final j = asMap(data);
    return NextReservation(
      uid: asStrOr(j['uid']),
      guestName: asStrOr(j['guestName']),
      partySize: asIntOr(j['partySize'], 1),
      from: asDate(j['reservedFrom'])?.toLocal(),
    );
  }
}

// ---------------------------------------------------------------- riders and deliveries (C-3, C-4)

class Rider {
  const Rider({required this.uid, required this.name, this.phone, this.active = true});
  final String uid;
  final String name;
  final String? phone;
  final bool active;

  factory Rider.fromJson(Map<String, dynamic> j) => Rider(
        uid: asStrOr(j['uid']),
        name: asStrOr(j['name']),
        phone: asStr(j['phone']),
        active: (asStr(j['status']) ?? 'ACTIVE') == 'ACTIVE',
      );
}

/// Orders a rider took out and has not brought the money for.
class RiderOwing {
  const RiderOwing(
      {required this.riderUid,
      required this.riderName,
      required this.orders,
      required this.amount});
  final String riderUid;
  final String riderName;
  final int orders;
  final double amount;

  factory RiderOwing.fromJson(Map<String, dynamic> j) => RiderOwing(
        riderUid: asStrOr(j['riderUid']),
        riderName: asStrOr(j['riderName']),
        // A count in the contract; tolerate the orders themselves.
        orders: j['orders'] is List ? (j['orders'] as List).length : asIntOr(j['orders']),
        amount: asNumOr(j['amount']),
      );
}

enum DeliveryStatus {
  preparing('PREPARING'),
  out('OUT'),
  delivered('DELIVERED'),
  returned('RETURNED');

  const DeliveryStatus(this.wire);
  final String wire;

  static DeliveryStatus parse(String? s) =>
      DeliveryStatus.values.firstWhere((v) => v.wire == s, orElse: () => preparing);
}

/// Where a delivery order goes, who carries it and how far it is.
class DeliveryInfo {
  const DeliveryInfo({
    this.phone = '',
    this.address = '',
    this.feeAmount,
    this.riderUid,
    this.riderName,
    this.status = DeliveryStatus.preparing,
    this.sentOutAt,
    this.deliveredAt,
    this.returnedAt,
    this.returnReason,
  });

  final String phone;
  final String address;
  final double? feeAmount;
  final String? riderUid;
  final String? riderName;
  final DeliveryStatus status;
  final DateTime? sentOutAt;
  final DateTime? deliveredAt;
  final DateTime? returnedAt;
  final String? returnReason;

  static DeliveryInfo? parse(dynamic data) {
    if (data is! Map) return null;
    final j = asMap(data);
    return DeliveryInfo(
      phone: asStrOr(j['phone']),
      address: asStrOr(j['address']),
      feeAmount: asNum(j['feeAmount']),
      riderUid: asStr(j['riderUid']),
      riderName: asStr(j['riderName']),
      status: DeliveryStatus.parse(asStr(j['status'])),
      sentOutAt: asDate(j['sentOutAt'])?.toLocal(),
      deliveredAt: asDate(j['deliveredAt'])?.toLocal(),
      returnedAt: asDate(j['returnedAt'])?.toLocal(),
      returnReason: asStr(j['returnReason']),
    );
  }

  /// The body of an open or a change.
  Map<String, dynamic> toJson() => {
        'phone': phone.trim(),
        'address': address.trim(),
        'feeAmount': ?feeAmount,
        'riderUid': ?riderUid,
      };
}

// ---------------------------------------------------------------- voided food (B-2)

/// Whether voided food was already cooked. Left out of the request = not asked.
enum VoidOutcome {
  made('MADE'),
  notMade('NOT_MADE');

  const VoidOutcome(this.wire);
  final String wire;
}
