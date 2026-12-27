import '../core/json.dart';
import '../l10n/l10n.dart';

/// Offers, quantity prices and the bill discount (ERP ADR-0086).

/// The version of the offers contract this till understands.
const int kOffersVersion = 1;

/// The server priced the basket differently from what the customer was shown.
const String kPriceChanged = 'PRICE_CHANGED';

/// The company switched offers off while a bill discount was on the basket.
const String kOffersOff = 'OFFERS_OFF';

/// One basket line as the server prices it.
class QuotedLine {
  const QuotedLine({
    required this.unitPrice,
    required this.priceInclusive,
    required this.quantity,
    required this.gross,
    this.priceSource,
    this.offerId,
    this.offerUid,
    this.offerName,
    this.offerDiscount = 0,
    this.offerSaving = 0,
  });

  /// Per unit, in the price list's own VAT basis ([priceInclusive]).
  final double unitPrice;
  final bool priceInclusive;

  /// More than was asked for when an offer runs on goods sold for an amount.
  final double quantity;
  final double gross;
  final String? priceSource;
  final String? offerId;

  /// Known offline only, where the sync names the offer by it.
  final String? offerUid;
  final String? offerName;

  /// What the offer took off, in the price's VAT basis.
  final double offerDiscount;

  /// The same, VAT included: what the customer reads.
  final double offerSaving;

  bool get hasOffer => (offerName?.isNotEmpty ?? false) && offerDiscount > 0;

  /// A lower price for buying many.
  bool get isQuantityPrice => priceSource == 'TIER';

  factory QuotedLine.fromJson(Map<String, dynamic> j) {
    final inclusive = asBool(j['priceInclusive']);
    final off = asNumOr(j['offerDiscount']);
    final net = asNumOr(j['net']);
    final vat = asNumOr(j['vat']);
    return QuotedLine(
      unitPrice: asNumOr(j['unitPrice']),
      priceInclusive: inclusive,
      quantity: asNumOr(j['quantity']),
      gross: asNumOr(j['gross']),
      priceSource: asStr(j['priceSource']),
      offerId: asStr(j['offerId']),
      offerName: asStr(j['offerName']),
      offerDiscount: off,
      offerSaving: inclusive || net <= 0 ? off : off * (1 + vat / net),
    );
  }
}

/// What a basket costs (`POST /pos/sales/quote`), or the till's own answer while
/// it is offline ([local]).
class BasketQuote {
  const BasketQuote({
    required this.lines,
    required this.gross,
    required this.receivedAt,
    this.offersEnabled = true,
    this.pricedAt,
    this.offerSaving = 0,
    this.billDiscountAmount = 0,
    this.local = false,
  });

  final bool offersEnabled;

  /// The server's own stamp, sent back untouched with the sale.
  final String? pricedAt;
  final List<QuotedLine> lines;

  /// VAT included.
  final double offerSaving;
  final double billDiscountAmount;
  final double gross;

  /// By this device's clock: only ever compared with the same clock.
  final DateTime receivedAt;
  final bool local;

  factory BasketQuote.fromJson(Map<String, dynamic> j, {required DateTime receivedAt}) =>
      BasketQuote(
        offersEnabled: asBool(j['offersEnabled']),
        pricedAt: asStr(j['pricedAt']),
        lines: asList(j['lines'], QuotedLine.fromJson),
        offerSaving: asNumOr(j['offerSaving']),
        billDiscountAmount: asNumOr(j['billDiscountAmount']),
        gross: asNumOr(j['gross']),
        receivedAt: receivedAt,
      );
}

/// Why a bill is discounted (`BillDiscountReason`).
enum BillDiscountReason {
  damaged('DAMAGED'),
  loyalCustomer('LOYAL_CUSTOMER'),
  bulkBuy('BULK_BUY'),
  priceMatch('PRICE_MATCH'),
  rounding('ROUNDING'),
  other('OTHER');

  const BillDiscountReason(this.wire);
  final String wire;

  static BillDiscountReason fromWire(String? w) =>
      values.firstWhere((r) => r.wire == w, orElse: () => other);

  String labelIn(AppLocalizations t) => switch (this) {
        damaged => t.billDiscDamaged,
        loyalCustomer => t.billDiscLoyal,
        bulkBuy => t.billDiscBulk,
        priceMatch => t.billDiscMatch,
        rounding => t.billDiscRounding,
        other => t.billDiscOther,
      };
}

/// A discount on the whole bill: a percent or an amount (VAT included).
class BillDiscount {
  const BillDiscount({
    this.percent,
    this.amount,
    required this.reason,
    this.authorisedByUid,
    this.authorisedFor,
  });

  final double? percent;
  final double? amount;
  final BillDiscountReason reason;

  /// The manager who approved it, and the basket they approved it for: another
  /// basket needs another approval.
  final String? authorisedByUid;
  final String? authorisedFor;

  BillDiscount approvedBy(String uid, String basket) => BillDiscount(
      percent: percent,
      amount: amount,
      reason: reason,
      authorisedByUid: uid,
      authorisedFor: basket);

