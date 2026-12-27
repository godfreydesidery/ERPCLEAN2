import 'dart:convert';
import 'dart:math' as math;

import '../core/api/api_client.dart';
import '../core/api/api_exception.dart';
import '../core/json.dart';
import '../core/session.dart';
import 'operations_service.dart';

/// Quick sale — selling from the phone on the user's own mobile till
/// (ERP ADR-0074).
///
/// The server owns every rule: it creates the phone till on the first sale,
/// refuses a sale when the Mobile POS add-on is off, prices each line at this
/// branch and posts the sale exactly like a counter-till sale. What lives here
/// is the phone's side: reading the till's state, building the basket, a
/// preview of the total that matches what the server will charge, and the
/// receipt.

/// What `GET /pos/mobile-till` says about selling from this phone right now.
class MobileTillStatus {
  const MobileTillStatus({
    required this.canSell,
    this.reason,
    this.message,
    this.companyId,
    this.branchId,
    this.currency,
    this.walkInCustomerId,
    this.walkInCustomerUid,
    this.walkInCustomerName,
    this.tillUid,
    this.tillName,
    this.sessionUid,
    this.sessionNumber,
    this.sessionOpenedAt,
    this.salesCount = 0,
    this.salesTotal,
  });

  factory MobileTillStatus.fromJson(Map<String, dynamic> j) => MobileTillStatus(
        canSell: asBool(j['canSell']),
        reason: asStr(j['reason']),
        message: asStr(j['message']),
        companyId: asStr(j['companyId']),
        branchId: asStr(j['branchId']),
        currency: asStr(j['currency']),
        walkInCustomerId: asStr(j['walkInCustomerId']),
        walkInCustomerUid: asStr(j['walkInCustomerUid']),
        walkInCustomerName: asStr(j['walkInCustomerName']),
        tillUid: asStr(j['tillUid']),
        tillName: asStr(j['tillName']),
        sessionUid: asStr(j['sessionUid']),
        sessionNumber: asStr(j['sessionNumber']),
        sessionOpenedAt: asDate(j['sessionOpenedAt']),
        salesCount: asIntOr(j['salesCount']),
        salesTotal: asNum(j['salesTotal']),
      );

  final bool canSell;

  /// NOT_IN_PLAN, NO_PERMISSION, NO_AGENT, TILL_INACTIVE, TILL_LIMIT,
  /// NO_CASH_ACCOUNT, SHIFT_TOO_OLD or READ_ONLY (ADR-0074 D-5); null when
  /// the user can sell.
  final String? reason;

  /// The server's own sentence for [reason], written for the attendant.
  final String? message;
  final String? companyId;
  final String? branchId;
  final String? currency;
  final String? walkInCustomerId;
  final String? walkInCustomerUid;
  final String? walkInCustomerName;
  final String? tillUid;
  final String? tillName;
  final String? sessionUid;
  final String? sessionNumber;
  final DateTime? sessionOpenedAt;
  final int salesCount;

  /// Null when there is no figure to show: the server withholds it from a
  /// seller who counts the till blind.
  final double? salesTotal;

  /// The till is open and the user may ring sales on it.
  bool get ready => canSell && sessionUid != null;

  /// The shift must be closed before selling again, and there is one to close.
  bool get mustCloseShift => reason == 'SHIFT_TOO_OLD' && sessionUid != null;
}

/// A product as Quick sale needs it.
class QsProduct {
  const QsProduct({
    required this.id,
    required this.uid,
    required this.code,
    required this.name,
    required this.baseUnitUid,
    required this.baseUnitCode,
    this.vatStatus = 'STANDARD',
    this.restricted = false,
    this.serialTracked = false,
    this.warrantyMonths,
    this.variantGroupUid,
    this.variantGroupName,
    this.attributes = const [],
    this.medicineClass,
  });

  factory QsProduct.fromJson(Map<String, dynamic> j) {
    final kind = asStr(j['restrictedKind'])?.toUpperCase();
    return QsProduct(
      id: asStrOr(j['id']),
      uid: asStrOr(j['uid']),
      code: asStrOr(j['code']),
      name: asStrOr(j['name']),
      baseUnitUid: asStrOr(j['baseUnitUid']),
      baseUnitCode: asStrOr(j['baseUnitCode'], 'unit'),
      vatStatus: asStrOr(j['vatStatus'], 'STANDARD'),
      restricted: kind != null && kind.isNotEmpty && kind != 'NONE',
      serialTracked:
          asBool(j['serialTracked']) && asBool(j['stockable'], true),
      warrantyMonths: asNum(j['warrantyMonths'])?.toInt(),
      variantGroupUid: asStr(j['variantGroupUid']),
      variantGroupName: asStr(j['variantGroupName']),
      attributes: asList(j['attributes'],
          (a) => (
                name: asStrOr(a['name']),
                value: asStrOr(a['value']),
                order: asNumOr(a['sortOrder']).toInt(),
              )),
      medicineClass: asStr(asMap(j['medicine'])['medicineClass']),
    );
  }

  final String id;
  final String uid;
  final String code;
  final String name;
  final String baseUnitUid;
  final String baseUnitCode;
  final String vatStatus;

  /// Age-restricted (alcohol, tobacco …): the attendant confirms the customer's
  /// age before the sale, and the sale says so (`ageVerified`).
  final bool restricted;

  /// Sold by IMEI / serial number, one per base unit (ERP ADR-0078).
  final bool serialTracked;
  final int? warrantyMonths;

  /// The item this is a colour or size of (ERP #489); null for most products.
  final String? variantGroupUid;
  final String? variantGroupName;

  /// Colour = Black, Size = M …
  final List<({String name, String value, int order})> attributes;

  /// `PRESCRIPTION` or `CONTROLLED` for such a medicine (ERP ADR-0087).
  final String? medicineClass;

  /// "Black, M"; the product's own name when it has no attributes.
  String get variantLabel => attributes.isEmpty
      ? name
      : [for (final a in attributes) a.value].join(', ');
}

/// The search results with the colours and sizes of one item folded into a
/// single row, as the till lists them: the rows, and the uids of those that
/// stand for a group. A lone hit stays itself, and so does the product whose
/// code was typed in full.
({List<QsProduct> rows, Set<String> groups}) collapseVariants(
    List<QsProduct> hits, String query) {
  final code = query.trim().toLowerCase();
  bool grouped(QsProduct p) =>
      p.variantGroupUid != null &&
      (code.isEmpty || p.code.toLowerCase() != code);
  final count = <String, int>{};
  for (final p in hits) {
    if (grouped(p)) {
      count.update(p.variantGroupUid!, (n) => n + 1, ifAbsent: () => 1);
    }
  }
  final seen = <String>{};
  final rows = <QsProduct>[];
  final groups = <String>{};
  for (final p in hits) {
    if (!grouped(p) || count[p.variantGroupUid]! < 2) {
      rows.add(p);
    } else if (seen.add(p.variantGroupUid!)) {
      rows.add(p);
      groups.add(p.uid);
    }
  }
  return (rows: rows, groups: groups);
}

/// A unit of measure, with the numeric id a sale line needs.
class QsUnit {
  const QsUnit({
    required this.id,
    required this.uid,
    required this.code,
    this.sellsByAmount = false,
  });

  factory QsUnit.fromJson(Map<String, dynamic> j) => QsUnit(
        id: asStrOr(j['id']),
        uid: asStrOr(j['uid']),
        code: asStrOr(j['code']),
        sellsByAmount: asBool(j['fractional']) &&
            asStr(j['dimensionType']) != null &&
            asStr(j['dimensionType']) != 'COUNT',
      );

  final String id;
  final String uid;
  final String code;

  /// Can be sold by money amount: weight, volume or length, never pieces. The
  /// server applies the same rule.
  final bool sellsByAmount;
}

/// A customer the sale can be booked to.
class QsCustomer {
  const QsCustomer({required this.id, required this.uid, required this.name});