  /// Without the approval: also how a parked sale keeps it.
  Map<String, dynamic> toJson() =>
      {'percent': ?percent, 'amount': ?amount, 'reason': reason.wire};

  static BillDiscount? fromJson(Object? v) {
    if (v is! Map) return null;
    final j = asMap(v);
    final percent = asNum(j['percent']);
    final amount = asNum(j['amount']);
    if (percent == null && amount == null) return null;
    return BillDiscount(
        percent: percent,
        amount: amount,
        reason: BillDiscountReason.fromWire(asStr(j['reason'])));
  }
}

/// A price-off on one item that the till may apply without internet.
class TillOffer {
  const TillOffer({
    required this.uid,
    required this.name,
    required this.effect,
    required this.effectValue,
    this.id = '',
    this.priority = 0,
    this.allProducts = false,
    this.productIds = const {},
    this.unitId,
    this.anyUnit = false,
    required this.effectiveFrom,
    required this.effectiveTo,
    this.runDays = 127,
    this.startTime,
    this.endTime,
  });

  final String id;
  final String uid;
  final String name;
  final String effect;
  final double effectValue;
  final int priority;
  final bool allProducts;
  final Set<String> productIds;
  final String? unitId;
  final bool anyUnit;

  /// `yyyy-MM-dd`, both included.
  final String effectiveFrom;
  final String effectiveTo;

  /// Bits: 1 Monday … 64 Sunday.
  final int runDays;

  /// `HH:mm:ss`; the start is included, the end is not.
  final String? startTime;
  final String? endTime;

  bool covers({required String productId, required String unitId, required bool baseUnit}) =>
      (allProducts || productIds.contains(productId)) &&
      (anyUnit || (this.unitId == null ? baseUnit : this.unitId == unitId));

  /// Whether it runs at this local time. Hours past midnight belong to the day
  /// they started. Mirrors the server's `OfferRuleDto.openAt`.
  bool openAt(DateTime at) {
    var day = DateTime.utc(at.year, at.month, at.day);
    final from = _minutes(startTime);
    final to = _minutes(endTime);
    if (from != null && to != null) {
      final now = at.hour * 60 + at.minute + at.second / 60;
      if (from < to) {
        if (now < from || now >= to) return false;
      } else if (now < to) {
        day = day.subtract(const Duration(days: 1));
      } else if (now < from) {
        return false;
      }
    }
    final date = day.toIso8601String().substring(0, 10);
    return date.compareTo(effectiveFrom) >= 0 &&
        date.compareTo(effectiveTo) <= 0 &&
        runDays & (1 << (day.weekday - 1)) != 0;
  }

  static double? _minutes(String? t) {
    final p = t?.split(':');
    if (p == null || p.length < 2) return null;
    final h = int.tryParse(p[0]), m = int.tryParse(p[1]);
    if (h == null || m == null) return null;
    final s = p.length > 2 ? double.tryParse(p[2]) ?? 0 : 0;
    return h * 60 + m + s / 60;
  }

  factory TillOffer.fromJson(Map<String, dynamic> j) => TillOffer(
        id: asStrOr(j['id']),
        uid: asStrOr(j['uid']),
        name: asStrOr(j['name']),
        effect: asStrOr(j['effect']),
        effectValue: asNumOr(j['effectValue']),
        priority: asIntOr(j['priority']),
        allProducts: asBool(j['allProducts']),
        productIds: {
          if (j['productIds'] is List)
            for (final id in j['productIds'] as List) id.toString(),
        },
        unitId: asStr(j['unitId']),
        anyUnit: asBool(j['anyUnit']),
        effectiveFrom: asStrOr(j['effectiveFrom'], '0000-01-01'),
        effectiveTo: asStrOr(j['effectiveTo'], '9999-12-31'),
        runDays: asIntOr(j['runDays'], 127),
        startTime: asStr(j['startTime']),
        endTime: asStr(j['endTime']),
      );

  Map<String, dynamic> toJson() => {
        'id': id,
        'uid': uid,
        'name': name,
        'effect': effect,
        'effectValue': effectValue,
        'priority': priority,
        'allProducts': allProducts,
        'productIds': productIds.toList(),
        'unitId': ?unitId,
        'anyUnit': anyUnit,
        'effectiveFrom': effectiveFrom,
        'effectiveTo': effectiveTo,
        'runDays': runDays,
        'startTime': ?startTime,
        'endTime': ?endTime,
      };
}

/// `GET /pos/offers`: whether the company uses offers, and the ones the till may
/// apply without internet.
class TillOffers {
  const TillOffers({this.enabled = false, this.currency = '', this.offers = const []});

  final bool enabled;
  final String currency;
  final List<TillOffer> offers;

  factory TillOffers.fromJson(Map<String, dynamic> j) => TillOffers(
        enabled: asBool(j['offersEnabled']),
        currency: asStrOr(j['currency']),
        offers: asList(j['offers'], TillOffer.fromJson),
      );

  Map<String, dynamic> toJson() => {
        'offersEnabled': enabled,
        'currency': currency,
        'offers': [for (final o in offers) o.toJson()],
      };
}