  factory QsCustomer.fromJson(Map<String, dynamic> j) => QsCustomer(
        id: asStrOr(j['id']),
        uid: asStrOr(j['uid']),
        name: asStrOr(j['displayName'], asStrOr(j['name'])),
      );

  final String id;
  final String uid;
  final String name;
}

/// The price the server will charge for one unit of a product.
class QsPrice {
  const QsPrice({required this.amount, required this.vatInclusive});

  final double amount;

  /// True: [amount] already includes VAT. False: VAT is added on top.
  final bool vatInclusive;
}

/// What a scanned barcode turned out to be.
class QsScan {
  const QsScan({
    required this.product,
    this.unit,
    this.quantity,
    this.amount,
    this.serial,
  });

  final QsProduct product;

  /// The unit the barcode is printed on (a carton's barcode sells a carton);
  /// null for the product's base unit.
  final QsUnit? unit;

  /// A weight read from a scale label.
  final double? quantity;

  /// A price read from a price-embedded label.
  final double? amount;

  /// The code scanned was this very unit's IMEI / serial number.
  final String? serial;
}

/// The payment ways Quick sale offers.
enum QsTender {
  cash('CASH', 'Cash'),
  mobileMoney('MOBILE_MONEY', 'Mobile money'),
  card('CARD', 'Card');

  const QsTender(this.wire, this.label);
  final String wire;
  final String label;
}

/// One basket line.
class QsLine {
  QsLine({
    required this.product,
    required this.unitId,
    required this.unitUid,
    required this.unitCode,
    required this.price,
    required this.vatFraction,
    required this.minorUnits,
    this.quantity = 1,
    this.saleAmount,
  });

  final QsProduct product;
  String unitId;
  String unitUid;
  String unitCode;
  QsPrice price;
  double vatFraction;
  int minorUnits;
  double quantity;
  double discount = 0;

  /// What a price label says to pay, VAT included; null for a line sold by
  /// quantity. The server works the quantity out from it, as the phone does
  /// for the screen, so the line totals the label.
  double? saleAmount;

  /// Works [quantity] out again after [price] changed.
  void applySaleAmount() {
    final amount = saleAmount;
    if (amount == null) return;
    quantity = quantityForAmount(amount, price, vatFraction) ?? quantity;
  }

  /// The IMEI / serial number of each unit; empty for an untracked item.
  List<String> serials = const [];

  /// One per unit: a tracked item is always sold here in its base unit.
  int get serialsNeeded => product.serialTracked ? quantity.ceil() : 0;

  bool get serialsMissing =>
      product.serialTracked && serials.length != quantity;

  /// The supervisor who approved this line's discount (K7), posted as
  /// `discountAuthorisedByUid`. Per line: one approval never covers another.
  String? discountAuthorisedByUid;
  String? discountAuthorisedByName;

  bool get hasUnapprovedDiscount =>
      discount > 0 && discountAuthorisedByUid == null;

  /// The line total with VAT, as the server works it out
  /// (`InvoiceTotalsCalculator`): the discount comes off the NET, VAT is added
  /// after, and each line is rounded to the currency's minor units.
  double get gross => lineGross(
        quantity: quantity,
        unitPrice: price.amount,
        vatInclusive: price.vatInclusive,
        vatFraction: vatFraction,
        discount: discount,
        minorUnits: minorUnits,
      );

  /// The line before discount, for the receipt.
  double get grossBeforeDiscount => lineGross(
        quantity: quantity,
        unitPrice: price.amount,
        vatInclusive: price.vatInclusive,
        vatFraction: vatFraction,
        discount: 0,
        minorUnits: minorUnits,
      );

  /// What the server expects in `lines[]`.
  Map<String, dynamic> toJson() => {
        'productId': product.id,
        'unitId': unitId,
        'quantity': quantity,
        'saleAmount': ?saleAmount,
        if (discount > 0) 'lineDiscountAmount': discount,
        if (discount > 0 && discountAuthorisedByUid != null)
          'discountAuthorisedByUid': discountAuthorisedByUid,
        if (serials.isNotEmpty) 'serialNumbers': serials,
      };
}

/// One line of [QsQuote], in basket order.
class QsQuotedLine {
  const QsQuotedLine({
    required this.quantity,
    required this.gross,
    this.offerName,
    this.offerSaving = 0,
    this.quantityPrice = false,
  });

  factory QsQuotedLine.fromJson(Map<String, dynamic> j) {
    final off = asNumOr(j['offerDiscount']);
    final net = asNumOr(j['net']);
    return QsQuotedLine(
      quantity: asNumOr(j['quantity']),
      gross: asNumOr(j['gross']),
      offerName: asStr(j['offerName']),
      // The offer is taken off in the price's own VAT basis; the customer
      // reads it with VAT.
      offerSaving: asBool(j['priceInclusive']) || net <= 0
          ? off
          : off * (1 + asNumOr(j['vat']) / net),
      quantityPrice: asStr(j['priceSource']) == 'TIER',
    );
  }

  /// More than was asked for when an offer runs on goods sold for an amount.
  final double quantity;

  /// With VAT, after every discount.
  final double gross;
  final String? offerName;

  /// What the offer took off, with VAT.
  final double offerSaving;

  /// A lower price for buying many.
  final bool quantityPrice;

  bool get hasOffer => (offerName?.isNotEmpty ?? false) && offerSaving > 0;
}

/// What the server charges for a basket when the company uses offers and
/// quantity prices (ERP ADR-0086), so the phone and the till charge the same.
class QsQuote {
  const QsQuote({
    required this.key,
    required this.lines,
    required this.gross,
    required this.receivedAt,
    this.pricedAt,
    this.offerSaving = 0,
  });

  /// The version of the offer rules this app understands.
  static const offersVersion = 1;

  /// The server honours its price for 15 minutes; ask again well before that.
  static const life = Duration(minutes: 10);

  /// The basket it is the price of: see [basketKey].
  final String key;
  final List<QsQuotedLine> lines;
  final double gross;
  final double offerSaving;

  /// The server's own stamp, sent back untouched with the sale.
  final String? pricedAt;

  /// By this phone's clock: only ever compared with the same clock.
  final DateTime receivedAt;

  bool get fresh => DateTime.now().difference(receivedAt) < life;
}

/// What decides a basket's price: the customer, and each line's item, unit,
/// quantity and discount. Who approved a discount does not.
String basketKey(String customerId, List<QsLine> lines) => jsonEncode([
      customerId,
      for (final l in lines)
        [l.product.id, l.unitId, l.quantity, l.saleAmount, l.discount],
    ]);

/// A line total with VAT, mirroring the server's invoice maths.
///
/// * VAT-exclusive price: `net = round(qty × price − discount)`,
///   `gross = net + round(net × VAT)`.
/// * VAT-inclusive price: `gross = round(qty × price − discount)`.
double lineGross({
  required double quantity,
  required double unitPrice,
  required bool vatInclusive,
  required double vatFraction,
  required double discount,
  required int minorUnits,
}) {
  final before = quantity * unitPrice - discount;
  final base = roundMinor(before < 0 ? 0 : before, minorUnits);
  if (vatInclusive) return base;
  // Rounded once more so binary noise (5.3100000000000005) never reaches the
  // screen or a tender amount.
  return roundMinor(base + roundMinor(base * vatFraction, minorUnits), minorUnits);
}

/// Decimal places the server rounds a sale in: none for TZS and the other
/// zero-decimal currencies, two otherwise.
int minorUnitsFor(String? currency) {
  if (currency == null || currency.trim().isEmpty) return 0;
  const zeroDp = {'TZS', 'UGX', 'RWF', 'BIF', 'JPY', 'KRW'};
  return zeroDp.contains(currency.trim().toUpperCase()) ? 0 : 2;
}

/// HALF_UP rounding to [dp] places, as the server rounds.
double roundMinor(double v, int dp) {
  final f = math.pow(10, dp < 0 ? 0 : dp).toDouble();
  final r = (v.abs() * f + 0.5 + 1e-9).floorToDouble();
  return (v < 0 ? -r : r) / f;
}

/// The basket total with VAT.
double basketTotal(List<QsLine> lines) =>
    lines.fold<double>(0, (sum, l) => sum + l.gross);

/// The change for a cash payment of [tendered] against [total]; 0 when short.
double changeFor({required double total, required double tendered}) {
  final c = tendered - total;
  return c > 0.0001 ? c : 0;
}

/// The quantity a price-embedded label stands for: the label's amount divided
/// by the unit price with VAT, to the six decimals the server keeps. Null when
/// the item has no price or the amount is too small to sell.
double? quantityForAmount(double amount, QsPrice price, double vatFraction) {
  final unit = price.vatInclusive ? price.amount : price.amount * (1 + vatFraction);
  if (unit <= 0 || amount <= 0) return null;
  final q = roundMinor(amount / unit, 6);
  return q > 0 ? q : null;
}

/// What came back from a completed sale, plus what the phone knew, for the
/// receipt.
class QsReceipt {
  const QsReceipt({
    required this.invoiceUid,
    required this.invoiceNumber,
    required this.currency,
    required this.total,
    required this.vat,
    required this.lines,
    required this.tender,
    required this.tendered,
    required this.customerName,
    required this.at,
    this.offerSaving = 0,
    this.companyName,
    this.branchName,
    this.tillName,
    this.servedBy,
  });

  final String invoiceUid;
  final String invoiceNumber;
  final String currency;
  final double total;
  final double vat;
  final List<QsReceiptLine> lines;
  final QsTender tender;

  /// What the customer handed over (cash), or the amount paid otherwise.
  final double tendered;
  final String customerName;
  final DateTime at;

  /// What offers took off, with VAT.
  final double offerSaving;
  final String? companyName;
  final String? branchName;
  final String? tillName;
  final String? servedBy;

  double get change => tender == QsTender.cash
      ? changeFor(total: total, tendered: tendered)
      : 0;

  double get discountTotal =>
      lines.fold<double>(offerSaving, (sum, l) => sum + l.discount);
}

class QsReceiptLine {
  const QsReceiptLine({
    required this.name,
    required this.quantity,
    required this.unitCode,
    required this.amount,
    this.discount = 0,
    this.offer,
    this.serials = const [],
    this.warrantyMonths,
  });

  factory QsReceiptLine.of(QsLine l, [QsQuotedLine? priced]) => QsReceiptLine(
        name: l.product.name,
        quantity: priced?.quantity ?? l.quantity,
        unitCode: l.unitCode,
        amount: priced?.gross ?? l.gross,
        discount: l.discount,
        offer: priced != null && priced.hasOffer
            ? (name: priced.offerName!, saving: priced.offerSaving)
            : null,
        serials: List.of(l.serials),
        warrantyMonths: l.serials.isEmpty ? null : l.product.warrantyMonths,
      );

  /// ERP ADR-0078: what identifies the units sold, and their warranty.
  final List<String> serials;
  final int? warrantyMonths;

  List<String> get serialText => [
        for (final s in serials) 'IMEI/SN: $s',
        if (serials.isNotEmpty && warrantyMonths != null)
          'Warranty: $warrantyMonths month${warrantyMonths == 1 ? '' : 's'}',
      ];

  final String name;
  final double quantity;
  final String unitCode;

  /// The line's amount with VAT, after its discount.
  final double amount;
  final double discount;

  /// The offer on the line and what it saved, with VAT.
  final ({String name, double saving})? offer;
}

/// The result of asking the server whether a sale with a given key was posted.
enum QsLookup { posted, neverPosted, unknown }

/// The calls Quick sale makes.
class QuickSaleService {
  QuickSaleService(this.session);

  final Session session;

  ApiClient get _api => session.api;

  Future<MobileTillStatus> status() async =>
      MobileTillStatus.fromJson(asMap(await _api.get('/pos/mobile-till')));

  /// Opens the phone till's shift; the server creates the till the first time.
  Future<MobileTillStatus> openShift({double openingFloat = 0}) async {
    await _api.post('/pos/mobile-till/session',
        body: {'openingFloatAmount': openingFloat});
    return status();
  }

  /// Units of measure by uid, for the numeric `unitId` a sale line needs.
  Future<Map<String, QsUnit>> units() async {
    final res = await _api.get('/units',
        query: {'companyId': session.companyId, 'size': 500});
    return {for (final u in asList(res, QsUnit.fromJson)) u.uid: u};
  }

  /// VAT rates by `vatStatus`, as fractions (0.18). Empty when the user may not
  /// read them; the preview then shows VAT-exclusive prices without VAT and the
  /// receipt carries the server's own total either way.
  Future<Map<String, double>> vatRates() async {
    try {
      final res = await _api
          .get('/tax-rates', query: {'companyId': session.companyId});
      final out = <String, double>{};
      if (res is List) {
        for (final m in res) {
          if (m is Map) {
            final status = asStr(m['vatStatus']);
            final rate = asNum(m['rate']);
            if (status != null && rate != null && rate >= 0 && rate < 1) {
              out[status] = rate;
            }
          }
        }
      }
      return out;
    } catch (_) {
      return const {};
    }
  }

  /// Items sold at this branch (the branch menu, ADR-0073).
  Future<List<QsProduct>> products({String? search, int size = 40}) async {
    final res = await _api.get('/products', query: {
      'companyId': session.companyId,
      if (search != null && search.trim().isNotEmpty) 'q': search.trim(),
      'size': size,
      'soldHere': true,
    });
    return asList(res, QsProduct.fromJson)
        .where((p) => p.uid.isNotEmpty && p.id.isNotEmpty)
        .toList();
  }

  /// Resolves a scanned code. Throws an [ApiException] 404 when the code is
  /// unknown or the item is not sold at this branch.
  Future<QsScan> scan(String code, Map<String, QsUnit> unitsByUid) async {
    final Map<String, dynamic> hit;
    try {
      hit = asMap(await _api.get('/products/barcode-lookup', query: {
        'companyId': session.companyId,
        'barcode': code.trim(),
        'soldHere': true,
      }));
    } on ApiException catch (e) {
      final unit = e.isNotFound ? await _scanSerial(code) : null;
      if (unit == null) rethrow;
      return unit;
    }
    final productUid = asStrOr(hit['productUid']);
    final product = QsProduct.fromJson(
        asMap(await _api.get('/products/uid/$productUid')));
    final uomId = asStr(hit['uomId']);
    QsUnit? unit;
    if (uomId != null) {
      for (final u in unitsByUid.values) {
        if (u.id == uomId && u.uid != product.baseUnitUid) unit = u;
      }
    }
    return QsScan(
      product: product,
      unit: unit,
      quantity: asNum(hit['derivedQuantity']),
      amount: asNum(hit['derivedAmount']),
    );
  }

  /// [code] as the IMEI / serial number of a unit in stock (ERP ADR-0078);
  /// null when it is not one, or the user may not look.
  Future<QsScan?> _scanSerial(String code) async {
    try {
      final number = code.trim().toUpperCase();
      final rows = await _api
          .get('/stock-serials/search', query: {'serialNumber': number});
      final here = [
        for (final r in rows is List ? rows : const [])
          if (r is Map && asStr(r['status']) == 'IN_STOCK') r,
      ];
      if (here.length != 1) return null;
      final product = QsProduct.fromJson(asMap(
          await _api.get('/products/uid/${asStrOr(here.single['productUid'])}')));
      return QsScan(product: product, serial: number);
    } on ApiException {
      return null;
    }
  }

  /// The price the server will charge for [productUid] in [unitUid] (null =
  /// the product's base unit), for [customerUid] in [currency]. Null when the
  /// item has no price here.
  Future<QsPrice?> price(String productUid,
          {String? unitUid, String? customerUid, String? currency}) async =>
      (await prices([productUid],
          unitUid: unitUid,
          customerUid: customerUid,
          currency: currency))[productUid];

  /// [price] for up to 200 items in one read. An item with no price here is
  /// left out.
  Future<Map<String, QsPrice>> prices(List<String> productUids,
      {String? unitUid, String? customerUid, String? currency}) async {
    final res = await _api.post('/product-prices/resolve', body: {
      'productUids': productUids.take(200).toList(),
      'unitUid': ?unitUid,
      'customerUid': ?customerUid,
      'currency': ?currency,
    });
    final found = <String, QsPrice>{};
    for (final row in res is List ? res : const []) {
      if (row is! Map) continue;
      final m = row.cast<String, dynamic>();
      final uid = asStr(m['productUid']);
      final amount = asNum(m['amount']);
      if (uid == null ||
          amount == null ||
          asStr(m['status'])?.toUpperCase() != 'RESOLVED') {
        continue;
      }
      found[uid] =
          QsPrice(amount: amount, vatInclusive: asBool(m['vatInclusive']));
    }
    return found;
  }

  /// Whether the company uses offers and quantity prices. False from a server
  /// without them.
  Future<bool> usesOffers() async {
    final j = await _unlessOlder(() async => asMap(await _api
        .get('/pos/offers', query: {'companyId': session.companyId})));
    return j != null && asBool(j['offersEnabled']);
  }

  /// Which ways of paying the company has that only the till can take:
  /// customer points and gift vouchers.
  Future<({bool points, bool vouchers})> tillOnlyPayments() async {
    try {
      final j = asMap(await _api
          .get('/pos/rewards', query: {'companyId': session.companyId}));
      return (
        points: asBool(j['pointsEnabled']),
        vouchers: asBool(j['vouchersEnabled']),
      );
    } on ApiException {
      return (points: false, vouchers: false);
    }
  }

  /// What the basket costs with offers. Records nothing. Null when the
  /// company does not use offers.
  Future<QsQuote?> quote({
    required String sessionUid,
    required String customerId,
    required String currency,
    required List<QsLine> lines,
  }) async {
    final key = basketKey(customerId, lines);
    final j = await _unlessOlder(() async => asMap(await _api.post(
          '/pos/sales/quote',
          body: {
            'sessionUid': sessionUid,
            'customerId': customerId,
            'currency': currency,
            'lines': [for (final l in lines) l.toJson()],
          },
        )));
    if (j == null || !asBool(j['offersEnabled'])) return null;
    return QsQuote(
      key: key,
      lines: asList(j['lines'], QsQuotedLine.fromJson),
      gross: asNumOr(j['gross']),
      offerSaving: asNumOr(j['offerSaving']),
      pricedAt: asStr(j['pricedAt']),
      receivedAt: DateTime.now(),
    );
  }

  /// Whether a product can only be sold at the till, because the phone cannot
  /// record the prescription or the second person the company asks for.
  Future<bool Function(QsProduct)> tillOnlyMedicines() async {
    try {
      final j = asMap(await _api
          .get('/pharmacy/policy', query: {'companyId': session.companyId}));
      final required = asStr(j['prescriptionAction']) == 'REQUIRE';
      final secondPerson = asBool(j['controlledSecondPerson']);
      return (p) =>
          p.medicineClass == 'CONTROLLED' && (required || secondPerson) ||
          p.medicineClass == 'PRESCRIPTION' && required;
    } on ApiException {
      // The server still refuses such a sale.
      return (_) => false;
    }
  }

  static Future<T?> _unlessOlder<T>(Future<T> Function() ask) async {
    try {
      return await ask();
    } on ApiException catch (e) {
      if (e.isNotFound || e.statusCode == 405) return null;
      rethrow;
    }
  }

  /// The colours and sizes of one item on sale at this branch.
  Future<List<QsProduct>> variants(String groupUid) async => asList(
      await _api.get('/product-variant-groups/uid/$groupUid/sellable'),
      QsProduct.fromJson);

  /// Active customers matching [q], from the server (never a preloaded list).
  Future<List<QsCustomer>> customers(String q) async {
    final res = await _api.get('/customers', query: {
      'companyId': session.companyId,
      'q': q.trim(),
      'size': 20,
    });
    final rows = res is List ? res : const [];
    return [
      for (final r in rows)
        if (r is Map &&
            asStrOr(r['status'], 'ACTIVE').toUpperCase() == 'ACTIVE')
          QsCustomer.fromJson(r.cast<String, dynamic>()),
    ];
  }

  /// A supervisor approves a discount on this phone (K7). Returns the approver
  /// `(uid, name)`, or throws a [StateError] carrying the server's reason.
  Future<({String uid, String name})> approveDiscount(
      String username, String password) async {
    final res = asMap(await _api.post('/auth/verify-authority', body: {
      'username': username.trim(),
      'password': password,
      'permissionCode': 'SALES.DISCOUNT.OVERRIDE',
    }));
    final uid = asStr(res['authoriserUid']);
    if (!asBool(res['authorised']) || uid == null || uid.isEmpty) {
      final msg = asStrOr(res['message']);
      throw StateError(msg.isEmpty
          ? 'That person may not approve discounts.'
          : msg);
    }
    final name = asStr(res['authoriserName']) ??
        asStr(res['authoriserUsername']) ??
        username.trim();
    return (uid: uid, name: name);
  }

  /// Posts the sale once under [idempotencyKey]: sending it again with the
  /// same key returns the same invoice instead of ringing it twice.
  Future<Map<String, dynamic>> ring(
          Map<String, dynamic> body, String idempotencyKey) async =>
      asMap(await _api.post('/pos/sales',
          body: body,
          idempotencyKey: idempotencyKey,
          xRequestId: idempotencyKey));

  /// Whether the sale sent under [idempotencyKey] was posted.
  Future<({QsLookup verdict, String? invoiceUid, String? invoiceNumber,
      double? total})> lookup(String idempotencyKey) async {
    final res =
        asMap(await _api.get('/pos/sales/idempotency/$idempotencyKey'));
    final verdict = switch (asStr(res['verdict'])) {
      'POSTED' => QsLookup.posted,
      'NEVER_POSTED' => QsLookup.neverPosted,
      _ => QsLookup.unknown,
    };
    return (
      verdict: verdict,
      invoiceUid: asStr(res['invoiceUid']),
      invoiceNumber: asStr(res['invoiceNumber']),
      total: asNum(res['grossTotalAmount']),
    );
  }

  /// The phone till's shift, for the Close till screen.
  Future<SessionRow> shift(String sessionUid) async =>
      SessionRow.fromJson(asMap(await _api.get('/pos/sessions/uid/$sessionUid')));

  static String newKey() => ApiClient.newTxnId();
}

/// The body of `POST /pos/sales` for a Quick sale basket.
Map<String, dynamic> saleBody({
  required String sessionUid,
  required String customerId,
  required String currency,
  required List<QsLine> lines,
  required QsTender tender,
  required double total,
  double? tendered,
  required bool ageVerified,
  QsQuote? quote,
  DateTime? capturedAt,
}) {
  return {
    'sessionUid': sessionUid,
    'customerId': customerId,
    'currency': currency,
    'lines': [for (final l in lines) l.toJson()],
    // Cash: the server settles one exact cash payment, and works out the change
    // from [tendered] when the attendant typed what was handed over. Without it
    // the server takes exact cash for ITS total, so a preview that is a shilling
    // off can never refuse the sale. Other ways: the amount due, paid in full.
    if (tender == QsTender.cash) ...{
      if (tendered != null && tendered > 0) 'tenderedAmount': tendered,
    } else
      'tenders': [
        {'tenderType': tender.wire, 'amount': total},
      ],
    if (ageVerified) 'ageVerified': true,
    // The total the customer was shown: the server refuses the sale rather
    // than charge another one.
    if (quote != null) ...{
      'offersVersion': QsQuote.offersVersion,
      'expectedTotal': quote.gross,
      'pricedAt': ?quote.pricedAt,
    },
    'capturedAt': (capturedAt ?? DateTime.now()).toUtc().toIso8601String(),
  };
}
